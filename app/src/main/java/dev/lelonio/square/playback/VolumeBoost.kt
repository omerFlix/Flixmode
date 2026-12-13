package dev.lelonio.square.playback

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sign

/**
 * Gain on interleaved 16-bit little-endian PCM, in place.
 *
 * A smooth limiter catches peaks once the requested gain would cross full
 * scale. Unlike hard clipping, the curve has no abrupt corner at the ceiling;
 * quiet passages still receive the full requested gain while hot transients
 * are compressed gently. This makes the 300% setting usable without turning
 * every peak into the same squared-off waveform.
 */
object VolumeBoost {

    private const val SOFT_KNEE = 0.985f
    private const val FULL_SCALE = 32768f
    private const val MAX_SAMPLE = 32767f

    fun apply(data: ByteBuffer, sizeInBytes: Int, gain: Float) {
        if (gain <= 1f || sizeInBytes < 2) return

        val samplesView = data.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val samples = minOf(sizeInBytes / 2, samplesView.limit())
        for (index in 0 until samples) {
            val amplified = samplesView.get(index).toFloat() * gain
            val normalized = amplified / FULL_SCALE
            val magnitude = abs(normalized)
            val limited = if (magnitude <= SOFT_KNEE) {
                magnitude
            } else {
                val excess = magnitude - SOFT_KNEE
                SOFT_KNEE + (1f - SOFT_KNEE) *
                    (excess / (excess + (1f - SOFT_KNEE)))
            }
            val output = (limited * sign(normalized) * FULL_SCALE)
                .coerceIn(-FULL_SCALE, MAX_SAMPLE)
                .toInt()
            samplesView.put(index, output.toShort())
        }
    }
}
