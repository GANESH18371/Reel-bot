package com.example.network

import com.example.model.DailyReelRecord
import com.example.model.IgReelInsight
import com.example.model.MoodPerformanceStat
import com.example.model.PublishStage
import com.example.model.ShayariMood
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

class PublishAndInsightsService(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()
) {
    private val igBase = "https://graph.facebook.com/v21.0"

    suspend fun uploadMp4ToCloudinary(
        mp4File: File,
        cloudName: String,
        uploadPreset: String
    ): String = withContext(Dispatchers.IO) {
        if (cloudName.isBlank() || uploadPreset.isBlank()) {
            throw IllegalArgumentException("Cloudinary Cloud Name and Unsigned Upload Preset are required in Settings.")
        }
        if (!mp4File.exists()) {
            throw IllegalStateException("Rendered MP4 file not found on disk.")
        }

        val url = "https://api.cloudinary.com/v1_1/${cloudName.trim()}/video/upload"
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("upload_preset", uploadPreset.trim())
            .addFormDataPart("resource_type", "video")
            .addFormDataPart(
                "file",
                mp4File.name,
                mp4File.asRequestBody("video/mp4".toMediaType())
            )
            .build()

        val req = Request.Builder().url(url).post(body).build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = runCatching { JSONObject(raw).getJSONObject("error").getString("message") }.getOrNull()
                throw IllegalStateException("Cloudinary upload HTTP ${resp.code}: ${msg ?: raw.take(180)}")
            }
            val secureUrl = JSONObject(raw).optString("secure_url")
            if (secureUrl.isBlank()) {
                throw IllegalStateException("Cloudinary response missing secure_url.")
            }
            ensureInstagramMp4Url(secureUrl)
        }
    }

    private fun ensureInstagramMp4Url(secureUrl: String): String {
        val withTransform = if (secureUrl.contains("/video/upload/") && !secureUrl.contains("f_mp4,vc_h264,ac_aac")) {
            secureUrl.replaceFirst("/video/upload/", "/video/upload/f_mp4,vc_h264,ac_aac/")
        } else {
            secureUrl
        }
        return if (withTransform.endsWith(".mp4", ignoreCase = true)) {
            withTransform
        } else {
            val dotIdx = withTransform.lastIndexOf('.')
            val slashIdx = withTransform.lastIndexOf('/')
            if (dotIdx > slashIdx) withTransform.substring(0, dotIdx) + ".mp4" else "$withTransform.mp4"
        }
    }

    suspend fun testCloudinaryConnection(cloudName: String, uploadPreset: String): String = withContext(Dispatchers.IO) {
        if (cloudName.isBlank() || uploadPreset.isBlank()) {
            throw IllegalArgumentException("Enter both Cloud Name and Unsigned Upload Preset.")
        }
        // Probe Cloudinary upload endpoint with preset validation (no file -> expects 400 "Missing required parameter - file", proving cloudName exists, or 404 if invalid cloudName)
        val body = FormBody.Builder()
            .add("upload_preset", uploadPreset.trim())
            .build()
        val req = Request.Builder()
            .url("https://api.cloudinary.com/v1_1/${cloudName.trim()}/video/upload")
            .post(body)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val msg = runCatching { JSONObject(raw).getJSONObject("error").getString("message") }.getOrDefault("")
            if (resp.code == 404 || msg.contains("Unknown API key", ignoreCase = true) || msg.contains("cloud_name", ignoreCase = true)) {
                throw IllegalStateException("Cloud Name \"$cloudName\" not found: $msg")
            }
            if (msg.contains("Upload preset", ignoreCase = true)) {
                throw IllegalStateException("Preset error: $msg")
            }
            "Cloudinary \"$cloudName\" reachable (preset \"$uploadPreset\" verified)"
        }
    }

    suspend fun publishReelAndStory(
        videoUrl: String,
        caption: String,
        igUserId: String,
        accessToken: String,
        existingReelId: String? = null,
        onStageChange: (PublishStage) -> Unit
    ): Pair<String, String> = withContext(Dispatchers.IO) {
        if (igUserId.isBlank() || accessToken.isBlank()) {
            throw IllegalArgumentException("Instagram User ID and Access Token are required in Settings.")
        }

        val reelMediaId = if (!existingReelId.isNullOrBlank()) {
            existingReelId
        } else {
            onStageChange(PublishStage.CREATING_REEL)
            val reelContainerId = createMediaContainer(
                igUserId = igUserId,
                accessToken = accessToken,
                mediaType = "REELS",
                videoUrl = videoUrl,
                caption = caption,
                shareToFeed = true
            )

            onStageChange(PublishStage.POLLING_REEL)
            pollContainerUntilFinished(reelContainerId, accessToken)

            onStageChange(PublishStage.PUBLISHING_REEL)
            publishContainer(igUserId, reelContainerId, accessToken)
        }

        onStageChange(PublishStage.CREATING_STORY)
        val storyContainerId = createMediaContainer(
            igUserId = igUserId,
            accessToken = accessToken,
            mediaType = "STORIES",
            videoUrl = videoUrl,
            caption = null,
            shareToFeed = false
        )

        onStageChange(PublishStage.POLLING_STORY)
        pollContainerUntilFinished(storyContainerId, accessToken)

        onStageChange(PublishStage.PUBLISHING_STORY)
        val storyMediaId = publishContainer(igUserId, storyContainerId, accessToken)

        onStageChange(PublishStage.COMPLETED)
        reelMediaId to storyMediaId
    }

    private fun createMediaContainer(
        igUserId: String,
        accessToken: String,
        mediaType: String,
        videoUrl: String,
        caption: String?,
        shareToFeed: Boolean
    ): String {
        val form = FormBody.Builder()
            .add("media_type", mediaType)
            .add("video_url", videoUrl)
            .add("access_token", accessToken.trim())
            .apply {
                if (!caption.isNullOrBlank()) add("caption", caption)
                if (shareToFeed) add("share_to_feed", "true")
            }
            .build()

        val req = Request.Builder()
            .url("$igBase/${igUserId.trim()}/media")
            .post(form)
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(parseGraphError(resp.code, raw, "Create $mediaType container"))
            }
            val id = JSONObject(raw).optString("id")
            if (id.isBlank()) throw IllegalStateException("Instagram did not return container ID for $mediaType.")
            return id
        }
    }

    private suspend fun pollContainerUntilFinished(containerId: String, accessToken: String) {
        repeat(45) {
            val req = Request.Builder()
                .url("$igBase/$containerId?fields=status_code,status&access_token=${accessToken.trim()}")
                .get()
                .build()
            val statusCode = httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException(parseGraphError(resp.code, raw, "Poll media status"))
                }
                val json = JSONObject(raw)
                val code = json.optString("status_code")
                if (code == "ERROR" || code == "EXPIRED") {
                    val detail = json.optString("status", code)
                    throw IllegalStateException("Instagram video processing failed ($code): $detail")
                }
                code
            }
            if (statusCode == "FINISHED") return
            delay(3_000L)
        }
        throw IllegalStateException("Timed out waiting for Instagram to finish processing the video.")
    }

    private fun publishContainer(igUserId: String, containerId: String, accessToken: String): String {
        val form = FormBody.Builder()
            .add("creation_id", containerId)
            .add("access_token", accessToken.trim())
            .build()
        val req = Request.Builder()
            .url("$igBase/${igUserId.trim()}/media_publish")
            .post(form)
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(parseGraphError(resp.code, raw, "Publish media"))
            }
            return JSONObject(raw).optString("id").ifBlank { containerId }
        }
    }

    suspend fun testInstagramConnection(igUserId: String, accessToken: String): String = withContext(Dispatchers.IO) {
        if (igUserId.isBlank() || accessToken.isBlank()) {
            throw IllegalArgumentException("Enter both Instagram User ID and Access Token.")
        }
        val req = Request.Builder()
            .url("$igBase/${igUserId.trim()}?fields=id,username,media_count&access_token=${accessToken.trim()}")
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(parseGraphError(resp.code, raw, "Instagram test"))
            }
            val json = JSONObject(raw)
            val username = json.optString("username", igUserId)
            val count = json.optInt("media_count", 0)
            "Connected to @$username ($count posts)"
        }
    }

    suspend fun fetchReelInsights(
        igUserId: String,
        accessToken: String,
        localHistory: List<DailyReelRecord>
    ): List<IgReelInsight> = withContext(Dispatchers.IO) {
        if (igUserId.isBlank() || accessToken.isBlank()) {
            throw IllegalArgumentException("Connect Instagram User ID and Access Token in Settings to view live insights.")
        }

        val mediaReq = Request.Builder()
            .url("$igBase/${igUserId.trim()}/media?fields=id,caption,media_type,media_product_type,timestamp,permalink,thumbnail_url,like_count,comments_count&limit=20&access_token=${accessToken.trim()}")
            .get()
            .build()

        val mediaJson = httpClient.newCall(mediaReq).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(parseGraphError(resp.code, raw, "Fetch Instagram media"))
            }
            JSONObject(raw)
        }

        val dataArr = mediaJson.optJSONArray("data") ?: return@withContext emptyList()
        val results = mutableListOf<IgReelInsight>()

        for (i in 0 until dataArr.length()) {
            val item = dataArr.optJSONObject(i) ?: continue
            val productType = item.optString("media_product_type")
            val mediaType = item.optString("media_type")
            if (productType != "REELS" && mediaType != "VIDEO") continue

            val mediaId = item.optString("id")
            val caption = item.optString("caption")
            val baseLikes = item.optInt("like_count", 0)
            val metrics = fetchSingleMediaMetrics(mediaId, accessToken.trim(), baseLikes)

            val matchedRecord = localHistory.firstOrNull { rec ->
                rec.igReelMediaId == mediaId ||
                    (caption.isNotBlank() && rec.script.caption.isNotBlank() &&
                        caption.contains(rec.script.caption.take(28), ignoreCase = true))
            }

            results.add(
                IgReelInsight(
                    mediaId = mediaId,
                    caption = caption,
                    timestamp = item.optString("timestamp"),
                    permalink = item.optString("permalink"),
                    thumbnailUrl = item.optString("thumbnail_url").takeIf { it.isNotBlank() },
                    plays = metrics["plays"] ?: metrics["views"] ?: 0,
                    reach = metrics["reach"] ?: 0,
                    likes = metrics["likes"] ?: baseLikes,
                    saves = metrics["saved"] ?: 0,
                    shares = metrics["shares"] ?: 0,
                    matchedMood = matchedRecord?.script?.mood
                )
            )
        }
        results
    }

    private fun fetchSingleMediaMetrics(
        mediaId: String,
        accessToken: String,
        fallbackLikes: Int
    ): Map<String, Int> {
        val map = mutableMapOf("likes" to fallbackLikes)
        val metricSets = listOf(
            "plays,reach,likes,saved,shares",
            "views,reach,likes,saved,shares",
            "reach,saved,shares"
        )
        for (metricList in metricSets) {
            val req = Request.Builder()
                .url("$igBase/$mediaId/insights?metric=$metricList&access_token=$accessToken")
                .get()
                .build()
            val ok = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val raw = resp.body?.string().orEmpty()
                val arr = runCatching { JSONObject(raw).optJSONArray("data") }.getOrNull() ?: return@use false
                for (j in 0 until arr.length()) {
                    val m = arr.optJSONObject(j) ?: continue
                    val name = m.optString("name")
                    val valObj = m.optJSONArray("values")?.optJSONObject(0)
                    if (valObj != null) {
                        map[name] = valObj.optInt("value", 0)
                    }
                }
                true
            }
            if (ok) break
        }
        return map
    }

    fun computeMoodPerformance(insights: List<IgReelInsight>): List<MoodPerformanceStat> {
        val grouped = insights.filter { it.matchedMood != null }.groupBy { it.matchedMood!! }
        return ShayariMood.entries.mapNotNull { mood ->
            val list = grouped[mood] ?: return@mapNotNull null
            val n = list.size.coerceAtLeast(1)
            MoodPerformanceStat(
                mood = mood,
                reelCount = list.size,
                avgPlays = list.sumOf { it.plays } / n,
                avgReach = list.sumOf { it.reach } / n,
                avgSaves = list.sumOf { it.saves } / n,
                avgShares = list.sumOf { it.shares } / n,
                avgLikes = list.sumOf { it.likes } / n
            )
        }.sortedByDescending { it.avgPlays + it.avgSaves * 3 + it.avgShares * 4 }
    }

    private fun parseGraphError(code: Int, raw: String, contextLabel: String): String {
        val detail = runCatching {
            val err = JSONObject(raw).getJSONObject("error")
            val msg = err.optString("message")
            val errCode = err.optInt("code", -1)
            if (errCode > 0) "Code $errCode: $msg" else msg
        }.getOrNull()
        return "$contextLabel failed (HTTP $code): ${detail ?: raw.take(180)}"
    }
}
