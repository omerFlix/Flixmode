package dev.lelonio.square.playback

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 8D panner: the sound circles the listener, one full turn every [PERIOD_SECONDS].
 *
 * In place on interleaved 16-bit little-endian stereo PCM, the same shape as
 * [Equalizer]'s filter so it sits in the same place in the write path. Equal
 * power panning keeps the loudness steady across the sweep; the sqrt(2) makes
 * the centre unity gain. Anything that is not stereo is left as it is.
 */
class EightDPanner {

    private var phase = 0.0

    fun apply(data: ByteBuffer, sizeInBytes: Int, channels: Int, sampleRate: Int, amount: Float) {
        val depth = amount.coerceIn(0f, 1f)
        if (depth <= 0f || channels != 2 || sampleRate <= 0) return

        val shorts = data.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val samples = minOf(sizeInBytes / 2, shorts.limit())
        val frames = samples / 2
        val step = 2.0 * PI / (PERIOD_SECONDS * sampleRate)
        val root2 = sqrt(2.0)

        for (f in 0 until frames) {
            val pan = sin(phase) * depth
            phase += step
            if (phase >= 2 * PI) phase -= 2 * PI

            val theta = (pan + 1.0) * PI / 4.0
            val gainL = cos(theta) * root2
            val gainR = sin(theta) * root2

            val i = f * 2
            val l = (shorts.get(i) * gainL).toInt().coerceIn(-32768, 32767)
            val r = (shorts.get(i + 1) * gainR).toInt().coerceIn(-32768, 32767)
            shorts.put(i, l.toShort())
            shorts.put(i + 1, r.toShort())
        }
    }

    private companion object {
        const val PERIOD_SECONDS = 8.0
    }
}
