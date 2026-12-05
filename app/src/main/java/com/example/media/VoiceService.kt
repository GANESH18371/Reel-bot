package com.example.media

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import android.util.Log
import com.example.ai.GEMINI_FALLBACK_MODEL
import com.example.ai.GeminiModelSelector
import com.example.model.ReelScript
import com.example.model.UserSettings
import com.example.model.VoiceMode
import com.example.model.VoiceSegment
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.abs

private const val TAG = "VoiceService"

class VoiceService(
    private val context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
) {
    private val voiceDir: File by lazy {
        File(context.filesDir, "voice_segments").apply { mkdirs() }
    }

    private var activeRecorder: AudioRecord? = null
    @Volatile
    private var isRecordingFlag = false

    private val _micAmplitude = MutableStateFlow(0f)
    val micAmplitude: StateFlow<Float> = _micAmplitude.asStateFlow()

    private val elevenV3SupportCache = mutableMapOf<String, Boolean>()

    fun buildInitialSegments(script: ReelScript): List<VoiceSegment> {
        val arcLabels = listOf(
            "Block 1 • Hook",
            "Block 2 • Memory",
            "Block 3 • Memory",
            "Block 4 • Helplessness",
            "Block 5 • Acceptance",
            "Block 6 • Final Hit"
        )
        return script.lines.mapIndexed { idx, couplet ->
            VoiceSegment(
                index = idx,
                label = arcLabels.getOrElse(idx) { "Block ${idx + 1}" },
                text = couplet
            )
        }
    }

    suspend fun generateAllVoiceSegments(
        segments: List<VoiceSegment>,
        settings: UserSettings,
        onSegmentProgress: (Int, Int) -> Unit
    ): List<VoiceSegment> {
        return when (settings.voiceMode) {
            VoiceMode.ELEVEN_LABS -> {
                if (settings.elevenLabsApiKey.isBlank() || settings.elevenLabsVoiceId.isBlank()) {
                    throw IllegalStateException("ElevenLabs API Key & Voice ID are required in Settings.")
                }
                val supportsV3 = checkElevenLabsV3Support(settings.elevenLabsApiKey)
                segments.mapIndexed { idx, seg ->
                    onSegmentProgress(idx + 1, segments.size)
                    val outWav = File(voiceDir, "seg_${seg.index}_${System.currentTimeMillis()}.wav")
                    val durationMs = synthesizeElevenLabsBlock(
                        displayBlock = seg.text,
                        blockIndex = idx,
                        totalBlocks = segments.size,
                        apiKey = settings.elevenLabsApiKey,
                        voiceId = settings.elevenLabsVoiceId,
                        useV3 = supportsV3,
                        outWav = outWav
                    )
                    seg.copy(wavFilePath = outWav.absolutePath, durationMs = durationMs)
                }
            }
            VoiceMode.GEMINI_TTS -> {
                segments.mapIndexed { idx, seg ->
                    onSegmentProgress(idx + 1, segments.size)
                    val outWav = File(voiceDir, "seg_${seg.index}_${System.currentTimeMillis()}.wav")
                    val spoken = formatBreathingPauses(seg.text)
                    val durationMs = if (settings.geminiApiKey.isNotBlank()) {
                        try {
                            synthesizeGeminiRestTts(
                                text = spoken,
                                apiKey = settings.geminiApiKey,
                                outWav = outWav
                            )
                        } catch (e: Exception) {
                            Log.w(TAG, "Gemini REST TTS failed for block ${seg.index}, falling back to on-device TTS", e)
                            synthesizeAndroidTts(spoken, outWav)
                        }
                    } else {
                        synthesizeAndroidTts(spoken, outWav)
                    }
                    seg.copy(wavFilePath = outWav.absolutePath, durationMs = durationMs)
                }
            }
            VoiceMode.MIC_RECORD -> {
                val missing = segments.filter { it.wavFilePath.isNullOrBlank() || !File(it.wavFilePath).exists() }
                if (missing.isNotEmpty()) {
                    throw IllegalStateException("Record all ${segments.size} blocks with the microphone first (${missing.size} remaining).")
                }
                segments
            }
        }
    }

    private suspend fun checkElevenLabsV3Support(apiKey: String): Boolean = withContext(Dispatchers.IO) {
        elevenV3SupportCache[apiKey]?.let { return@withContext it }
        val supported = runCatching {
            val req = Request.Builder()
                .url("https://api.elevenlabs.io/v1/models")
                .addHeader("xi-api-key", apiKey)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val raw = resp.body?.string().orEmpty()
                val arr = JSONArray(raw)
                (0 until arr.length()).any { i ->
                    val modelId = arr.optJSONObject(i)?.optString("model_id").orEmpty()
                    modelId.contains("eleven_v3", ignoreCase = true)
                }
            }
        }.getOrDefault(false)
        elevenV3SupportCache[apiKey] = supported
        Log.d(TAG, "ElevenLabs eleven_v3 supported=$supported")
        supported
    }

    private fun formatBreathingPauses(couplet: String): String {
        return couplet.trim()
            .replace("\n", "... ")
            .replace(Regex("\\s+"), " ")
    }

    private fun buildV3TaggedText(couplet: String, blockIndex: Int, totalBlocks: Int): String {
        val base = formatBreathingPauses(couplet)
        return when {
            blockIndex == 0 -> "[softly] $base"
            blockIndex == totalBlocks - 1 -> "[softly] $base"
            blockIndex == totalBlocks - 2 -> "[voice breaking] $base"
            blockIndex == 2 || blockIndex == 3 -> "[sighs] $base"
            else -> base
        }
    }

    private suspend fun synthesizeElevenLabsBlock(
        displayBlock: String,
        blockIndex: Int,
        totalBlocks: Int,
        apiKey: String,
        voiceId: String,
        useV3: Boolean,
        outWav: File
    ): Long = withContext(Dispatchers.IO) {
        val modelOrder = if (useV3) listOf("eleven_v3", "eleven_multilingual_v2") else listOf("eleven_multilingual_v2")
        var lastError: Exception? = null

        for (modelId in modelOrder) {
            val textToSpeak = if (modelId == "eleven_v3") {
                buildV3TaggedText(displayBlock, blockIndex, totalBlocks)
            } else {
                formatBreathingPauses(displayBlock)
            }

            // Try with speed=0.9 first; if account/model rejects speed param, retry without speed
            for (includeSpeed in listOf(true, false)) {
                try {
                    return@withContext callElevenLabsTts(
                        text = textToSpeak,
                        modelId = modelId,
                        includeSpeed = includeSpeed,
                        apiKey = apiKey,
                        voiceId = voiceId,
                        outWav = outWav
                    )
                } catch (e: Exception) {
                    lastError = e
                    Log.w(TAG, "ElevenLabs attempt failed (model=$modelId, speed=$includeSpeed): ${e.message}")
                    if (!includeSpeed) break // move to fallback model
                }
            }
        }
        throw lastError ?: IllegalStateException("ElevenLabs synthesis failed.")
    }

    private fun callElevenLabsTts(
        text: String,
        modelId: String,
        includeSpeed: Boolean,
        apiKey: String,
        voiceId: String,
        outWav: File
    ): Long {
        val voiceSettings = JSONObject().apply {
            put("stability", 0.35)
            put("similarity_boost", 0.85)
            put("style", 0.5)
            if (includeSpeed) put("speed", 0.9)
            put("use_speaker_boost", true)
        }
        val bodyJson = JSONObject().apply {
            put("text", text)
            put("model_id", modelId)
            put("voice_settings", voiceSettings)
        }
        val req = Request.Builder()
            .url("https://api.elevenlabs.io/v1/text-to-speech/$voiceId")
            .addHeader("xi-api-key", apiKey)
            .addHeader("Accept", "audio/mpeg")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val tempMp3 = File(voiceDir, "el_tmp_${UUID.randomUUID()}.mp3")
        try {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    throw IllegalStateException("ElevenLabs HTTP ${resp.code}: ${err.take(180)}")
                }
                val bytes = resp.body?.bytes() ?: throw IllegalStateException("Empty ElevenLabs audio")
                tempMp3.writeBytes(bytes)
            }
            val pcm44k = decodeAudioFileTo44kMono(tempMp3)
            ProceduralPianoEngine.writeWavFile(pcm44k, outWav)
            return (pcm44k.size * 1000L) / ProceduralPianoEngine.SAMPLE_RATE
        } finally {
            tempMp3.delete()
        }
    }

    private var cachedTtsCandidates: List<String> = emptyList()
    private var cachedTtsKeyFingerprint: String = ""

    private suspend fun synthesizeGeminiRestTts(
        text: String,
        apiKey: String,
        outWav: File
    ): Long = withContext(Dispatchers.IO) {
        val fp = GeminiModelSelector.fingerprintKey(apiKey)
        val candidates = if (cachedTtsCandidates.isNotEmpty() && cachedTtsKeyFingerprint == fp) {
            cachedTtsCandidates
        } else {
            val discovered = runCatching {
                GeminiModelSelector.buildTtsCandidateList(GeminiModelSelector.fetchModels(httpClient, apiKey))
            }.getOrElse { listOf(GEMINI_FALLBACK_MODEL) }
            cachedTtsCandidates = discovered
            cachedTtsKeyFingerprint = fp
            discovered
        }

        val payload = JSONObject().apply {
            put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(
                    JSONObject().put("text", "Speak slowly at 0.9x pace, softly with heartbreak and breathing pauses in natural Indian Hinglish: $text")
                ))
            ))
            put("generationConfig", JSONObject().apply {
                put("responseModalities", JSONArray().put("AUDIO"))
                put("speechConfig", JSONObject().apply {
                    put("voiceConfig", JSONObject().apply {
                        put("prebuiltVoiceConfig", JSONObject().apply {
                            put("voiceName", "Charon")
                        })
                    })
                })
            })
        }

        var lastError: Exception? = null
        for (modelId in candidates) {
            try {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent"
                val req = Request.Builder()
                    .url(url)
                    .addHeader("x-goog-api-key", apiKey.trim())
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                return@withContext httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Gemini TTS HTTP ${resp.code}: ${GeminiModelSelector.extractErrorMessage(raw)}")
                    }
                    val root = JSONObject(raw)
                    val part = root.getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                        .getJSONObject(0)
                    val inlineData = part.getJSONObject("inlineData")
                    val b64 = inlineData.getString("data")
                    val pcmBytes = Base64.decode(b64, Base64.DEFAULT)
                    val srcSamples = ShortArray(pcmBytes.size / 2)
                    ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(srcSamples)
                    val resampled = resampleMono(srcSamples, 24000, ProceduralPianoEngine.SAMPLE_RATE)
                    ProceduralPianoEngine.writeWavFile(resampled, outWav)
                    (resampled.size * 1000L) / ProceduralPianoEngine.SAMPLE_RATE
                }
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "Gemini TTS candidate $modelId failed: ${e.message}")
            }
        }
        throw lastError ?: IllegalStateException("Gemini TTS failed across all candidate models.")
    }

    private suspend fun synthesizeAndroidTts(text: String, outWav: File): Long {
        val rawFile = File(voiceDir, "tts_raw_${UUID.randomUUID()}.wav")
        val initDeferred = CompletableDeferred<Boolean>()
        var ttsRef: TextToSpeech? = null
        val tts = TextToSpeech(context.applicationContext) { status ->
            initDeferred.complete(status == TextToSpeech.SUCCESS)
        }
        ttsRef = tts
        return try {
            val ok = withTimeout(10_000L) { initDeferred.await() }
            if (!ok) {
                val fallbackMs = (text.split(Regex("\\s+")).size * 380L).coerceIn(3200L, 6200L)
                val silence = ShortArray(((fallbackMs * ProceduralPianoEngine.SAMPLE_RATE) / 1000L).toInt())
                ProceduralPianoEngine.writeWavFile(silence, outWav)
                return fallbackMs
            }
            val hiResult = tts.setLanguage(Locale("hi", "IN"))
            if (hiResult == TextToSpeech.LANG_MISSING_DATA || hiResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale("en", "IN"))
            }
            tts.setSpeechRate(0.84f)
            tts.setPitch(0.90f)

            val doneDeferred = CompletableDeferred<Unit>()
            val uttId = UUID.randomUUID().toString()
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    if (utteranceId == uttId) doneDeferred.complete(Unit)
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (utteranceId == uttId) doneDeferred.completeExceptionally(IllegalStateException("TTS synthesis failed"))
                }
                override fun onError(utteranceId: String?, errorCode: Int) {
                    if (utteranceId == uttId) doneDeferred.completeExceptionally(IllegalStateException("TTS error $errorCode"))
                }
            })
            val params = Bundle()
            tts.synthesizeToFile(text, params, rawFile, uttId)
            withTimeout(15_000L) { doneDeferred.await() }

            val pcm44k = decodeAudioFileTo44kMono(rawFile)
            ProceduralPianoEngine.writeWavFile(pcm44k, outWav)
            (pcm44k.size * 1000L) / ProceduralPianoEngine.SAMPLE_RATE
        } catch (e: Exception) {
            Log.w(TAG, "Android TTS fallback error: ${e.message}")
            val fallbackMs = (text.split(Regex("\\s+")).size * 380L).coerceIn(3200L, 6200L)
            val silence = ShortArray(((fallbackMs * ProceduralPianoEngine.SAMPLE_RATE) / 1000L).toInt())
            ProceduralPianoEngine.writeWavFile(silence, outWav)
            fallbackMs
        } finally {
            rawFile.delete()
            ttsRef.stop()
            ttsRef.shutdown()
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun startMicRecording(segmentIndex: Int): File = withContext(Dispatchers.IO) {
        stopMicRecordingInternal()
        val sampleRate = ProceduralPianoEngine.SAMPLE_RATE
        val bufSize = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufSize
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            throw IllegalStateException("Microphone failed to initialize.")
        }

        val outFile = File(voiceDir, "mic_seg_${segmentIndex}_${System.currentTimeMillis()}.wav")
        activeRecorder = recorder
        isRecordingFlag = true
        recorder.startRecording()

        val pcmStream = ByteArrayOutputStream()
        val shortBuf = ShortArray(bufSize / 2)
        while (isRecordingFlag) {
            val read = recorder.read(shortBuf, 0, shortBuf.size)
            if (read > 0) {
                var peak = 0
                val byteBuf = ByteBuffer.allocate(read * 2).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until read) {
                    val s = shortBuf[i]
                    byteBuf.putShort(s)
                    val a = abs(s.toInt())
                    if (a > peak) peak = a
                }
                pcmStream.write(byteBuf.array())
                _micAmplitude.value = (peak / 32767f).coerceIn(0f, 1f)
            }
        }

        try {
            recorder.stop()
        } catch (_: Exception) { }
        recorder.release()
        activeRecorder = null
        _micAmplitude.value = 0f

        val rawBytes = pcmStream.toByteArray()
        val samples = ShortArray(rawBytes.size / 2)
        ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
        ProceduralPianoEngine.writeWavFile(samples, outFile)
        outFile
    }

    fun stopMicRecording() {
        isRecordingFlag = false
    }

    private fun stopMicRecordingInternal() {
        isRecordingFlag = false
        try {
            activeRecorder?.stop()
        } catch (_: Exception) { }
        try {
            activeRecorder?.release()
        } catch (_: Exception) { }
        activeRecorder = null
        _micAmplitude.value = 0f
    }

    suspend fun testElevenLabsConnection(apiKey: String, voiceId: String): String = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || voiceId.isBlank()) {
            throw IllegalArgumentException("Enter both ElevenLabs API Key and Voice ID.")
        }
        val req = Request.Builder()
            .url("https://api.elevenlabs.io/v1/voices/$voiceId")
            .addHeader("xi-api-key", apiKey)
            .get()
            .build()
        val voiceName = httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("ElevenLabs HTTP ${resp.code}: ${raw.take(150)}")
            }
            runCatching { JSONObject(raw).getString("name") }.getOrDefault(voiceId)
        }
        val hasV3 = checkElevenLabsV3Support(apiKey)
        val modelLabel = if (hasV3) "eleven_v3 + audio tags" else "eleven_multilingual_v2"
        "Connected to \"$voiceName\" ($modelLabel • 0.9x speed)"
    }

    fun readWavSamples44k(file: File): ShortArray {
        val bytes = file.readBytes()
        if (bytes.size <= 44) return ShortArray(0)
        var offset = 12
        while (offset + 8 < bytes.size) {
            val id = String(bytes, offset, 4)
            val size = ByteBuffer.wrap(bytes, offset + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (id == "data") {
                val dataStart = offset + 8
                val avail = (bytes.size - dataStart).coerceAtMost(size).coerceAtLeast(0)
                val out = ShortArray(avail / 2)
                ByteBuffer.wrap(bytes, dataStart, avail).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out)
                return out
            }
            offset += 8 + size.coerceAtLeast(0)
        }
        val out = ShortArray((bytes.size - 44) / 2)
        ByteBuffer.wrap(bytes, 44, bytes.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out)
        return out
    }

    fun getWavDurationMs(file: File): Long {
        val samples = readWavSamples44k(file)
        return (samples.size * 1000L) / ProceduralPianoEngine.SAMPLE_RATE
    }

    private fun decodeAudioFileTo44kMono(file: File): ShortArray {
        val extractor = MediaExtractor()
        extractor.setDataSource(file.absolutePath)
        var audioTrackIdx = -1
        var trackFormat: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                audioTrackIdx = i
                trackFormat = fmt
                break
            }
        }
        if (audioTrackIdx < 0 || trackFormat == null) {
            extractor.release()
            return ShortArray(ProceduralPianoEngine.SAMPLE_RATE * 2)
        }

        extractor.selectTrack(audioTrackIdx)
        val mime = trackFormat.getString(MediaFormat.KEY_MIME)!!
        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(trackFormat, null, null, 0)
        codec.start()

        val pcmOut = ByteArrayOutputStream()
        val bufferInfo = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        var srcSampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var srcChannels = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(buf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            srcSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            srcChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val chunk = ByteArray(bufferInfo.size)
                            outBuf.get(chunk)
                            pcmOut.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { extractor.release() }
        }

        val rawBytes = pcmOut.toByteArray()
        val interleaved = ShortArray(rawBytes.size / 2)
        ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(interleaved)

        val mono = if (srcChannels > 1) {
            ShortArray(interleaved.size / srcChannels) { i ->
                var acc = 0
                for (c in 0 until srcChannels) acc += interleaved[i * srcChannels + c]
                (acc / srcChannels).toShort()
            }
        } else {
            interleaved
        }
        return resampleMono(mono, srcSampleRate, ProceduralPianoEngine.SAMPLE_RATE)
    }

    private fun resampleMono(src: ShortArray, srcRate: Int, dstRate: Int): ShortArray {
        if (src.isEmpty() || srcRate == dstRate) return src
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val dstLen = (src.size / ratio).toInt().coerceAtLeast(1)
        return ShortArray(dstLen) { i ->
            val pos = i * ratio
            val idx0 = pos.toInt().coerceIn(0, src.lastIndex)
            val idx1 = (idx0 + 1).coerceIn(0, src.lastIndex)
            val frac = pos - idx0
            val v = src[idx0] * (1.0 - frac) + src[idx1] * frac
            v.toInt().coerceIn(-32768, 32767).toShort()
        }
    }
}
