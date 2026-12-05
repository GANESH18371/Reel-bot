package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.DailyReelRecord
import com.example.model.ReelScript
import com.example.model.ScheduledJobState
import com.example.model.ShayariMood
import com.example.model.UserSettings
import com.example.model.ViralCoachReview
import com.example.model.VoiceMode
import com.example.model.VoiceSegment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class ReelBotStorage(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("reelbot_local_store_v1", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<DailyReelRecord>> = _history.asStateFlow()

    private val _scheduledJob = MutableStateFlow(loadScheduledJob())
    val scheduledJob: StateFlow<ScheduledJobState> = _scheduledJob.asStateFlow()

    fun updateSettings(transform: (UserSettings) -> UserSettings) {
        val previous = _settings.value
        var updated = transform(previous)
        if (updated.geminiApiKey.trim() != previous.geminiApiKey.trim()) {
            updated = updated.copy(
                activeGeminiModel = "",
                geminiModelLastCheckedMs = 0L,
                geminiCandidateModels = emptyList(),
                geminiKeyFingerprint = ""
            )
        }
        _settings.value = updated
        saveSettings(updated)
    }

    fun upsertDailyRecord(record: DailyReelRecord) {
        val current = _history.value.toMutableList()
        val idx = current.indexOfFirst { it.istDate == record.istDate }
        if (idx >= 0) {
            current[idx] = record
        } else {
            current.add(0, record)
        }
        val trimmed = current.sortedByDescending { it.istDate }.take(60)
        _history.value = trimmed
        saveHistory(trimmed)
    }

    fun getRecordForDate(istDate: String): DailyReelRecord? =
        _history.value.firstOrNull { it.istDate == istDate }

    fun clearRecordForDate(istDate: String) {
        val updated = _history.value.filterNot { it.istDate == istDate }
        _history.value = updated
        saveHistory(updated)
    }

    fun updateScheduledJob(transform: (ScheduledJobState) -> ScheduledJobState) {
        val updated = transform(_scheduledJob.value)
        _scheduledJob.value = updated
        saveScheduledJob(updated)
    }

    fun nextMoodForToday(todayIst: String): ShayariMood {
        val existing = getRecordForDate(todayIst)
        if (existing != null) return existing.script.mood
        val lastPrevious = _history.value.firstOrNull { it.istDate != todayIst }?.script?.mood
        return ShayariMood.nextAfter(lastPrevious)
    }

    private fun loadSettings(): UserSettings {
        val rawCandidates = prefs.getString("gemini_candidate_models_json", null)
        val candidates = runCatching {
            if (rawCandidates.isNullOrBlank()) emptyList()
            else jsonArrayToList(JSONArray(rawCandidates))
        }.getOrDefault(emptyList())

        return UserSettings(
            geminiApiKey = prefs.getString("gemini_api_key", "") ?: "",
            activeGeminiModel = prefs.getString("active_gemini_model", "") ?: "",
            geminiModelLastCheckedMs = prefs.getLong("gemini_model_last_checked_ms", 0L),
            geminiCandidateModels = candidates,
            geminiKeyFingerprint = prefs.getString("gemini_key_fingerprint", "") ?: "",
            elevenLabsApiKey = prefs.getString("elevenlabs_api_key", "") ?: "",
            elevenLabsVoiceId = prefs.getString("elevenlabs_voice_id", "") ?: "",
            cloudinaryCloudName = prefs.getString("cloudinary_cloud_name", "") ?: "",
            cloudinaryUploadPreset = prefs.getString("cloudinary_upload_preset", "") ?: "",
            igUserId = prefs.getString("ig_user_id", "") ?: "",
            igAccessToken = prefs.getString("ig_access_token", "") ?: "",
            cloudflareWorkerUrl = prefs.getString("cf_worker_url", "") ?: "",
            cloudflareWorkerSecret = prefs.getString("cf_worker_secret", "") ?: "",
            voiceMode = VoiceMode.fromName(prefs.getString("voice_mode", VoiceMode.GEMINI_TTS.name)),
            scheduleTimeIst = prefs.getString("schedule_time_ist", "20:30") ?: "20:30",
            strictDailyLock = prefs.getBoolean("strict_daily_lock", true)
        )
    }

    private fun saveSettings(s: UserSettings) {
        prefs.edit()
            .putString("gemini_api_key", s.geminiApiKey.trim())
            .putString("active_gemini_model", s.activeGeminiModel.trim())
            .putLong("gemini_model_last_checked_ms", s.geminiModelLastCheckedMs)
            .putString("gemini_candidate_models_json", JSONArray(s.geminiCandidateModels).toString())
            .putString("gemini_key_fingerprint", s.geminiKeyFingerprint)
            .putString("elevenlabs_api_key", s.elevenLabsApiKey.trim())
            .putString("elevenlabs_voice_id", s.elevenLabsVoiceId.trim())
            .putString("cloudinary_cloud_name", s.cloudinaryCloudName.trim())
            .putString("cloudinary_upload_preset", s.cloudinaryUploadPreset.trim())
            .putString("ig_user_id", s.igUserId.trim())
            .putString("ig_access_token", s.igAccessToken.trim())
            .putString("cf_worker_url", s.cloudflareWorkerUrl.trim())
            .putString("cf_worker_secret", s.cloudflareWorkerSecret.trim())
            .putString("voice_mode", s.voiceMode.name)
            .putString("schedule_time_ist", s.scheduleTimeIst)
            .putBoolean("strict_daily_lock", s.strictDailyLock)
            .apply()
    }

    private fun loadHistory(): List<DailyReelRecord> {
        val raw = prefs.getString("reel_history_json", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> parseRecord(arr.optJSONObject(i)) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveHistory(records: List<DailyReelRecord>) {
        val arr = JSONArray()
        records.forEach { arr.put(serializeRecord(it)) }
        prefs.edit().putString("reel_history_json", arr.toString()).apply()
    }

    private fun loadScheduledJob(): ScheduledJobState {
        val raw = prefs.getString("scheduled_job_json", null) ?: return ScheduledJobState()
        return try {
            val o = JSONObject(raw)
            ScheduledJobState(
                istDate = o.optString("istDate"),
                scheduleTimeIst = o.optString("scheduleTimeIst", "20:30"),
                scheduledAtUtcIso = o.optString("scheduledAtUtcIso"),
                videoUrl = o.optString("videoUrl"),
                caption = o.optString("caption"),
                registeredWithWorker = o.optBoolean("registeredWithWorker"),
                workerStatusMessage = o.optString("workerStatusMessage"),
                wakeLockArmed = o.optBoolean("wakeLockArmed"),
                autoPublishedToday = o.optBoolean("autoPublishedToday")
            )
        } catch (_: Exception) {
            ScheduledJobState()
        }
    }

    private fun saveScheduledJob(job: ScheduledJobState) {
        val o = JSONObject().apply {
            put("istDate", job.istDate)
            put("scheduleTimeIst", job.scheduleTimeIst)
            put("scheduledAtUtcIso", job.scheduledAtUtcIso)
            put("videoUrl", job.videoUrl)
            put("caption", job.caption)
            put("registeredWithWorker", job.registeredWithWorker)
            put("workerStatusMessage", job.workerStatusMessage)
            put("wakeLockArmed", job.wakeLockArmed)
            put("autoPublishedToday", job.autoPublishedToday)
        }
        prefs.edit().putString("scheduled_job_json", o.toString()).apply()
    }

    private fun serializeRecord(r: DailyReelRecord): JSONObject {
        val s = r.script
        val scriptObj = JSONObject().apply {
            put("id", s.id)
            put("istDate", s.istDate)
            put("mood", s.mood.id)
            put("hook", s.hook)
            put("lines", JSONArray(s.lines))
            put("caption", s.caption)
            put("hashtagsBig", JSONArray(s.hashtagsBig))
            put("hashtagsMedium", JSONArray(s.hashtagsMedium))
            put("hashtagsNiche", JSONArray(s.hashtagsNiche))
            put("createdAtMs", s.createdAtMs)
        }
        val obj = JSONObject().apply {
            put("istDate", r.istDate)
            put("script", scriptObj)
            put("renderedMp4Path", r.renderedMp4Path ?: JSONObject.NULL)
            put("renderedDurationMs", r.renderedDurationMs)
            put("cloudinaryUrl", r.cloudinaryUrl ?: JSONObject.NULL)
            put("igReelMediaId", r.igReelMediaId ?: JSONObject.NULL)
            put("igStoryMediaId", r.igStoryMediaId ?: JSONObject.NULL)
            put("publishedAtMs", r.publishedAtMs ?: JSONObject.NULL)
        }
        r.coachReview?.let { c ->
            obj.put("coachReview", JSONObject().apply {
                put("score", c.score)
                put("verdict", c.verdict)
                put("strengths", JSONArray(c.strengths))
                put("improvements", JSONArray(c.improvements))
                put("alternativeHooks", JSONArray(c.alternativeHooks))
            })
        }
        val segArr = JSONArray()
        r.voiceSegments.forEach { seg ->
            segArr.put(JSONObject().apply {
                put("index", seg.index)
                put("label", seg.label)
                put("text", seg.text)
                put("wavFilePath", seg.wavFilePath ?: JSONObject.NULL)
                put("durationMs", seg.durationMs)
            })
        }
        obj.put("voiceSegments", segArr)
        return obj
    }

    private fun parseRecord(o: JSONObject?): DailyReelRecord? {
        if (o == null) return null
        val sObj = o.optJSONObject("script") ?: return null
        val script = ReelScript(
            id = sObj.optString("id"),
            istDate = sObj.optString("istDate"),
            mood = ShayariMood.fromId(sObj.optString("mood")),
            hook = sObj.optString("hook"),
            lines = jsonArrayToList(sObj.optJSONArray("lines")),
            caption = sObj.optString("caption"),
            hashtagsBig = jsonArrayToList(sObj.optJSONArray("hashtagsBig")),
            hashtagsMedium = jsonArrayToList(sObj.optJSONArray("hashtagsMedium")),
            hashtagsNiche = jsonArrayToList(sObj.optJSONArray("hashtagsNiche")),
            createdAtMs = sObj.optLong("createdAtMs")
        )
        val coachObj = o.optJSONObject("coachReview")
        val coach = if (coachObj != null) {
            ViralCoachReview(
                score = coachObj.optInt("score"),
                verdict = coachObj.optString("verdict"),
                strengths = jsonArrayToList(coachObj.optJSONArray("strengths")),
                improvements = jsonArrayToList(coachObj.optJSONArray("improvements")),
                alternativeHooks = jsonArrayToList(coachObj.optJSONArray("alternativeHooks"))
            )
        } else null

        val segArr = o.optJSONArray("voiceSegments")
        val segments = if (segArr != null) {
            (0 until segArr.length()).mapNotNull { idx ->
                val so = segArr.optJSONObject(idx) ?: return@mapNotNull null
                VoiceSegment(
                    index = so.optInt("index"),
                    label = so.optString("label"),
                    text = so.optString("text"),
                    wavFilePath = so.optString("wavFilePath").takeIf { it.isNotBlank() && it != "null" },
                    durationMs = so.optLong("durationMs")
                )
            }
        } else emptyList()

        return DailyReelRecord(
            istDate = o.optString("istDate"),
            script = script,
            coachReview = coach,
            voiceSegments = segments,
            renderedMp4Path = o.optString("renderedMp4Path").takeIf { it.isNotBlank() && it != "null" },
            renderedDurationMs = o.optLong("renderedDurationMs"),
            cloudinaryUrl = o.optString("cloudinaryUrl").takeIf { it.isNotBlank() && it != "null" },
            igReelMediaId = o.optString("igReelMediaId").takeIf { it.isNotBlank() && it != "null" },
            igStoryMediaId = o.optString("igStoryMediaId").takeIf { it.isNotBlank() && it != "null" },
            publishedAtMs = if (o.has("publishedAtMs") && !o.isNull("publishedAtMs")) o.optLong("publishedAtMs") else null
        )
    }

    private fun jsonArrayToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
    }
}
