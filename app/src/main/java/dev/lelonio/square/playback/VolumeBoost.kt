package dev.lelonio.square.playback

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Master gain for interleaved signed 16-bit little-endian PCM.
 *
 * A simple peak limiter made the slider appear broken on already-mastered
 * music: as soon as a packet contained a full-scale peak, it reduced the
 * requested gain back to 1x for the entire packet. Most commercial tracks do
 * contain such peaks in nearly every packet.
 *
 * This version applies a linked, short-window compressor. Each 5 ms window
 * receives one gain value for every channel, preserving its stereo balance and
 * frequency response. Quiet windows receive the requested gain; loud windows
 * are compressed with a fast attack and a smooth release, then held below the
 * PCM ceiling. This raises perceived loudness without hard-clipping samples.
 */
object VolumeBoost {
    private const val FULL_SCALE = 32768f
    private const val PEAK_CEILING = 0.97f
    private const val PEAK_CEILING_SAMPLE = (FULL_SCALE * PEAK_CEILING).toInt()
    private const val COMPRESSOR_THRESHOLD = 0.72f
    // 8:1 was reducing already-mastered tracks too aggressively: 500% on
    // ordinary loud material often landed barely above its original level.
    // 4:1 uses more of the available headroom while the final ceiling still
    // prevents digital clipping.
    private const val COMPRESSOR_RATIO = 4f
    private const val RELEASE_MS = 80f
    private const val MAX_GAIN = 5f

    /** Current linked gain reduction; shared with the audio thread. */
    private var limiterReduction = 1f

    @Synchronized
    fun apply(data: ByteBuffer, sizeInBytes: Int, gain: Float, channels: Int, sampleRate: Int) {
        if (sizeInBytes < 2) return

        val requestedGain = gain.coerceIn(1f, MAX_GAIN)
        if (requestedGain <= 1f) {
            limiterReduction = 1f
            return
        }

        val samples = data.duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val count = min(sizeInBytes / 2, samples.limit())
        if (count <= 0) return

        val channelCount = channels.coerceAtLeast(1)
        val safeRate = sampleRate.coerceAtLeast(8_000)
        val windowFrames = (safeRate / 200).coerceAtLeast(1) // 5 ms
        val windowSamples = (windowFrames * channelCount).coerceAtLeast(channelCount)
        val releaseAmount = (1.0 - exp(-5.0 / RELEASE_MS)).toFloat()
        val thresholdDb = 20f * log10(COMPRESSOR_THRESHOLD)

        var start = 0
        while (start < count) {
            val end = min(start + windowSamples, count)
            var peak = 0
            for (i in start until end) {
                peak = maxOf(peak, abs(samples.get(i).toInt()))
            }

            if (peak > 0) {
                val amplifiedPeak = (peak / FULL_SCALE) * requestedGain
                val targetReduction = if (amplifiedPeak <= COMPRESSOR_THRESHOLD) {
                    1f
                } else {
                    val inputDb = 20f * log10(amplifiedPeak)
                    val outputDb = thresholdDb + (inputDb - thresholdDb) / COMPRESSOR_RATIO
                    val compressedPeak = 10f.pow(outputDb / 20f)
                    min(
                        compressedPeak / amplifiedPeak,
                        PEAK_CEILING / amplifiedPeak,
                    ).coerceIn(0f, 1f)
                }

                // Attack immediately to protect peaks; release gradually to
                // avoid audible pumping between adjacent windows.
                limiterReduction = if (targetReduction < limiterReduction) {
                    targetReduction
                } else {
                    limiterReduction + (1f - limiterReduction) * releaseAmount
                }

                val appliedGain = requestedGain * limiterReduction
                for (i in start until end) {
                    val scaled = (samples.get(i) * appliedGain).roundToInt()
                        .coerceIn(-PEAK_CEILING_SAMPLE, PEAK_CEILING_SAMPLE)
                    samples.put(i, scaled.toShort())
                }
            }
            start = end
        }
    }

    /** Isolated state reset for deterministic JVM tests. */
    @Synchronized
    internal fun resetForTests() {
        limiterReduction = 1f
    }
}
