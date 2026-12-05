package com.example.model

enum class ShayariMood(
    val id: String,
    val title: String,
    val subtitle: String,
    val topColorHex: Long,
    val bottomColorHex: Long,
    val accentColorHex: Long
) {
    LOVE_BETRAYAL(
        id = "love_betrayal",
        title = "Love Betrayal",
        subtitle = "Ishq & Bewafai",
        topColorHex = 0xFF1A0A14,
        bottomColorHex = 0xFF08090F,
        accentColorHex = 0xFFE94560
    ),
    FRIEND_BETRAYAL(
        id = "friend_betrayal",
        title = "Friend Betrayal",
        subtitle = "Dosti & Dhokha",
        topColorHex = 0xFF0A171F,
        bottomColorHex = 0xFF070910,
        accentColorHex = 0xFF5BC0BE
    ),
    LONELINESS(
        id = "loneliness",
        title = "Loneliness",
        subtitle = "Tanhai & Raat",
        topColorHex = 0xFF120F24,
        bottomColorHex = 0xFF07080E,
        accentColorHex = 0xFFA78BFA
    ),
    PARENTS_MEMORY(
        id = "parents_memory",
        title = "Parents' Memory",
        subtitle = "Maa-Baap ki Yaad",
        topColorHex = 0xFF1E150C,
        bottomColorHex = 0xFF090A0F,
        accentColorHex = 0xFFF5B041
    );

    companion object {
        fun fromId(id: String?): ShayariMood =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) || it.title.equals(id, ignoreCase = true) }
                ?: LOVE_BETRAYAL

        fun nextAfter(previous: ShayariMood?): ShayariMood {
            if (previous == null) return entries.first()
            val idx = entries.indexOf(previous)
            return entries[(idx + 1) % entries.size]
        }
    }
}

enum class VoiceMode(val label: String, val shortLabel: String) {
    ELEVEN_LABS("ElevenLabs Cloned Voice", "ElevenLabs"),
    MIC_RECORD("Record Own Voice (Mic)", "Own Mic"),
    GEMINI_TTS("Gemini TTS Fallback", "Gemini TTS");

    companion object {
        fun fromName(name: String?): VoiceMode =
            entries.firstOrNull { it.name == name } ?: GEMINI_TTS
    }
}

data class ReelScript(
    val id: String,
    val istDate: String,
    val mood: ShayariMood,
    val hook: String,
    val lines: List<String>,
    val caption: String,
    val hashtagsBig: List<String>,
    val hashtagsMedium: List<String>,
    val hashtagsNiche: List<String>,
    val createdAtMs: Long
) {
    val allHashtags: List<String>
        get() = hashtagsBig + hashtagsMedium + hashtagsNiche

    val fullInstagramCaption: String
        get() = buildString {
            append(caption.trim())
            if (allHashtags.isNotEmpty()) {
                append("\n\n")
                append(allHashtags.joinToString(" ") { tag ->
                    val clean = tag.trim()
                    if (clean.startsWith("#")) clean else "#$clean"
                })
            }
        }
}

data class ViralCoachReview(
    val score: Int,
    val verdict: String,
    val strengths: List<String>,
    val improvements: List<String>,
    val alternativeHooks: List<String>
)

data class VoiceSegment(
    val index: Int, // 0 = hook, 1..8 = lines
    val label: String,
    val text: String,
    val wavFilePath: String? = null,
    val durationMs: Long = 0L
)

enum class PublishStage(val label: String) {
    IDLE("Ready to Publish"),
    UPLOADING_CLOUDINARY("Uploading MP4 to Cloudinary"),
    CREATING_REEL("Creating IG Reel Container"),
    POLLING_REEL("Processing Reel on Instagram"),
    PUBLISHING_REEL("Publishing Reel to Feed & Reels"),
    CREATING_STORY("Creating IG Story Container"),
    POLLING_STORY("Processing Story on Instagram"),
    PUBLISHING_STORY("Publishing Story"),
    COMPLETED("Published Reel & Story"),
    FAILED("Publish Failed")
}

data class DailyReelRecord(
    val istDate: String,
    val script: ReelScript,
    val coachReview: ViralCoachReview? = null,
    val voiceSegments: List<VoiceSegment> = emptyList(),
    val renderedMp4Path: String? = null,
    val renderedDurationMs: Long = 0L,
    val cloudinaryUrl: String? = null,
    val igReelMediaId: String? = null,
    val igStoryMediaId: String? = null,
    val publishedAtMs: Long? = null
)

data class UserSettings(
    val geminiApiKey: String = "",
    val activeGeminiModel: String = "",
    val geminiModelLastCheckedMs: Long = 0L,
    val geminiCandidateModels: List<String> = emptyList(),
    val geminiKeyFingerprint: String = "",
    val elevenLabsApiKey: String = "",
    val elevenLabsVoiceId: String = "",
    val cloudinaryCloudName: String = "",
    val cloudinaryUploadPreset: String = "",
    val igUserId: String = "",
    val igAccessToken: String = "",
    val cloudflareWorkerUrl: String = "",
    val cloudflareWorkerSecret: String = "",
    val voiceMode: VoiceMode = VoiceMode.GEMINI_TTS,
    val scheduleTimeIst: String = "20:30",
    val strictDailyLock: Boolean = true
)

data class ScheduledJobState(
    val istDate: String = "",
    val scheduleTimeIst: String = "20:30",
    val scheduledAtUtcIso: String = "",
    val videoUrl: String = "",
    val caption: String = "",
    val registeredWithWorker: Boolean = false,
    val workerStatusMessage: String = "",
    val wakeLockArmed: Boolean = false,
    val autoPublishedToday: Boolean = false
)

data class IgReelInsight(
    val mediaId: String,
    val caption: String,
    val timestamp: String,
    val permalink: String,
    val thumbnailUrl: String?,
    val plays: Int,
    val reach: Int,
    val likes: Int,
    val saves: Int,
    val shares: Int,
    val matchedMood: ShayariMood?
)

data class MoodPerformanceStat(
    val mood: ShayariMood,
    val reelCount: Int,
    val avgPlays: Int,
    val avgReach: Int,
    val avgSaves: Int,
    val avgShares: Int,
    val avgLikes: Int
)

data class ModelAttemptLog(
    val modelName: String,
    val succeeded: Boolean,
    val statusCodeOrType: String,
    val durationMs: Long,
    val errorMessage: String = ""
)

data class ConnectionTestResult(
    val isTesting: Boolean = false,
    val success: Boolean? = null,
    val message: String = "",
    val latencyMs: Long = 0L,
    val attemptLogs: List<ModelAttemptLog> = emptyList()
)
