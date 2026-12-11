package dev.lelonio.square.playback

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Plain gain on interleaved 16-bit little-endian PCM, in place.
 *
 * Above 1 this clips loud passages: 2.5 is about +8 dB, and a track that is
 * already near full scale has nowhere to go but the rails. That is the price of
 * the boost, not a bug, and it is why the top of the range is set where it is.
 */
object VolumeBoost {

    fun apply(data: ByteBuffer, sizeInBytes: Int, gain: Float) {
        if (gain <= 1f) return
        val shorts = data.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val samples = minOf(sizeInBytes / 2, shorts.limit())
        for (i in 0 until samples) {
            val boosted = (shorts.get(i) * gain).toInt().coerceIn(-32768, 32767)
            shorts.put(i, boosted.toShort())
        }
    }
}
