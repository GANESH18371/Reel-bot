package com.example

import com.example.ai.GEMINI_FALLBACK_MODEL
import com.example.ai.GeminiApiHttpException
import com.example.ai.GeminiModelInfo
import com.example.ai.GeminiModelSelector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException

class GeminiModelSelectorTest {

    @Test
    fun filtersExclusionsAndRanksByVersionStableAndPlainFlashForStoryGeneration() {
        val raw = listOf(
            GeminiModelInfo("models/gemini-2.5-flash-lite", listOf("generateContent")),
            GeminiModelInfo("models/gemini-2.5-flash", listOf("generateContent", "countTokens")),
            GeminiModelInfo("models/gemini-3.8-flash-preview", listOf("generateContent")),
            GeminiModelInfo("models/gemini-3.8-flash", listOf("generateContent")),
            GeminiModelInfo("models/gemini-4-flash", listOf("generateContent")),
            GeminiModelInfo("models/gemini-2.5-flash-image", listOf("generateContent")),
            GeminiModelInfo("models/gemini-2.5-flash-preview-tts", listOf("generateContent")),
            GeminiModelInfo("models/gemini-2.5-flash-live", listOf("generateContent")),
            GeminiModelInfo("models/gemini-2.5-flash-audio", listOf("generateContent")),
            GeminiModelInfo("models/gemini-2.5-flash-embedding", listOf("generateContent")),
            GeminiModelInfo("models/gemini-2.5-flash-vision", listOf("generateContent")),
            GeminiModelInfo("models/gemini-2.5-flash-robotics", listOf("generateContent")),
            GeminiModelInfo("models/gemini-2.0-flash-exp", listOf("generateContent")),
            GeminiModelInfo("models/gemini-4-pro", listOf("generateContent")),
            GeminiModelInfo("models/gemini-5-flash", listOf("embedContent")),
            GeminiModelInfo("models/$GEMINI_FALLBACK_MODEL", listOf("generateContent"))
        )

        val ranked = GeminiModelSelector.buildCandidateList(raw)

        assertEquals(
            listOf(
                "gemini-4-flash",
                "gemini-3.8-flash",
                "gemini-3.8-flash-preview",
                "gemini-2.5-flash",
                "gemini-2.5-flash-lite",
                GEMINI_FALLBACK_MODEL
            ),
            ranked
        )
    }

    @Test
    fun detectionPrioritizesCheapestCandidatesFirstAndCapsAtFour() {
        val raw = listOf(
            GeminiModelInfo("models/gemini-4-flash", listOf("generateContent")),
            GeminiModelInfo("models/gemini-3.8-flash", listOf("generateContent")),
            GeminiModelInfo("models/gemini-2.5-flash", listOf("generateContent")),
            GeminiModelInfo("models/gemini-2.5-flash-lite", listOf("generateContent")),
            GeminiModelInfo("models/gemini-3.5-flash-lite", listOf("generateContent")),
            GeminiModelInfo("models/$GEMINI_FALLBACK_MODEL", listOf("generateContent"))
        )

        val detection = GeminiModelSelector.buildDetectionCandidateList(raw)

        assertEquals(4, detection.size)
        assertEquals(
            listOf(
                GEMINI_FALLBACK_MODEL,
                "gemini-3.5-flash-lite",
                "gemini-2.5-flash-lite",
                "gemini-4-flash"
            ),
            detection
        )
    }

    @Test
    fun emptyOrFailingDiscoveryStillProvidesLatestFallback() {
        val ranked = GeminiModelSelector.buildCandidateList(emptyList())
        assertEquals(listOf(GEMINI_FALLBACK_MODEL), ranked)
    }

    @Test
    fun retriesOnHttp404_403_429_QuotaAndTimeoutWithNoRetryOnSameModel() {
        assertTrue(GeminiModelSelector.shouldMoveToNextCandidate(GeminiApiHttpException(404, "Not found")))
        assertTrue(GeminiModelSelector.shouldMoveToNextCandidate(GeminiApiHttpException(403, "Permission denied")))
        assertTrue(GeminiModelSelector.shouldMoveToNextCandidate(GeminiApiHttpException(429, "Quota exceeded")))
        assertTrue(GeminiModelSelector.shouldMoveToNextCandidate(GeminiApiHttpException(402, "Billing required")))
        assertTrue(GeminiModelSelector.shouldMoveToNextCandidate(SocketTimeoutException("timeout")))
        assertTrue(GeminiModelSelector.isTimeoutError(SocketTimeoutException("Read timed out")))
        assertFalse(GeminiModelSelector.shouldMoveToNextCandidate(GeminiApiHttpException(400, "API key not valid.")))
    }
}
