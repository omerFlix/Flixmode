package dev.lelonio.square.playback

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sign

/**
 * Independent master gain on interleaved 16-bit little-endian PCM.
 * Bass is not altered here: equalisation runs first, then master gain and
 * peak limiting. The volume control therefore cannot change the bass curve.
 */
object VolumeBoost {
    private const val SOFT_KNEE = 0.985f
    private const val FULL_SCALE = 32768f
    private const val MAX_SAMPLE = 32767f

    fun apply(data: ByteBuffer, sizeInBytes: Int, gain: Float, channels: Int, sampleRate: Int) {
        if (sizeInBytes < 2 || gain <= 1f) return
        val samplesView = data.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val samples = minOf(sizeInBytes / 2, samplesView.limit())
        for (index in 0 until samples) {
            val normalized = samplesView.get(index).toFloat() * gain / FULL_SCALE
            val magnitude = abs(normalized)
            val limited = if (magnitude <= SOFT_KNEE) magnitude else {
                val excess = magnitude - SOFT_KNEE
                SOFT_KNEE + (1f - SOFT_KNEE) * (excess / (excess + (1f - SOFT_KNEE)))
            }
            val output = (limited * sign(normalized) * FULL_SCALE)
                .coerceIn(-FULL_SCALE, MAX_SAMPLE).toInt()
            samplesView.put(index, output.toShort())
        }
    }
}
