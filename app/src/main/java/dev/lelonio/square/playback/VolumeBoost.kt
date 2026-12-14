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
 * every peak into the same squared-off waveform. Above 300%, a gentle low-shelf
 * reduction keeps the bass from dominating the extra headroom.
 */
object VolumeBoost {

    private const val SOFT_KNEE = 0.985f
    private const val FULL_SCALE = 32768f
    private const val MAX_SAMPLE = 32767f

    private var bassState = DoubleArray(0)
    private var stateChannels = 0
    private var stateSampleRate = 0

    /**
     * At the top 50% of the boost range, gently attenuate only the sub/low-bass
     * component. A one-pole 180 Hz low-pass extracts that component; the
     * reduction reaches 22% at 350%, leaving vocals and treble untouched.
     */
    fun apply(data: ByteBuffer, sizeInBytes: Int, gain: Float, channels: Int, sampleRate: Int) {
        if (gain <= 1f || sizeInBytes < 2) return

        val channelCount = channels.coerceAtLeast(1)
        val rate = sampleRate.coerceAtLeast(8000)
        if (stateChannels != channelCount || stateSampleRate != rate) {
            bassState = DoubleArray(channelCount)
            stateChannels = channelCount
            stateSampleRate = rate
        }
        val alpha = 1.0 - kotlin.math.exp(-2.0 * Math.PI * 180.0 / rate)
        val bassReduction = ((gain - 3f) / 0.5f).coerceIn(0f, 1f) * 0.22f

        val samplesView = data.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val samples = minOf(sizeInBytes / 2, samplesView.limit())
        for (index in 0 until samples) {
            val channel = index % channelCount
            val original = samplesView.get(index).toDouble()
            val low = bassState[channel] + alpha * (original - bassState[channel])
            bassState[channel] = low
            val bassAdjusted = original - low * bassReduction
            val amplified = bassAdjusted.toFloat() * gain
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
