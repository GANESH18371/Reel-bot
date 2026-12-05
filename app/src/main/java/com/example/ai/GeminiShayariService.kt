package com.example.ai

import android.util.Log
import com.example.model.DailyReelRecord
import com.example.model.ModelAttemptLog
import com.example.model.ReelScript
import com.example.model.ShayariMood
import com.example.model.UserSettings
import com.example.model.ViralCoachReview
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val TAG = "GeminiShayariService"
const val OFFLINE_ERROR_MESSAGE = "Internet nahi hai"

data class GeminiTestOutcome(
    val message: String,
    val attemptLogs: List<ModelAttemptLog>
)

private enum class ProbeThinkingMode {
    BUDGET_ZERO,
    LEVEL_LOW,
    NONE
}

class GeminiShayariService(
    private val isOnlineCheck: () -> Boolean = { true },
    baseClient: OkHttpClient = OkHttpClient()
) {
    private val modelsHttpClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(MODELS_LIST_TIMEOUT_SEC, TimeUnit.SECONDS)
        .readTimeout(MODELS_LIST_TIMEOUT_SEC, TimeUnit.SECONDS)
        .writeTimeout(MODELS_LIST_TIMEOUT_SEC, TimeUnit.SECONDS)
        .callTimeout(MODELS_LIST_TIMEOUT_SEC, TimeUnit.SECONDS)
        .build()

    private val generateHttpClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(MODELS_LIST_TIMEOUT_SEC, TimeUnit.SECONDS)
        .readTimeout(GENERATE_CONTENT_TIMEOUT_SEC, TimeUnit.SECONDS)
        .writeTimeout(30L, TimeUnit.SECONDS)
        .callTimeout(GENERATE_CONTENT_TIMEOUT_SEC, TimeUnit.SECONDS)
        .build()

    private val coupletSchema = Schema.obj(
        properties = mapOf(
            "line1" to Schema.string(description = "First spoken line of this Hinglish couplet (6-13 words, natural pauses with '...' or commas)"),
            "line2" to Schema.string(description = "Second spoken line completing the thought (6-13 words, natural conversational Hinglish)")
        )
    )

    private val scriptSchema = Schema.obj(
        properties = mapOf(
            "blocks" to Schema.array(
                items = coupletSchema,
                description = "Exactly 6 two-line couplet blocks (12-25 words per block). Block 1 is a personal hook; Blocks 2-3 memory; Block 4 helplessness; Blocks 5-6 silent acceptance ending softly."
            ),
            "caption" to Schema.string(description = "Raw relatable Hinglish Instagram Reel caption with subtle CTA"),
            "hashtagsBig" to Schema.array(
                items = Schema.string(),
                description = "3 high-volume hashtags without # prefix"
            ),
            "hashtagsMedium" to Schema.array(
                items = Schema.string(),
                description = "4 medium-competition Hinglish shayari hashtags without # prefix"
            ),
            "hashtagsNiche" to Schema.array(
                items = Schema.string(),
                description = "3 niche sad-shayari community hashtags without # prefix"
            ),
            "mood" to Schema.string(description = "Exact mood title")
        )
    )

    private val coachSchema = Schema.obj(
        properties = mapOf(
            "score" to Schema.integer(description = "Hook virality score from 1 to 10"),
            "verdict" to Schema.string(description = "Short 1-sentence verdict on retention & emotional pull"),
            "strengths" to Schema.array(
                items = Schema.string(),
                description = "2-3 specific strengths of the 2-line opening block"
            ),
            "improvements" to Schema.array(
                items = Schema.string(),
                description = "2-3 actionable improvements for 3-second hold rate"
            ),
            "alternativeHooks" to Schema.array(
                items = coupletSchema,
                description = "3 stronger two-line personal Hinglish opening couplets (12-25 words each)"
            )
        )
    )

    private fun scriptGenerationConfig() = generationConfig {
        responseMimeType = "application/json"
        responseSchema = scriptSchema
        maxOutputTokens = 4096
    }

    private fun coachGenerationConfig() = generationConfig {
        responseMimeType = "application/json"
        responseSchema = coachSchema
        maxOutputTokens = 4096
    }

    private fun requireOnline() {
        if (!isOnlineCheck()) {
            throw IllegalStateException(OFFLINE_ERROR_MESSAGE)
        }
    }

    suspend fun generateDailyScript(
        istDate: String,
        mood: ShayariMood,
        previousHistory: List<DailyReelRecord>,
        settings: UserSettings,
        onModelResolved: (ResolvedModelSelection) -> Unit
    ): ReelScript {
        requireOnline()

        val recentBlock = previousHistory.take(15).joinToString("\n") { rec ->
            "- [${rec.istDate} | ${rec.script.mood.title}] Hook: ${rec.script.hook.replace("\n", " / ")}"
        }

        val prompt = buildString {
            appendLine("You write deeply relatable, spoken-word Hinglish sad-shayari Reels for late-night Instagram listeners.")
            appendLine("Create ONE original story for today ($istDate) for Mood: ${mood.title} (${mood.subtitle}).")
            appendLine()
            appendLine("CRITICAL STRUCTURE (6 TWO-LINE BLOCKS):")
            appendLine("- Generate EXACTLY 6 blocks. Each block MUST have 2 lines (`line1` and `line2`) forming a complete two-line couplet.")
            appendLine("- NEVER generate a one-line block. Each block MUST be 12 to 25 words total across `line1` + `line2`.")
            appendLine()
            appendLine("VOICE & LANGUAGE STYLE:")
            appendLine("- Write like a real person speaking in quiet pain — NOT poetic textbook or heavy mushaira Urdu/Hindi.")
            appendLine("- Use everyday Roman-Hindi / Hinglish, broken sentences, natural breathing pauses with '...' and commas, and small real words like 'yaar', 'bas', 'ab', 'kaash', 'na'.")
            appendLine("- NO Devanagari script, NO emojis inside the spoken lines.")
            appendLine()
            appendLine("EMOTIONAL ARC ACROSS THE 6 BLOCKS:")
            appendLine("1. Block 1 (Hurt / Personal Hook): Must stop the scroll immediately and feel deeply personal, e.g. 'Tumne ek baar bhi nahi poocha...' style.")
            appendLine("2. Block 2 (Memory): A small, vivid everyday memory that still stings.")
            appendLine("3. Block 3 (Memory): How effortless things used to feel back then vs today's silence.")
            appendLine("4. Block 4 (Helplessness): Trying to pretend you're okay, checking your phone, unable to move on.")
            appendLine("5. Block 5 (Silent Acceptance): Letting go quietly without anger or drama.")
            appendLine("6. Block 6 (Final Soft Hit): Must hit the hardest emotionally and end very softly.")
            appendLine()
            appendLine("Also include: 1 short Hinglish caption + 3 big, 4 medium, 3 niche hashtags (10 total).")
            if (recentBlock.isNotBlank()) {
                appendLine()
                appendLine("NEVER REPEAT OR PARAPHRASE THESE EARLIER STORIES:")
                appendLine(recentBlock)
            }
        }

        val rawText = if (settings.geminiApiKey.isNotBlank()) {
            executeForStoryGeneration(
                settings = settings,
                onModelResolved = onModelResolved
            ) { modelName ->
                callDirectGenerateContent(
                    apiKey = settings.geminiApiKey,
                    modelName = modelName,
                    prompt = prompt,
                    schemaJson = scriptRestSchemaJson(),
                    temperature = 0.92
                )
            }
        } else {
            val firebaseModelName = settings.activeGeminiModel.ifBlank { GEMINI_FALLBACK_MODEL }
            val model = Firebase.ai.generativeModel(
                modelName = firebaseModelName,
                generationConfig = scriptGenerationConfig()
            )
            withTimeout(GENERATE_CONTENT_TIMEOUT_SEC * 1000L) {
                val sb = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString()
            }
        }

        val jsonString = extractJsonPayload(rawText)
        if (jsonString.isBlank()) {
            throw IllegalStateException("Gemini returned an empty response.")
        }

        val json = JSONObject(jsonString)
        val blocksArr = json.optJSONArray("blocks")
        val couplets = mutableListOf<String>()
        if (blocksArr != null) {
            for (i in 0 until blocksArr.length()) {
                val item = blocksArr.opt(i)
                val couplet = when (item) {
                    is JSONObject -> {
                        val l1 = item.optString("line1").trim()
                        val l2 = item.optString("line2").trim()
                        ensureTwoLines(l1, l2)
                    }
                    is String -> ensureTwoLines(item.trim(), "")
                    else -> null
                }
                if (!couplet.isNullOrBlank()) {
                    couplets.add(couplet)
                }
            }
        }

        val normalizedBlocks = couplets.take(6).toMutableList()
        while (normalizedBlocks.size < 6 && normalizedBlocks.isNotEmpty()) {
            normalizedBlocks.add(normalizedBlocks.last())
        }
        if (normalizedBlocks.isEmpty()) {
            throw IllegalStateException("Generated shayari payload missing two-line blocks.")
        }

        fun extractTags(key: String, limit: Int): List<String> {
            val arr = json.optJSONArray(key) ?: return emptyList()
            return (0 until arr.length())
                .mapNotNull { arr.optString(it).trim().takeIf { s -> s.isNotBlank() } }
                .map { if (it.startsWith("#")) it else "#$it" }
                .take(limit)
        }

        val hookBlock = normalizedBlocks.first()

        return ReelScript(
            id = UUID.randomUUID().toString(),
            istDate = istDate,
            mood = mood,
            hook = hookBlock,
            lines = normalizedBlocks,
            caption = json.optString("caption").trim().ifBlank { hookBlock.replace("\n", " ") },
            hashtagsBig = extractTags("hashtagsBig", 3),
            hashtagsMedium = extractTags("hashtagsMedium", 4),
            hashtagsNiche = extractTags("hashtagsNiche", 3),
            createdAtMs = System.currentTimeMillis()
        )
    }

    private fun ensureTwoLines(line1: String, line2: String): String? {
        if (line1.isBlank() && line2.isBlank()) return null
        if (line1.isNotBlank() && line2.isNotBlank()) return "$line1\n$line2"
        val combined = (line1.ifBlank { line2 }).trim()
        if (combined.contains("\n")) return combined
        val words = combined.split(Regex("\\s+"))
        if (words.size >= 4) {
            val mid = words.size / 2
            return "${words.take(mid).joinToString(" ")}\n${words.drop(mid).joinToString(" ")}"
        }
        return "$combined...\nbas yahi kehna tha."
    }

    suspend fun evaluateViralCoach(
        script: ReelScript,
        settings: UserSettings,
        onModelResolved: (ResolvedModelSelection) -> Unit
    ): ViralCoachReview {
        requireOnline()

        val prompt = buildString {
            appendLine("You are an Instagram Reels retention strategist for raw Hinglish spoken-word shayari.")
            appendLine("Score Block 1 (the opening 2-line personal hook) out of 10 and suggest sharper improvements.")
            appendLine("Mood: ${script.mood.title}")
            appendLine("All 6 Two-Line Blocks:")
            script.lines.forEachIndexed { i, block ->
                appendLine("Block ${i + 1}: ${block.replace("\n", " / ")}")
            }
            appendLine()
            appendLine("Provide:")
            appendLine("- score: integer 1..10 (be honest and strict)")
            appendLine("- verdict: 1 concise sentence")
            appendLine("- strengths: 2-3 crisp bullets")
            appendLine("- improvements: 2-3 specific edits for 3s retention, saves, and shares")
            appendLine("- alternativeHooks: 3 stronger TWO-LINE personal Hinglish opening couplets (12-25 words each, with '...' pauses and everyday words like yaar, bas, ab, kaash)")
        }

        val rawText = if (settings.geminiApiKey.isNotBlank()) {
            executeForStoryGeneration(
                settings = settings,
                onModelResolved = onModelResolved
            ) { modelName ->
                callDirectGenerateContent(
                    apiKey = settings.geminiApiKey,
                    modelName = modelName,
                    prompt = prompt,
                    schemaJson = coachRestSchemaJson(),
                    temperature = 0.85
                )
            }
        } else {
            val firebaseModelName = settings.activeGeminiModel.ifBlank { GEMINI_FALLBACK_MODEL }
            val model = Firebase.ai.generativeModel(
                modelName = firebaseModelName,
                generationConfig = coachGenerationConfig()
            )
            withTimeout(GENERATE_CONTENT_TIMEOUT_SEC * 1000L) {
                val sb = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString()
            }
        }

        val jsonString = extractJsonPayload(rawText)
        if (jsonString.isBlank()) {
            throw IllegalStateException("Viral Coach returned an empty response.")
        }
        val json = JSONObject(jsonString)
        fun readArr(k: String): List<String> {
            val a = json.optJSONArray(k) ?: return emptyList()
            return (0 until a.length()).mapNotNull { a.optString(it).trim().takeIf { s -> s.isNotBlank() } }
        }
        val altHooks = mutableListOf<String>()
        val hooksArr = json.optJSONArray("alternativeHooks")
        if (hooksArr != null) {
            for (i in 0 until hooksArr.length()) {
                val item = hooksArr.opt(i)
                val couplet = when (item) {
                    is JSONObject -> ensureTwoLines(item.optString("line1").trim(), item.optString("line2").trim())
                    is String -> ensureTwoLines(item.trim(), "")
                    else -> null
                }
                if (!couplet.isNullOrBlank()) altHooks.add(couplet)
            }
        }

        return ViralCoachReview(
            score = json.optInt("score", 7).coerceIn(1, 10),
            verdict = json.optString("verdict").trim(),
            strengths = readArr("strengths"),
            improvements = readArr("improvements"),
            alternativeHooks = altHooks.take(3)
        )
    }

    /**
     * Tests connectivity or re-detects working models using the cheapest candidates first:
     * gemini-flash-latest -> flash-lite -> newest flash (at most 4 candidates),
     * sending a tiny "Reply with OK" request (maxOutputTokens 20, minimum thinking).
     */
    suspend fun testConnection(
        settings: UserSettings,
        forceRedetect: Boolean = false,
        onModelResolved: (ResolvedModelSelection) -> Unit
    ): GeminiTestOutcome {
        requireOnline()

        if (settings.geminiApiKey.isNotBlank()) {
            return executeDetectionProbe(
                settings = settings,
                forceRedetect = forceRedetect,
                onModelResolved = onModelResolved
            )
        } else {
            val firebaseModelName = settings.activeGeminiModel.ifBlank { GEMINI_FALLBACK_MODEL }
            val start = System.currentTimeMillis()
            val logs = mutableListOf<ModelAttemptLog>()
            try {
                val pingModel = Firebase.ai.generativeModel(
                    modelName = firebaseModelName,
                    generationConfig = generationConfig {
                        maxOutputTokens = 20
                        temperature = 0.0f
                    }
                )
                val reply = withTimeout(GENERATE_CONTENT_TIMEOUT_SEC * 1000L) {
                    pingModel.generateContent("Reply with OK").text.orEmpty()
                }
                val elapsed = System.currentTimeMillis() - start
                if (reply.isBlank()) throw IllegalStateException("Firebase AI Logic returned empty text.")
                logs.add(
                    ModelAttemptLog(
                        modelName = firebaseModelName,
                        succeeded = true,
                        statusCodeOrType = "200 OK",
                        durationMs = elapsed
                    )
                )
                onModelResolved(
                    ResolvedModelSelection(
                        workingModel = firebaseModelName,
                        bestGenerationModel = firebaseModelName,
                        candidateList = listOf(firebaseModelName),
                        fetchedAtMs = System.currentTimeMillis(),
                        keyFingerprint = ""
                    )
                )
                return GeminiTestOutcome(
                    message = "Connected via Firebase AI Logic ($firebaseModelName)",
                    attemptLogs = logs
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val elapsed = System.currentTimeMillis() - start
                val (statusType, detail) = GeminiModelSelector.classifyAttemptStatus(e)
                logs.add(
                    ModelAttemptLog(
                        modelName = firebaseModelName,
                        succeeded = false,
                        statusCodeOrType = statusType,
                        durationMs = elapsed,
                        errorMessage = detail
                    )
                )
                throw GeminiMultiAttemptException(
                    message = "Firebase AI failed ($statusType): $detail",
                    attemptLogs = logs,
                    cause = e
                )
            }
        }
    }

    private suspend fun executeDetectionProbe(
        settings: UserSettings,
        forceRedetect: Boolean,
        onModelResolved: (ResolvedModelSelection) -> Unit
    ): GeminiTestOutcome = withContext(Dispatchers.IO) {
        val apiKey = settings.geminiApiKey.trim()
        val keyFp = GeminiModelSelector.fingerprintKey(apiKey)
        val now = System.currentTimeMillis()
        val isCacheFresh = !forceRedetect &&
            settings.geminiCandidateModels.isNotEmpty() &&
            settings.geminiKeyFingerprint == keyFp &&
            settings.geminiModelLastCheckedMs > 0L &&
            (now - settings.geminiModelLastCheckedMs) < MODEL_CACHE_TTL_MS

        val attemptLogs = mutableListOf<ModelAttemptLog>()
        var lastError: Throwable? = null
        var fetchedAt = settings.geminiModelLastCheckedMs

        var generationRanked = settings.geminiCandidateModels
        var detectionCandidates: List<String>

        if (isCacheFresh) {
            // Re-order cached candidates cheapest-first for Test Connection
            val cachedModels = settings.geminiCandidateModels.map {
                GeminiModelInfo(name = it, supportedGenerationMethods = listOf("generateContent"))
            }
            detectionCandidates = GeminiModelSelector.buildDetectionCandidateList(cachedModels)
        } else {
            val discoveryStart = System.currentTimeMillis()
            val discovered = try {
                val rawModels = GeminiModelSelector.fetchModels(modelsHttpClient, apiKey)
                fetchedAt = now
                generationRanked = GeminiModelSelector.buildCandidateList(rawModels)
                GeminiModelSelector.buildDetectionCandidateList(rawModels)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val elapsed = System.currentTimeMillis() - discoveryStart
                val (statusType, detail) = GeminiModelSelector.classifyAttemptStatus(e)
                attemptLogs.add(
                    ModelAttemptLog(
                        modelName = "GET /v1beta/models",
                        succeeded = false,
                        statusCodeOrType = statusType,
                        durationMs = elapsed,
                        errorMessage = detail
                    )
                )
                lastError = e
                fetchedAt = 0L
                generationRanked = listOf(GEMINI_FALLBACK_MODEL)
                listOf(GEMINI_FALLBACK_MODEL)
            }
            detectionCandidates = discovered
        }

        val bestCandidate = generationRanked.firstOrNull() ?: GEMINI_FALLBACK_MODEL

        for (candidate in detectionCandidates.take(MAX_CANDIDATE_ATTEMPTS)) {
            val attemptStart = System.currentTimeMillis()
            try {
                callTinyProbeGenerateContent(apiKey = apiKey, modelName = candidate)
                val elapsed = System.currentTimeMillis() - attemptStart
                attemptLogs.add(
                    ModelAttemptLog(
                        modelName = candidate,
                        succeeded = true,
                        statusCodeOrType = "200 OK",
                        durationMs = elapsed
                    )
                )
                onModelResolved(
                    ResolvedModelSelection(
                        workingModel = candidate,
                        bestGenerationModel = bestCandidate,
                        candidateList = generationRanked,
                        fetchedAtMs = if (fetchedAt > 0L) fetchedAt else System.currentTimeMillis(),
                        keyFingerprint = keyFp
                    )
                )
                val label = if (forceRedetect) {
                    "Re-detected & verified working model: $candidate"
                } else {
                    "Connected via $candidate"
                }
                return@withContext GeminiTestOutcome(message = label, attemptLogs = attemptLogs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val elapsed = System.currentTimeMillis() - attemptStart
                val (statusType, detail) = GeminiModelSelector.classifyAttemptStatus(e)
                attemptLogs.add(
                    ModelAttemptLog(
                        modelName = candidate,
                        succeeded = false,
                        statusCodeOrType = statusType,
                        durationMs = elapsed,
                        errorMessage = detail
                    )
                )
                lastError = e
                Log.w(TAG, "Detection probe failed for '$candidate' ($statusType, ${elapsed}ms): $detail")
                if (!GeminiModelSelector.shouldMoveToNextCandidate(e)) {
                    break
                }
            }
        }

        val lastApiMessage = when (val err = lastError) {
            is GeminiApiHttpException -> "${err.statusCode} - ${err.apiMessage}"
            else -> err?.localizedMessage ?: "No Gemini candidates succeeded."
        }
        throw GeminiMultiAttemptException(
            message = "All Gemini models failed. Last API error: $lastApiMessage",
            attemptLogs = attemptLogs,
            cause = lastError
        )
    }

    /**
     * For real story generation / Viral Coach: uses the best working model first
     * (newest stable plain flash -> flash-lite -> gemini-flash-latest), running at most 4 candidates,
     * treating timeouts as "try next" with no retry on the same model.
     */
    private suspend fun executeForStoryGeneration(
        settings: UserSettings,
        onModelResolved: (ResolvedModelSelection) -> Unit,
        requestBlock: (modelName: String) -> String
    ): String = withContext(Dispatchers.IO) {
        val apiKey = settings.geminiApiKey.trim()
        val keyFp = GeminiModelSelector.fingerprintKey(apiKey)
        val now = System.currentTimeMillis()
        val isCacheFresh = settings.geminiCandidateModels.isNotEmpty() &&
            settings.geminiKeyFingerprint == keyFp &&
            settings.geminiModelLastCheckedMs > 0L &&
            (now - settings.geminiModelLastCheckedMs) < MODEL_CACHE_TTL_MS

        val attemptLogs = mutableListOf<ModelAttemptLog>()
        var lastError: Throwable? = null
        var failedBestModel: String? = null

        if (isCacheFresh) {
            val bestModel = settings.geminiCandidateModels.firstOrNull()
                ?: settings.activeGeminiModel.ifBlank { GEMINI_FALLBACK_MODEL }
            val start = System.currentTimeMillis()
            try {
                val result = requestBlock(bestModel)
                if (settings.activeGeminiModel != bestModel) {
                    onModelResolved(
                        ResolvedModelSelection(
                            workingModel = bestModel,
                            bestGenerationModel = bestModel,
                            candidateList = settings.geminiCandidateModels,
                            fetchedAtMs = settings.geminiModelLastCheckedMs,
                            keyFingerprint = keyFp
                        )
                    )
                }
                return@withContext result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val elapsed = System.currentTimeMillis() - start
                val (statusType, detail) = GeminiModelSelector.classifyAttemptStatus(e)
                attemptLogs.add(
                    ModelAttemptLog(
                        modelName = bestModel,
                        succeeded = false,
                        statusCodeOrType = statusType,
                        durationMs = elapsed,
                        errorMessage = detail
                    )
                )
                Log.w(TAG, "Best cached model '$bestModel' failed ($statusType); refreshing /v1beta/models", e)
                failedBestModel = bestModel
                lastError = e
                if (!GeminiModelSelector.shouldMoveToNextCandidate(e)) {
                    throw GeminiMultiAttemptException(
                        message = "All Gemini models failed. Last API error: $detail",
                        attemptLogs = attemptLogs,
                        cause = e
                    )
                }
            }
        }

        // First use, > 24h elapsed, or cached best model failed -> query GET /v1beta/models
        var fetchedAt = now
        val discoveryStart = System.currentTimeMillis()
        val candidates = try {
            val rawModels = GeminiModelSelector.fetchModels(modelsHttpClient, apiKey)
            GeminiModelSelector.buildCandidateList(rawModels)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - discoveryStart
            val (statusType, detail) = GeminiModelSelector.classifyAttemptStatus(e)
            attemptLogs.add(
                ModelAttemptLog(
                    modelName = "GET /v1beta/models",
                    succeeded = false,
                    statusCodeOrType = statusType,
                    durationMs = elapsed,
                    errorMessage = detail
                )
            )
            lastError = e
            fetchedAt = 0L
            listOf(GEMINI_FALLBACK_MODEL)
        }

        val remainingBudget = (MAX_CANDIDATE_ATTEMPTS - if (failedBestModel != null) 1 else 0).coerceAtLeast(1)
        val orderedToTry = (if (failedBestModel != null) {
            candidates.filterNot { it.equals(failedBestModel, ignoreCase = true) }
                .ifEmpty { listOf(GEMINI_FALLBACK_MODEL) }
        } else {
            candidates
        }).take(remainingBudget)

        for (candidate in orderedToTry) {
            val start = System.currentTimeMillis()
            try {
                val result = requestBlock(candidate)
                onModelResolved(
                    ResolvedModelSelection(
                        workingModel = candidate,
                        bestGenerationModel = candidate,
                        candidateList = candidates,
                        fetchedAtMs = if (fetchedAt > 0L) fetchedAt else System.currentTimeMillis(),
                        keyFingerprint = keyFp
                    )
                )
                return@withContext result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val elapsed = System.currentTimeMillis() - start
                val (statusType, detail) = GeminiModelSelector.classifyAttemptStatus(e)
                attemptLogs.add(
                    ModelAttemptLog(
                        modelName = candidate,
                        succeeded = false,
                        statusCodeOrType = statusType,
                        durationMs = elapsed,
                        errorMessage = detail
                    )
                )
                lastError = e
                Log.w(TAG, "Generation candidate '$candidate' failed ($statusType, ${elapsed}ms): $detail")
                if (!GeminiModelSelector.shouldMoveToNextCandidate(e)) {
                    break
                }
            }
        }

        val lastApiMessage = when (val err = lastError) {
            is GeminiApiHttpException -> "${err.statusCode} - ${err.apiMessage}"
            else -> err?.localizedMessage ?: "No Gemini candidates succeeded."
        }
        throw GeminiMultiAttemptException(
            message = "All Gemini models failed. Last API error: $lastApiMessage",
            attemptLogs = attemptLogs,
            cause = lastError
        )
    }

    /**
     * Sends a tiny fast probe ("Reply with OK", maxOutputTokens = 20, thinking minimized).
     * Never retries on timeout or non-thinking errors. Only switches thinkingBudget -> thinkingLevel "low"
     * if HTTP 400 immediately rejects the thinking field format.
     */
    private fun callTinyProbeGenerateContent(
        apiKey: String,
        modelName: String
    ): String {
        val majorVersion = GeminiModelSelector.parseVersion(modelName).first
        val initialMode = if (majorVersion >= 3) ProbeThinkingMode.LEVEL_LOW else ProbeThinkingMode.BUDGET_ZERO
        val modes = when (initialMode) {
            ProbeThinkingMode.BUDGET_ZERO -> listOf(ProbeThinkingMode.BUDGET_ZERO, ProbeThinkingMode.LEVEL_LOW, ProbeThinkingMode.NONE)
            ProbeThinkingMode.LEVEL_LOW -> listOf(ProbeThinkingMode.LEVEL_LOW, ProbeThinkingMode.BUDGET_ZERO, ProbeThinkingMode.NONE)
            ProbeThinkingMode.NONE -> listOf(ProbeThinkingMode.NONE)
        }

        var lastError: Throwable? = null
        for (mode in modes) {
            try {
                return executeSingleProbeCall(apiKey, modelName, mode)
            } catch (e: GeminiApiHttpException) {
                lastError = e
                val msg = e.apiMessage.lowercase()
                val isThinkingConfigRejected = e.statusCode == 400 &&
                    ("thinking" in msg || "thinkingbudget" in msg || "thinking_budget" in msg || "thinkinglevel" in msg)
                if (!isThinkingConfigRejected) {
                    throw e
                }
            }
        }
        throw lastError ?: IllegalStateException("Probe failed for $modelName")
    }

    private fun executeSingleProbeCall(
        apiKey: String,
        modelName: String,
        thinkingMode: ProbeThinkingMode
    ): String {
        val genConfig = JSONObject().apply {
            put("maxOutputTokens", 20)
            put("temperature", 0.0)
            when (thinkingMode) {
                ProbeThinkingMode.BUDGET_ZERO -> put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
                ProbeThinkingMode.LEVEL_LOW -> put("thinkingConfig", JSONObject().put("thinkingLevel", "low"))
                ProbeThinkingMode.NONE -> Unit
            }
        }
        val payload = JSONObject().apply {
            put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "Reply with OK")))
            ))
            put("generationConfig", genConfig)
        }
        val cleanModel = GeminiModelSelector.normalizeModelName(modelName)
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent"
        val req = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey.trim())
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        generateHttpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val apiMsg = GeminiModelSelector.extractErrorMessage(raw)
                throw GeminiApiHttpException(resp.code, apiMsg)
            }
            val root = JSONObject(raw)
            val candidates = root.optJSONArray("candidates")
                ?: throw IllegalStateException("No candidates in Gemini response")
            if (candidates.length() == 0) {
                throw IllegalStateException("Empty candidates array in Gemini response")
            }
            val text = candidates.getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
            if (text.isBlank()) {
                throw IllegalStateException("Gemini returned empty response.")
            }
            return text
        }
    }

    private fun callDirectGenerateContent(
        apiKey: String,
        modelName: String,
        prompt: String,
        schemaJson: JSONObject?,
        temperature: Double
    ): String {
        val payload = JSONObject().apply {
            put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            ))
            if (schemaJson != null) {
                put("generationConfig", JSONObject().apply {
                    put("responseMimeType", "application/json")
                    put("responseSchema", schemaJson)
                    put("temperature", temperature)
                })
            }
        }
        val cleanModel = GeminiModelSelector.normalizeModelName(modelName)
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent"
        val req = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey.trim())
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        generateHttpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val apiMsg = GeminiModelSelector.extractErrorMessage(raw)
                throw GeminiApiHttpException(resp.code, apiMsg)
            }
            val root = JSONObject(raw)
            val candidates = root.optJSONArray("candidates")
                ?: throw IllegalStateException("No candidates in Gemini response")
            if (candidates.length() == 0) {
                throw IllegalStateException("Empty candidates array in Gemini response")
            }
            val text = candidates.getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
            if (text.isBlank()) {
                throw IllegalStateException("Gemini returned empty response.")
            }
            return text
        }
    }

    private fun extractJsonPayload(rawText: String): String {
        val trimmed = rawText.trim()
        if (trimmed.startsWith("```")) {
            return trimmed
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        }
        return trimmed
    }

    private fun coupletRestSchemaJson(): JSONObject = JSONObject().apply {
        put("type", "OBJECT")
        put("properties", JSONObject().apply {
            put("line1", JSONObject().put("type", "STRING"))
            put("line2", JSONObject().put("type", "STRING"))
        })
        put("required", JSONArray(listOf("line1", "line2")))
    }

    private fun scriptRestSchemaJson(): JSONObject = JSONObject().apply {
        put("type", "OBJECT")
        put("properties", JSONObject().apply {
            put("blocks", JSONObject().put("type", "ARRAY").put("items", coupletRestSchemaJson()))
            put("caption", JSONObject().put("type", "STRING"))
            put("hashtagsBig", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING")))
            put("hashtagsMedium", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING")))
            put("hashtagsNiche", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING")))
            put("mood", JSONObject().put("type", "STRING"))
        })
        put("required", JSONArray(listOf("blocks", "caption", "hashtagsBig", "hashtagsMedium", "hashtagsNiche", "mood")))
    }

    private fun coachRestSchemaJson(): JSONObject = JSONObject().apply {
        put("type", "OBJECT")
        put("properties", JSONObject().apply {
            put("score", JSONObject().put("type", "INTEGER"))
            put("verdict", JSONObject().put("type", "STRING"))
            put("strengths", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING")))
            put("improvements", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING")))
            put("alternativeHooks", JSONObject().put("type", "ARRAY").put("items", coupletRestSchemaJson()))
        })
        put("required", JSONArray(listOf("score", "verdict", "strengths", "improvements", "alternativeHooks")))
    }
}
