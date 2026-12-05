package com.example.ai

import com.example.model.ModelAttemptLog
import kotlinx.coroutines.TimeoutCancellationException
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.security.MessageDigest

const val GEMINI_FALLBACK_MODEL = "gemini-flash-latest"
const val MODEL_CACHE_TTL_MS = 24L * 60L * 60L * 1000L
const val MAX_CANDIDATE_ATTEMPTS = 4
const val MODELS_LIST_TIMEOUT_SEC = 20L
const val GENERATE_CONTENT_TIMEOUT_SEC = 60L

data class GeminiModelInfo(
    val name: String,
    val supportedGenerationMethods: List<String>
)

data class ResolvedModelSelection(
    val workingModel: String,
    val bestGenerationModel: String,
    val candidateList: List<String>,
    val fetchedAtMs: Long,
    val keyFingerprint: String
)

class GeminiApiHttpException(
    val statusCode: Int,
    val apiMessage: String
) : IllegalStateException("Gemini API HTTP $statusCode: $apiMessage")

class GeminiMultiAttemptException(
    message: String,
    val attemptLogs: List<ModelAttemptLog>,
    cause: Throwable? = null
) : IllegalStateException(message, cause)

object GeminiModelSelector {

    private val EXCLUDED_NAME_TOKENS = listOf(
        "image",
        "tts",
        "live",
        "audio",
        "embedding",
        "vision",
        "robotics",
        "exp"
    )

    private val GEMINI_VERSION_REGEX =
        Regex("""gemini-(\d+)(?:\.(\d+))?(?:-|$)""", RegexOption.IGNORE_CASE)
    private val BEFORE_FLASH_VERSION_REGEX =
        Regex("""(\d+)(?:\.(\d+))?[^a-zA-Z0-9]*flash""", RegexOption.IGNORE_CASE)
    private val ANY_VERSION_REGEX =
        Regex("""(\d+)(?:\.(\d+))?""")

    fun normalizeModelName(rawName: String): String =
        rawName.trim().removePrefix("models/")

    fun fingerprintKey(apiKey: String): String {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) return ""
        val digest = MessageDigest.getInstance("SHA-256").digest(trimmed.toByteArray())
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    fun parseVersion(modelName: String): Pair<Int, Int> {
        val clean = normalizeModelName(modelName)
        val match = GEMINI_VERSION_REGEX.find(clean)
            ?: BEFORE_FLASH_VERSION_REGEX.find(clean)
            ?: ANY_VERSION_REGEX.find(clean)
            ?: return -1 to -1
        val major = match.groupValues[1].toIntOrNull() ?: -1
        val minor = match.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        return major to minor
    }

    private fun isLiteModel(name: String): Boolean =
        name.contains("flash-lite", ignoreCase = true) || name.contains("-lite", ignoreCase = true)

    private fun filterEligibleFlashModels(models: List<GeminiModelInfo>): List<String> {
        return models.asSequence()
            .filter { model ->
                model.supportedGenerationMethods.any { it.equals("generateContent", ignoreCase = true) }
            }
            .map { normalizeModelName(it.name) }
            .filter { name ->
                name.isNotBlank() &&
                    name.contains("flash", ignoreCase = true) &&
                    EXCLUDED_NAME_TOKENS.none { token -> name.contains(token, ignoreCase = true) } &&
                    !name.equals(GEMINI_FALLBACK_MODEL, ignoreCase = true)
            }
            .distinct()
            .toList()
    }

    /**
     * Ranks models for real story generation: highest version first, stable before preview,
     * plain "flash" before "flash-lite", with "gemini-flash-latest" as last fallback.
     */
    fun buildCandidateList(models: List<GeminiModelInfo>): List<String> {
        val filtered = filterEligibleFlashModels(models)
        val ranked = filtered.sortedWith(
            compareByDescending<String> { parseVersion(it).first }
                .thenByDescending { parseVersion(it).second }
                .thenBy { it.contains("preview", ignoreCase = true) }
                .thenBy { isLiteModel(it) }
                .thenBy { it.length }
                .thenBy { it }
        )
        return ranked + GEMINI_FALLBACK_MODEL
    }

    /**
     * Ranks models for Test Connection / Re-detect (cheapest first, max 4 candidates):
     * 1. "gemini-flash-latest"
     * 2. "flash-lite" models (newest version first, stable before preview)
     * 3. Newest plain "flash" models (newest version first, stable before preview)
     */
    fun buildDetectionCandidateList(models: List<GeminiModelInfo>): List<String> {
        val filtered = filterEligibleFlashModels(models)
        val liteFirstComparator = compareBy<String> { !isLiteModel(it) }
            .thenByDescending { parseVersion(it).first }
            .thenByDescending { parseVersion(it).second }
            .thenBy { it.contains("preview", ignoreCase = true) }
            .thenBy { it.length }
            .thenBy { it }

        val rankedRemainder = filtered.sortedWith(liteFirstComparator)
        return (listOf(GEMINI_FALLBACK_MODEL) + rankedRemainder)
            .distinct()
            .take(MAX_CANDIDATE_ATTEMPTS)
    }

