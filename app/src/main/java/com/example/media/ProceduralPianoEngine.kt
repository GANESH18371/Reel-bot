package com.example.media

import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Procedural soft felt-piano + warm pad synthesizer in Am - F - C - G.
 * Completely original, royalty-free Web-Audio-style DSP written in Kotlin.
 */
object ProceduralPianoEngine {
    const val SAMPLE_RATE = 44100

    private data class ChordSpec(
        val bassHz: Double,
        val padHz: List<Double>,
        val arpHz: List<Double>
    )

    // Am -> F -> C -> G (4 seconds per chord = 16s harmonic cycle)
    private val progression = listOf(
        ChordSpec(
            bassHz = 110.00, // A2
            padHz = listOf(220.00, 261.63, 329.63), // A3, C4, E4
            arpHz = listOf(329.63, 440.00, 523.25, 493.88) // E4, A4, C5, B4
        ),
        ChordSpec(
            bassHz = 87.31, // F2
            padHz = listOf(174.61, 220.00, 261.63), // F3, A3, C4
            arpHz = listOf(349.23, 440.00, 523.25, 440.00) // F4, A4, C5, A4
        ),
        ChordSpec(
            bassHz = 130.81, // C3
            padHz = listOf(261.63, 329.63, 392.00), // C4, E4, G4
            arpHz = listOf(329.63, 392.00, 523.25, 392.00) // E4, G4, C5, G4
        ),
        ChordSpec(
            bassHz = 98.00, // G2
            padHz = listOf(196.00, 246.94, 293.66), // G3, B3, D4
            arpHz = listOf(293.66, 392.00, 493.88, 392.00) // D4, G4, B4, G4
        )
    )

    /**
     * Generates a soft Am-F-C-G ambient piano track of [durationMs] and mixes it with
     * [voiceSamples] while ducking the piano/pad whenever voice energy is present.
     */
    fun mixVoiceAndAmbientMusic(
        voiceSamples: FloatArray,
        durationMs: Long
    ): Pair<ShortArray, FloatArray> {
        val totalSamples = ((durationMs * SAMPLE_RATE) / 1000L).toInt().coerceAtLeast(SAMPLE_RATE)
        val music = generatePianoPadSamples(totalSamples)

        // Compute smooth voice envelope for music ducking
        var envelope = 0f
        val attackCoeff = 0.0045f   // fast duck down (~15ms)
        val releaseCoeff = 0.00018f // smooth gentle swell back up (~250ms)

        val mixed = ShortArray(totalSamples)
        val frameEnergyBuckets = 60 // summary RMS per frame slice isn't needed here; return envelope for visuals
        val envTrack = FloatArray(totalSamples)

        val fadeInSamples = (SAMPLE_RATE * 0.9f).toInt()
        val fadeOutSamples = (SAMPLE_RATE * 1.8f).toInt()

        for (i in 0 until totalSamples) {
            val v = if (i < voiceSamples.size) voiceSamples[i] else 0f
            val level = abs(v)
            envelope = if (level > envelope) {
                envelope + attackCoeff * (level - envelope)
            } else {
                envelope + releaseCoeff * (level - envelope)
            }
            envTrack[i] = envelope

            // Voice ducks music from 0.44 down to 0.11
            val voicePresence = (envelope * 7.5f).coerceIn(0f, 1f)
            var musicGain = 0.44f - (0.33f * voicePresence)

            // Smooth start & end fades
            if (i < fadeInSamples) {
                musicGain *= (i.toFloat() / fadeInSamples)
            } else if (i > totalSamples - fadeOutSamples) {
                val rem = (totalSamples - i).coerceAtLeast(0)
                musicGain *= (rem.toFloat() / fadeOutSamples)
            }

            val sum = v * 0.92f + music[i] * musicGain
            // Soft tanh limiter prevents any digital clipping
            val limited = tanh(sum.toDouble()).toFloat()
            mixed[i] = (limited * 32767f).toInt().coerceIn(-32768, 32767).toShort()
        }
        return mixed to envTrack
    }

