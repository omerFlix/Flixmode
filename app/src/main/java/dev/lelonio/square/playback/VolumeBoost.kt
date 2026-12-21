package dev.lelonio.square.playback

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Transparent master gain for interleaved signed 16-bit little-endian PCM.
 *
 * The previous soft-knee curve compressed every peak independently. Bass-heavy
 * transients therefore drove the limiter harder and made the boosted signal
 * sound bassier while vocals/instruments seemed not to rise. Instead, measure
 * the peak of this PCM block and apply ONE linear gain to every sample. This
 * preserves the exact spectral balance; if there is not enough headroom, the
 * requested gain is reduced uniformly rather than distorting individual peaks.
 */
object VolumeBoost {
    private const val FULL_SCALE = 32768f
    private const val PEAK_CEILING = 0.97f

    fun apply(data: ByteBuffer, sizeInBytes: Int, gain: Float, channels: Int, sampleRate: Int) {
        if (sizeInBytes < 2 || gain <= 1f) return

        val samples = data.duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val count = min(sizeInBytes / 2, samples.limit())
        if (count <= 0) return

        // Find the block peak before changing any sample.
        var peak = 0
        for (i in 0 until count) {
            peak = maxOf(peak, abs(samples.get(i).toInt()))
        }
        if (peak == 0) return

        val peakLinear = peak / FULL_SCALE
        val safeGain = min(gain, PEAK_CEILING / peakLinear)
        if (safeGain <= 1f) return

        // A single linear multiplier for the entire block: no frequency-
        // dependent gain, soft clipping, or bass-triggered spectral pumping.
        for (i in 0 until count) {
            val scaled = (samples.get(i) * safeGain).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            samples.put(i, scaled.toShort())
        }
    }
}