    fun buildTtsCandidateList(models: List<GeminiModelInfo>): List<String> {
        val filtered = models.asSequence()
            .filter { model ->
                model.supportedGenerationMethods.any { it.equals("generateContent", ignoreCase = true) }
            }
            .map { normalizeModelName(it.name) }
            .filter { name ->
                name.isNotBlank() &&
                    name.contains("flash", ignoreCase = true) &&
                    name.contains("tts", ignoreCase = true)
            }
            .distinct()
            .toList()

        val ranked = filtered.sortedWith(
            compareByDescending<String> { parseVersion(it).first }
                .thenByDescending { parseVersion(it).second }
                .thenBy { it.contains("preview", ignoreCase = true) }
                .thenBy { it.length }
                .thenBy { it }
        )

        return (ranked + GEMINI_FALLBACK_MODEL).take(MAX_CANDIDATE_ATTEMPTS)
    }

    fun fetchModels(httpClient: OkHttpClient, apiKey: String): List<GeminiModelInfo> {
        val collected = mutableListOf<GeminiModelInfo>()
        val seenTokens = mutableSetOf<String>()
        var pageToken: String? = null
        var pageCount = 0

        while (pageCount < 20) {
            val urlBuilder = "https://generativelanguage.googleapis.com/v1beta/models"
                .toHttpUrl()
                .newBuilder()
            if (!pageToken.isNullOrBlank()) {
                urlBuilder.addQueryParameter("pageToken", pageToken)
            }

            val req = Request.Builder()
                .url(urlBuilder.build())
                .addHeader("x-goog-api-key", apiKey.trim())
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val apiErr = extractErrorMessage(raw)
                    throw GeminiApiHttpException(resp.code, apiErr)
                }
                val root = JSONObject(raw)
                val modelsArr = root.optJSONArray("models")
                if (modelsArr != null) {
                    for (i in 0 until modelsArr.length()) {
                        val obj = modelsArr.optJSONObject(i) ?: continue
                        val name = obj.optString("name").trim()
                        val methodsArr = obj.optJSONArray("supportedGenerationMethods")
                        val methods = buildList {
                            if (methodsArr != null) {
                                for (m in 0 until methodsArr.length()) {
                                    val v = methodsArr.optString(m).trim()
                                    if (v.isNotEmpty()) add(v)
                                }
                            }
                        }
                        if (name.isNotEmpty()) {
                            collected.add(GeminiModelInfo(name = name, supportedGenerationMethods = methods))
                        }
                    }
                }
                val next = root.optString("nextPageToken").trim()
                if (next.isBlank() || !seenTokens.add(next)) {
                    return collected
                }
                pageToken = next
                pageCount++
            }
        }
        return collected
    }

    fun extractErrorMessage(rawBody: String): String {
        val parsed = runCatching {
            JSONObject(rawBody).getJSONObject("error").getString("message")
        }.getOrNull()
        return parsed?.takeIf { it.isNotBlank() } ?: rawBody.trim().ifBlank { "Unknown API error" }.take(240)
    }

    fun isTimeoutError(error: Throwable?): Boolean {
        var cur: Throwable? = error
        while (cur != null) {
            if (cur is SocketTimeoutException ||
                cur is InterruptedIOException ||
                cur is TimeoutCancellationException
            ) {
                return true
            }
            if (cur is GeminiApiHttpException && cur.statusCode in listOf(408, 504)) {
                return true
            }
            val msg = cur.message.orEmpty().lowercase()
            if ("timeout" in msg || "timed out" in msg) {
                return true
            }
            cur = cur.cause
        }
        return false
    }

    fun classifyAttemptStatus(error: Throwable): Pair<String, String> {
        if (isTimeoutError(error)) {
            return "Timeout" to (error.localizedMessage ?: "Request timed out")
        }
        if (error is GeminiApiHttpException) {
            return "HTTP ${error.statusCode}" to error.apiMessage
        }
        val msg = error.localizedMessage ?: error.javaClass.simpleName
        return "Error" to msg
    }

    fun shouldMoveToNextCandidate(error: Throwable): Boolean {
        if (isTimeoutError(error)) return true
        if (error is GeminiApiHttpException) {
            if (error.statusCode in listOf(403, 404, 429, 500, 503, 504)) return true
            val msg = error.apiMessage.lowercase()
            if (isQuotaOrBillingOrModelMessage(msg)) return true
            if (error.statusCode == 400 && !msg.contains("api key") && !msg.contains("api_key_invalid")) {
                return true
            }
            return false
        }
        val msg = error.message.orEmpty().lowercase()
        return isQuotaOrBillingOrModelMessage(msg) || "empty response" in msg || "no candidates" in msg
    }

    private fun isQuotaOrBillingOrModelMessage(msgLower: String): Boolean {
        return listOf(
            "quota",
            "billing",
            "resource_exhausted",
            "resource exhausted",
            "rate limit",
            "too many requests",
            "exceeded",
            "not found",
            "not supported",
            "permission",
            "unavailable",
            "overloaded",
            "deprecated",
            "404",
            "403",
            "429"
        ).any { it in msgLower }
    }
}
