package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.model.ReelScript
import com.example.model.VoiceSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.sin
import kotlin.random.Random

private const val TAG = "ReelVideoRenderer"

data class SegmentTimelineSlot(
    val segment: VoiceSegment,
    val startMs: Long,
    val endMs: Long,
    val isHook: Boolean
)

class ReelVideoRenderer(
    private val context: Context,
    private val voiceService: VoiceService
) {
    companion object {
        const val WIDTH = 720
        const val HEIGHT = 1280
        const val FPS = 30
        const val MIN_DURATION_MS = 20_000L
        const val HOLD_AFTER_VOICE_MS = 1_500L
    }

    private data class RainDrop(
        val x: Float,
        val y: Float,
        val speed: Float,
        val length: Float,
        val alpha: Int
    )

    suspend fun renderReelMp4(
        script: ReelScript,
        segments: List<VoiceSegment>,
        onProgress: (Float, String) -> Unit
    ): Pair<File, Long> = withContext(Dispatchers.Default) {
        onProgress(0.05f, "Building timeline & mixing Am-F-C-G piano...")

        // 1. Keep each block on screen for its full voice duration + 1.5s hold
        val voiceDurations = segments.map { seg ->
            val file = seg.wavFilePath?.let { File(it) }
            val actualMs = if (file != null && file.exists()) {
                voiceService.getWavDurationMs(file)
            } else {
                seg.durationMs.takeIf { it > 0L } ?: 3200L
            }
            actualMs.coerceAtLeast(2200L)
        }

        val introLeadMs = 500L
        val outroTailMs = 800L
        val baseSlotsTotal = introLeadMs + voiceDurations.sumOf { it + HOLD_AFTER_VOICE_MS } + outroTailMs
        val extraPerBlockMs = if (baseSlotsTotal < MIN_DURATION_MS && segments.isNotEmpty()) {
            (MIN_DURATION_MS - baseSlotsTotal) / segments.size
        } else {
            0L
        }

        val slots = mutableListOf<SegmentTimelineSlot>()
        var cursorMs = introLeadMs
        val voiceTimelineSamples = mutableListOf<Pair<Long, ShortArray>>()

        segments.forEachIndexed { idx, seg ->
            val audioSamples = seg.wavFilePath?.let { path ->
                val f = File(path)
                if (f.exists()) voiceService.readWavSamples44k(f) else ShortArray(0)
            } ?: ShortArray(0)

            val slotLenMs = voiceDurations[idx] + HOLD_AFTER_VOICE_MS + extraPerBlockMs
            val endMs = cursorMs + slotLenMs
            slots.add(
                SegmentTimelineSlot(
                    segment = seg,
                    startMs = cursorMs,
                    endMs = endMs,
                    isHook = idx == 0
                )
            )
            voiceTimelineSamples.add(cursorMs to audioSamples)
            cursorMs = endMs
        }

        val totalDurationMs = (cursorMs + outroTailMs).coerceAtLeast(MIN_DURATION_MS)
        val totalSamples = ((totalDurationMs * ProceduralPianoEngine.SAMPLE_RATE) / 1000L).toInt()
        val voiceFloat = FloatArray(totalSamples)

        for ((startMs, samples) in voiceTimelineSamples) {
            val startSample = ((startMs * ProceduralPianoEngine.SAMPLE_RATE) / 1000L).toInt()
            for (i in samples.indices) {
                val target = startSample + i
                if (target in 0 until totalSamples) {
                    voiceFloat[target] = (voiceFloat[target] + samples[i] / 32768f).coerceIn(-1f, 1f)
                }
            }
        }

        val (mixedPcm, _) = ProceduralPianoEngine.mixVoiceAndAmbientMusic(voiceFloat, totalDurationMs)
        val totalFrames = ((totalDurationMs * FPS) / 1000L).toInt().coerceAtLeast(FPS * 20)
        val eqBarsPerFrame = ProceduralPianoEngine.computeRmsBars(
            FloatArray(mixedPcm.size) { mixedPcm[it] / 32768f },
            totalFrames,
            barCount = 20
        )

        val outDir = File(context.filesDir, "rendered_reels").apply { mkdirs() }
        val tempVideo = File(context.cacheDir, "tmp_vid_${System.currentTimeMillis()}.mp4")
        val tempAudio = File(context.cacheDir, "tmp_aud_${System.currentTimeMillis()}.m4a")
        val finalMp4 = File(outDir, "reelbot_${script.istDate}_${System.currentTimeMillis()}.mp4")

        try {
            onProgress(0.15f, "Rendering 720x1280 30fps H.264 frames...")
            encodeVideoTrack(
                script = script,
                slots = slots,
                totalFrames = totalFrames,
                totalDurationMs = totalDurationMs,
                eqBarsPerFrame = eqBarsPerFrame,
                outputFile = tempVideo,
                onFrameProgress = { frac ->
                    onProgress(0.15f + frac * 0.65f, "Encoding H.264 video (${(frac * 100).toInt()}%)...")
                }
            )

            onProgress(0.83f, "Encoding AAC audio track...")
            encodeAudioTrackAac(mixedPcm, tempAudio)

            onProgress(0.93f, "Muxing H.264 + AAC into MP4...")
            muxVideoAndAudio(tempVideo, tempAudio, finalMp4)

            onProgress(1.0f, "Reel MP4 ready!")
            finalMp4 to totalDurationMs
        } finally {
            tempVideo.delete()
            tempAudio.delete()
        }
    }

    private fun createAvcEncoder(): MediaCodec {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val candidates = list.codecInfos
            .filter { it.isEncoder && it.supportedTypes.any { t -> t.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) } }
            .sortedBy { info ->
                // Prefer Google/C2 software encoder on emulators if hardware encoder has surface/stride quirks
                val name = info.name.lowercase()
                when {
                    name.contains("c2.android.avc") -> 0
                    name.contains("omx.google.h264") -> 1
                    !name.contains("goldfish") -> 2
                    else -> 3
                }
            }

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 2_800_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        for (info in candidates) {
            try {
                val codec = MediaCodec.createByCodecName(info.name)
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                Log.d(TAG, "Configured AVC encoder: ${info.name}")
                return codec
            } catch (e: Exception) {
                Log.w(TAG, "Encoder ${info.name} failed configure: ${e.message}")
            }
        }

        val fallback = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        fallback.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        return fallback
    }

    private fun encodeVideoTrack(
        script: ReelScript,
        slots: List<SegmentTimelineSlot>,
        totalFrames: Int,
        totalDurationMs: Long,
        eqBarsPerFrame: List<FloatArray>,
        outputFile: File,
        onFrameProgress: (Float) -> Unit
    ) {
        val encoder = createAvcEncoder()
        encoder.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false
        var videoSamplesWritten = 0
        val bufferInfo = MediaCodec.BufferInfo()

        val frameBitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(frameBitmap)
        val argbPixels = IntArray(WIDTH * HEIGHT)

        val serifTypeface = runCatching {
            ResourcesCompat.getFont(context, R.font.cormorant_garamond)
        }.getOrNull() ?: Typeface.SERIF

        val sansTypeface = runCatching {
            ResourcesCompat.getFont(context, R.font.plus_jakarta_sans)
        }.getOrNull() ?: Typeface.SANS_SERIF

        val rainDrops = List(60) { idx ->
            val r = Random(idx * 997 + 13)
            RainDrop(
                x = r.nextFloat() * WIDTH,
                y = r.nextFloat() * HEIGHT,
                speed = 11f + r.nextFloat() * 14f,
                length = 22f + r.nextFloat() * 44f,
                alpha = 26 + r.nextInt(55)
            )
        }

        val topColor = (0xFF000000L or (script.mood.topColorHex and 0xFFFFFFL)).toInt()
        val bottomColor = (0xFF000000L or (script.mood.bottomColorHex and 0xFFFFFFL)).toInt()
        val accentColor = (0xFF000000L or (script.mood.accentColorHex and 0xFFFFFFL)).toInt()

        val bgPaint = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, HEIGHT.toFloat(), topColor, bottomColor, Shader.TileMode.CLAMP)
        }
        val glowPaint = Paint().apply {
            shader = RadialGradient(
                WIDTH / 2f, HEIGHT * 0.46f, 440f,
                intArrayOf(
                    Color.argb(46, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                    Color.TRANSPARENT
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        val vignettePaint = Paint().apply {
            shader = RadialGradient(
                WIDTH / 2f, HEIGHT / 2f, HEIGHT * 0.62f,
                intArrayOf(Color.TRANSPARENT, Color.argb(190, 4, 5, 10)),
                floatArrayOf(0.45f, 1.0f),
                Shader.TileMode.CLAMP
            )
        }
        val rainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 1.6f
            strokeCap = Paint.Cap.ROUND
        }
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(110, 18, 20, 32)
        }
        val pillBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = Color.argb(130, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        }
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(sansTypeface, Typeface.BOLD)
            textSize = 23f
            color = Color.argb(230, 237, 239, 247)
            textAlign = Paint.Align.CENTER
        }
        val shayariTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(serifTypeface, Typeface.BOLD)
            textSize = 52f
            setShadowLayer(18f, 0f, 6f, Color.argb(200, 0, 0, 0))
        }
        val watermarkPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(sansTypeface, Typeface.NORMAL)
            textSize = 20f
            color = Color.argb(125, 200, 205, 224)
            textAlign = Paint.Align.CENTER
        }
        val eqPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        fun drainOutput(waitForEos: Boolean) {
            var eosRetries = 0
            while (true) {
                val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!waitForEos) break
                        eosRetries++
                        if (eosRetries > 150) break
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            trackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    outIdx >= 0 -> {
                        eosRetries = 0
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            bufferInfo.size = 0
                        }
                        if (outBuf != null && bufferInfo.size > 0 && muxerStarted) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                            videoSamplesWritten++
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }
        }

        try {
            var frameIdx = 0
            var eosSent = false
            while (!eosSent) {
                val inIdx = encoder.dequeueInputBuffer(10_000)
                if (inIdx >= 0) {
                    if (frameIdx >= totalFrames) {
                        val eosPts = (frameIdx.toLong() * 1_000_000L) / FPS
                        encoder.queueInputBuffer(inIdx, 0, 0, eosPts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        eosSent = true
                    } else {
                        val tMs = (frameIdx * 1000L) / FPS
                        drawFrameToCanvas(
                            canvas = canvas,
                            frameIdx = frameIdx,
                            tMs = tMs,
                            totalDurationMs = totalDurationMs,
                            script = script,
                            slots = slots,
                            rainDrops = rainDrops,
                            eqBarsPerFrame = eqBarsPerFrame,
                            bgPaint = bgPaint,
                            glowPaint = glowPaint,
                            vignettePaint = vignettePaint,
                            rainPaint = rainPaint,
                            pillPaint = pillPaint,
                            pillBorderPaint = pillBorderPaint,
                            labelPaint = labelPaint,
                            shayariTextPaint = shayariTextPaint,
                            watermarkPaint = watermarkPaint,
                            eqPaint = eqPaint,
                            dotPaint = dotPaint,
                            accentColor = accentColor
                        )
                        frameBitmap.getPixels(argbPixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT)

                        val inputImage = encoder.getInputImage(inIdx)
                        val bytesWritten = if (inputImage != null) {
                            fillYuv420Image(argbPixels, inputImage)
                            // Approximate byte count for YUV420 (width * height * 3 / 2)
                            WIDTH * HEIGHT * 3 / 2
                        } else {
                            val inBuf = encoder.getInputBuffer(inIdx)!!
                            fillYuv420Buffer(argbPixels, inBuf)
                        }

                        val ptsUs = (frameIdx.toLong() * 1_000_000L) / FPS
                        encoder.queueInputBuffer(inIdx, 0, bytesWritten, ptsUs, 0)

                        if (frameIdx % 15 == 0) {
                            onFrameProgress(frameIdx.toFloat() / totalFrames.toFloat())
                        }
                        frameIdx++
                    }
                }
                drainOutput(waitForEos = false)
            }
            drainOutput(waitForEos = true)

            if (videoSamplesWritten == 0) {
                throw IllegalStateException("Video encoder produced zero frames.")
            }
        } finally {
            frameBitmap.recycle()
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted && videoSamplesWritten > 0) {
                runCatching { muxer.stop() }.onFailure { Log.w(TAG, "Video muxer stop failed", it) }
            }
            runCatching { muxer.release() }
        }
    }

    private fun drawFrameToCanvas(
        canvas: Canvas,
        frameIdx: Int,
        tMs: Long,
        totalDurationMs: Long,
        script: ReelScript,
        slots: List<SegmentTimelineSlot>,
        rainDrops: List<RainDrop>,
        eqBarsPerFrame: List<FloatArray>,
        bgPaint: Paint,
        glowPaint: Paint,
        vignettePaint: Paint,
        rainPaint: Paint,
        pillPaint: Paint,
        pillBorderPaint: Paint,
        labelPaint: TextPaint,
        shayariTextPaint: TextPaint,
        watermarkPaint: TextPaint,
        eqPaint: Paint,
        dotPaint: Paint,
        accentColor: Int
    ) {
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bgPaint)
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), glowPaint)

        for (drop in rainDrops) {
            val yPos = (drop.y + frameIdx * drop.speed) % (HEIGHT + 80f) - 40f
            val xPos = (drop.x + frameIdx * 1.4f) % WIDTH
            rainPaint.color = Color.argb(drop.alpha, 210, 222, 255)
            canvas.drawLine(xPos, yPos, xPos - 4f, yPos + drop.length, rainPaint)
        }

        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), vignettePaint)

        val pillLeft = WIDTH / 2f - 175f
        val pillTop = 128f
        val pillRight = WIDTH / 2f + 175f
        val pillBottom = 180f
        canvas.drawRoundRect(pillLeft, pillTop, pillRight, pillBottom, 26f, 26f, pillPaint)
        canvas.drawRoundRect(pillLeft, pillTop, pillRight, pillBottom, 26f, 26f, pillBorderPaint)
        canvas.drawText(script.mood.subtitle.uppercase(), WIDTH / 2f, 162f, labelPaint)

        val activeIdx = slots.indexOfFirst { tMs in it.startMs..it.endMs }
        if (activeIdx >= 0) {
            val slot = slots[activeIdx]
            val elapsed = (tMs - slot.startMs).toFloat()
            val remaining = (slot.endMs - tMs).toFloat()
            val fadeIn = (elapsed / 480f).coerceIn(0f, 1f)
            val fadeOut = (remaining / 450f).coerceIn(0f, 1f)
            val alpha = (minOf(fadeIn, fadeOut) * 255).toInt().coerceIn(0, 255)

            shayariTextPaint.color = if (slot.isHook) {
                Color.argb(alpha, 245, 176, 65)
            } else {
                Color.argb(alpha, 242, 244, 252)
            }
            shayariTextPaint.textSize = if (slot.isHook) 56f else 54f

            val displayCouplet = slot.segment.text
                .replace(Regex("\\[[^\\]]*]\\s*"), "")
                .trim()
            val textWidth = WIDTH - 104
            val staticLayout = StaticLayout.Builder
                .obtain(displayCouplet, 0, displayCouplet.length, shayariTextPaint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(20f, 1.05f)
                .build()

            val yOffset = HEIGHT * 0.44f - staticLayout.height / 2f + (1f - fadeIn) * 14f
            canvas.save()
            canvas.translate(52f, yOffset)
            staticLayout.draw(canvas)
            canvas.restore()

            val dotY = HEIGHT * 0.72f
            val spacing = 26f
            val startX = WIDTH / 2f - ((slots.size - 1) * spacing) / 2f
            for (d in slots.indices) {
                dotPaint.color = if (d == activeIdx) {
                    accentColor
                } else if (d < activeIdx) {
                    Color.argb(140, 237, 239, 247)
                } else {
                    Color.argb(55, 237, 239, 247)
                }
                val radius = if (d == activeIdx) 6f else 3.8f
                canvas.drawCircle(startX + d * spacing, dotY, radius, dotPaint)
            }
        }

        val bars = eqBarsPerFrame.getOrNull(frameIdx)
        if (bars != null) {
            val barW = 7f
            val gap = 7f
            val totalW = bars.size * (barW + gap) - gap
            val baseX = (WIDTH - totalW) / 2f
            val baseY = HEIGHT - 205f
            for (b in bars.indices) {
                val h = 10f + bars[b] * 58f
                val wavePulse = 0.85f + 0.15f * sin(frameIdx * 0.14 + b * 0.4).toFloat()
                val finalH = h * wavePulse
                eqPaint.color = Color.argb(
                    175,
                    Color.red(accentColor),
                    Color.green(accentColor),
                    Color.blue(accentColor)
                )
                val x = baseX + b * (barW + gap)
                canvas.drawRoundRect(x, baseY - finalH, x + barW, baseY, 4f, 4f, eqPaint)
            }
        }

        canvas.drawText("@reelbot.shayari  •  ${script.istDate}", WIDTH / 2f, HEIGHT - 125f, watermarkPaint)

        if (totalDurationMs - tMs < 800L) {
            val darkAlpha = ((1f - (totalDurationMs - tMs) / 800f) * 230).toInt().coerceIn(0, 230)
            canvas.drawColor(Color.argb(darkAlpha, 6, 7, 12))
        }
    }

    private fun fillYuv420Image(argb: IntArray, image: Image) {
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        for (j in 0 until HEIGHT) {
            val rowOffset = j * WIDTH
            val yRowBase = j * yRowStride
            val uvRow = j shr 1
            val uRowBase = uvRow * uRowStride
            val vRowBase = uvRow * vRowStride

            for (i in 0 until WIDTH) {
                val c = argb[rowOffset + i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF

                val yVal = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
                yBuf.put(yRowBase + i * yPixelStride, yVal.toByte())

                if ((j and 1) == 0 && (i and 1) == 0) {
                    val uvCol = i shr 1
                    val uVal = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val vVal = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    uBuf.put(uRowBase + uvCol * uPixelStride, uVal.toByte())
                    vBuf.put(vRowBase + uvCol * vPixelStride, vVal.toByte())
                }
            }
        }
    }

    private fun fillYuv420Buffer(argb: IntArray, buffer: ByteBuffer): Int {
        buffer.clear()
        val frameSize = WIDTH * HEIGHT
        val ySize = frameSize
        val uvSize = frameSize / 4
        val yBytes = ByteArray(ySize)
        val uBytes = ByteArray(uvSize)
        val vBytes = ByteArray(uvSize)

        var uvIdx = 0
        for (j in 0 until HEIGHT) {
            val rowOffset = j * WIDTH
            for (i in 0 until WIDTH) {
                val c = argb[rowOffset + i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                yBytes[rowOffset + i] = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255).toByte()
                if ((j and 1) == 0 && (i and 1) == 0) {
                    uBytes[uvIdx] = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte()
                    vBytes[uvIdx] = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte()
                    uvIdx++
                }
            }
        }
        buffer.put(yBytes)
        buffer.put(uBytes)
        buffer.put(vBytes)
        return ySize + uvSize * 2
    }

    private fun encodeAudioTrackAac(pcmSamples: ShortArray, outputFile: File) {
        val sampleRate = ProceduralPianoEngine.SAMPLE_RATE
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoder.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false
        var audioSamplesWritten = 0
        val bufferInfo = MediaCodec.BufferInfo()

        var sampleCursor = 0
        var inputDone = false
        var outputDone = false

        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = encoder.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        if (sampleCursor >= pcmSamples.size) {
                            val pts = (sampleCursor.toLong() * 1_000_000L) / sampleRate
                            encoder.queueInputBuffer(inIdx, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val maxSamples = inBuf.remaining() / 2
                            val count = minOf(maxSamples, pcmSamples.size - sampleCursor)
                            val pts = (sampleCursor.toLong() * 1_000_000L) / sampleRate
                            for (i in 0 until count) {
                                val s = pcmSamples[sampleCursor + i]
                                inBuf.put((s.toInt() and 0xFF).toByte())
                                inBuf.put(((s.toInt() shr 8) and 0xFF).toByte())
                            }
                            sampleCursor += count
                            encoder.queueInputBuffer(inIdx, 0, count * 2, pts, 0)
                        }
                    }
                }

                val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            trackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            bufferInfo.size = 0
                        }
                        if (outBuf != null && bufferInfo.size > 0 && muxerStarted) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                            audioSamplesWritten++
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
            if (audioSamplesWritten == 0) {
                throw IllegalStateException("Audio AAC encoder produced zero frames.")
            }
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted && audioSamplesWritten > 0) {
                runCatching { muxer.stop() }.onFailure { Log.w(TAG, "Audio muxer stop failed", it) }
            }
            runCatching { muxer.release() }
        }
    }

    private fun muxVideoAndAudio(videoFile: File, audioFile: File, outputFile: File) {
        val videoExtractor = MediaExtractor().apply { setDataSource(videoFile.absolutePath) }
        val audioExtractor = MediaExtractor().apply { setDataSource(audioFile.absolutePath) }
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false
        var videoWritten = 0
        var audioWritten = 0

        try {
            videoExtractor.selectTrack(0)
            audioExtractor.selectTrack(0)
            val videoTrack = muxer.addTrack(videoExtractor.getTrackFormat(0))
            val audioTrack = muxer.addTrack(audioExtractor.getTrackFormat(0))
            muxer.start()
            muxerStarted = true

            val buf = ByteBuffer.allocate(512 * 1024)
            val info = MediaCodec.BufferInfo()

            while (true) {
                val size = videoExtractor.readSampleData(buf, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = videoExtractor.sampleTime
                info.flags = if ((videoExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else 0
                muxer.writeSampleData(videoTrack, buf, info)
                videoWritten++
                videoExtractor.advance()
            }

            while (true) {
                val size = audioExtractor.readSampleData(buf, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = audioExtractor.sampleTime
                info.flags = if ((audioExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else 0
                muxer.writeSampleData(audioTrack, buf, info)
                audioWritten++
                audioExtractor.advance()
            }
        } finally {
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
            if (muxerStarted && videoWritten > 0 && audioWritten > 0) {
                runCatching { muxer.stop() }.onFailure { Log.w(TAG, "Final muxer stop failed", it) }
            }
            runCatching { muxer.release() }
        }
    }
}
