package com.example.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class CloudflareWorkerService(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    suspend fun registerScheduledJob(
        workerUrl: String,
        workerSecret: String,
        istDate: String,
        scheduledAtUtcIso: String,
        videoUrl: String,
        caption: String,
        igUserId: String,
        igAccessToken: String
    ): String = withContext(Dispatchers.IO) {
        val base = workerUrl.trim().trimEnd('/')
        if (base.isBlank()) {
            throw IllegalArgumentException("Enter your deployed Cloudflare Worker URL in Settings or Schedule.")
        }
        if (videoUrl.isBlank()) {
            throw IllegalArgumentException("Upload today's Reel MP4 to Cloudinary first so the Worker has a public video URL.")
        }
        if (igUserId.isBlank() || igAccessToken.isBlank()) {
            throw IllegalArgumentException("Instagram User ID & Access Token are required to register a remote publish job.")
        }

        val payload = JSONObject().apply {
            put("istDate", istDate)
            put("scheduledAtUtc", scheduledAtUtcIso)
            put("videoUrl", videoUrl)
            put("caption", caption)
            put("igUserId", igUserId.trim())
            put("igAccessToken", igAccessToken.trim())
            put("publishReel", true)
            put("publishStory", true)
        }

        val reqBuilder = Request.Builder()
            .url("$base/schedule")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
        if (workerSecret.isNotBlank()) {
            reqBuilder.addHeader("Authorization", "Bearer ${workerSecret.trim()}")
        }

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Worker HTTP ${resp.code}: ${raw.take(180)}")
            }
            val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull()
            msg?.takeIf { it.isNotBlank() } ?: "Registered cron job for $scheduledAtUtcIso"
        }
    }

    suspend fun testWorkerConnection(workerUrl: String, workerSecret: String): String = withContext(Dispatchers.IO) {
        val base = workerUrl.trim().trimEnd('/')
        if (base.isBlank()) throw IllegalArgumentException("Enter Cloudflare Worker URL first.")
        val reqBuilder = Request.Builder().url("$base/health").get()
        if (workerSecret.isNotBlank()) {
            reqBuilder.addHeader("Authorization", "Bearer ${workerSecret.trim()}")
        }
        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Worker HTTP ${resp.code}: ${raw.take(150)}")
            }
            "Cloudflare Worker online: ${raw.take(80)}"
        }
    }

    fun generateWorkerScript(scheduleTimeIst: String): String = """
// ReelBot Cloudflare Worker (Cron Trigger + KV Storage)
// Scheduled IST Target: $scheduleTimeIst IST
// Deploy: npx wrangler deploy

const IG_GRAPH = "https://graph.facebook.com/v21.0";

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (env.WORKER_SECRET) {
      const auth = request.headers.get("Authorization") || "";
      if (auth !== `Bearer ${'$'}{env.WORKER_SECRET}`) {
        return json({ error: "Unauthorized" }, 401);
      }
    }

    if (url.pathname === "/health") {
      return json({ ok: true, service: "reelbot-scheduler", nowUtc: new Date().toISOString() });
    }

    if (url.pathname === "/schedule" && request.method === "POST") {
      const body = await request.json();
      if (!body.videoUrl || !body.scheduledAtUtc || !body.igUserId || !body.igAccessToken) {
        return json({ error: "Missing required fields" }, 400);
      }
      const key = `job:${'$'}{body.istDate || new Date().toISOString().slice(0, 10)}`;
      const record = { ...body, status: "pending", createdAtUtc: new Date().toISOString() };
      await env.REELBOT_KV.put(key, JSON.stringify(record));
      return json({ ok: true, key, message: `Scheduled for ${'$'}{body.scheduledAtUtc}` });
    }

    if (url.pathname === "/status") {
      const list = await env.REELBOT_KV.list({ prefix: "job:" });
      const jobs = await Promise.all(list.keys.map(async k => JSON.parse(await env.REELBOT_KV.get(k.name))));
      return json({ jobs });
    }

    return json({ error: "Not found" }, 404);
  },

  async scheduled(event, env, ctx) {
    const now = Date.now();
    const list = await env.REELBOT_KV.list({ prefix: "job:" });

    for (const key of list.keys) {
      const raw = await env.REELBOT_KV.get(key.name);
      if (!raw) continue;
      const job = JSON.parse(raw);
      if (job.status !== "pending") continue;
      if (Date.parse(job.scheduledAtUtc) > now) continue;

      try {
        const reelId = await publishIgMedia(job.igUserId, job.igAccessToken, {
          media_type: "REELS",
          video_url: job.videoUrl,
          caption: job.caption || "",
          share_to_feed: "true"
        });
        const storyId = await publishIgMedia(job.igUserId, job.igAccessToken, {
          media_type: "STORIES",
          video_url: job.videoUrl
        });
        job.status = "published";
        job.reelMediaId = reelId;
        job.storyMediaId = storyId;
        job.publishedAtUtc = new Date().toISOString();
      } catch (err) {
        job.status = "failed";
        job.error = String(err?.message || err);
      }
      await env.REELBOT_KV.put(key.name, JSON.stringify(job));
    }
  }
};

async function publishIgMedia(igUserId, token, params) {
  const createBody = new URLSearchParams({ ...params, access_token: token });
  const cRes = await fetch(`${'$'}{IG_GRAPH}/${'$'}{igUserId}/media`, { method: "POST", body: createBody });
  const cJson = await cRes.json();
  if (!cRes.ok || !cJson.id) throw new Error(cJson?.error?.message || "Container creation failed");

  for (let i = 0; i < 30; i++) {
    await new Promise(r => setTimeout(r, 3000));
    const pRes = await fetch(`${'$'}{IG_GRAPH}/${'$'}{cJson.id}?fields=status_code,status&access_token=${'$'}{token}`);
    const pJson = await pRes.json();
    if (pJson.status_code === "FINISHED") break;
    if (pJson.status_code === "ERROR" || pJson.status_code === "EXPIRED") {
      throw new Error(`Processing ${'$'}{pJson.status_code}: ${'$'}{pJson.status || ""}`);
    }
  }

  const pubBody = new URLSearchParams({ creation_id: cJson.id, access_token: token });
  const pubRes = await fetch(`${'$'}{IG_GRAPH}/${'$'}{igUserId}/media_publish`, { method: "POST", body: pubBody });
  const pubJson = await pubRes.json();
  if (!pubRes.ok) throw new Error(pubJson?.error?.message || "Publish failed");
  return pubJson.id;
}

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json" }
  });
}
""".trimIndent()

    fun generateWranglerToml(): String = """
name = "reelbot-scheduler"
main = "worker.js"
compatibility_date = "2025-11-01"

[triggers]
crons = ["* * * * *"]

[[kv_namespaces]]
binding = "REELBOT_KV"
id = "REPLACE_WITH_YOUR_KV_NAMESPACE_ID"
""".trimIndent()
}