    fun generatePianoPadSamples(totalSamples: Int): FloatArray {
        val out = FloatArray(totalSamples)
        val chordSamples = SAMPLE_RATE * 4 // 4 seconds per chord
        val arpStepSamples = SAMPLE_RATE     // 1 gentle piano note every second
        val rng = Random(42)
        var rainLp = 0.0

        for (i in 0 until totalSamples) {
            val tSec = i.toDouble() / SAMPLE_RATE
            val chordIdx = (i / chordSamples) % progression.size
            val inChordSample = i % chordSamples
            val inChordSec = inChordSample.toDouble() / SAMPLE_RATE
            val chord = progression[chordIdx]

            // 1. Warm felt bass note (sustained over 4s)
            val bassEnv = (1.0 - exp(-inChordSec / 0.035)) * exp(-inChordSec * 0.55)
            val bassWave = sin(2.0 * PI * chord.bassHz * tSec) * 0.42 +
                sin(2.0 * PI * chord.bassHz * 2.0 * tSec) * 0.14

            // 2. Soft ambient string/pad bed
            val padCrossfade = sin(PI * (inChordSec / 4.0)).coerceAtLeast(0.15)
            var padSum = 0.0
            for (freq in chord.padHz) {
                padSum += sin(2.0 * PI * freq * tSec) * 0.18
                padSum += sin(2.0 * PI * (freq * 1.002) * tSec) * 0.07 // subtle chorus warmth
            }

            // 3. Delicate felt-piano arpeggio plucks every 1.0s
            val arpIdx = (inChordSample / arpStepSamples) % chord.arpHz.size
            val inArpSec = (inChordSample % arpStepSamples).toDouble() / SAMPLE_RATE
            val arpFreq = chord.arpHz[arpIdx]
            val arpEnv = (1.0 - exp(-inArpSec / 0.014)) * exp(-inArpSec * 1.85)
            val arpWave = sin(2.0 * PI * arpFreq * tSec) * 0.50 +
                sin(2.0 * PI * arpFreq * 2.0 * tSec) * 0.16 +
                sin(2.0 * PI * arpFreq * 3.0 * tSec) * 0.05

            // 4. Subtle distant monsoon rain hiss bed (filtered white noise)
            val white = (rng.nextDouble() * 2.0 - 1.0) * 0.028
            rainLp += 0.06 * (white - rainLp)

            val sample = (bassWave * bassEnv * 0.45) +
                (padSum * padCrossfade * 0.34) +
                (arpWave * arpEnv * 0.46) +
                rainLp

            out[i] = sample.toFloat().coerceIn(-1f, 1f)
        }
        return out
    }

    fun writeWavFile(samples: ShortArray, outFile: File, sampleRate: Int = SAMPLE_RATE) {
        val dataBytes = samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataBytes)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(1) // Mono
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(dataBytes)
        }.array()

        FileOutputStream(outFile).use { fos ->
            fos.write(header)
            val buf = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (s in samples) buf.putShort(s)
            fos.write(buf.array())
        }
    }

    fun computeRmsBars(samples: FloatArray, frameCount: Int, barCount: Int = 18): List<FloatArray> {
        if (samples.isEmpty() || frameCount <= 0) return emptyList()
        val samplesPerFrame = (samples.size / frameCount).coerceAtLeast(1)
        return List(frameCount) { frameIdx ->
            val start = frameIdx * samplesPerFrame
            FloatArray(barCount) { b ->
                val sliceSize = (samplesPerFrame / barCount).coerceAtLeast(1)
                val s0 = (start + b * sliceSize).coerceAtMost(samples.lastIndex)
                val s1 = (s0 + sliceSize).coerceAtMost(samples.size)
                var sumSq = 0f
                for (k in s0 until s1) {
                    val v = samples[k]
                    sumSq += v * v
                }
                val rms = sqrt(sumSq / (s1 - s0).coerceAtLeast(1))
                (rms * 6.5f).coerceIn(0.08f, 1f)
            }
        }
    }
}
