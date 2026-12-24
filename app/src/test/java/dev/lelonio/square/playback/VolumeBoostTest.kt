package dev.lelonio.square.playback

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VolumeBoostTest {

    @Before
    fun resetLimiter() {
        VolumeBoost.resetForTests()
    }

    @Test
    fun unityGainLeavesSamplesUntouched() {
        val input = shortArrayOf(0, 1000, -1000, 12000, -12000)
        assertEquals(input.toList(), process(input, 1f).toList())
    }

    @Test
    fun fiveHundredPercentBoostRaisesQuietAudio() {
        val input = ShortArray(480) { 2_000 }
        val output = process(input, 5f)
        assertEquals(10_000, output.first().toInt())
        assertTrue(output.all { it == 10_000.toShort() })
    }

    @Test
    fun loudAudioIsCompressedRatherThanDiscardingTheRequestedGain() {
        val input = ShortArray(480) { 16_000 }
        val output = process(input, 5f)
        val peak = output.maxOf { kotlin.math.abs(it.toInt()) }
        assertTrue("boost should raise the loud programme close to the available headroom", peak >= 30_000)
        assertTrue("limiter must keep output below its ceiling", peak <= (32_768f * 0.97f).toInt())
    }

    @Test
    fun bothStereoChannelsReceiveTheSameWindowGain() {
        val input = ShortArray(480) { index -> if (index % 2 == 0) 16_000 else 8_000 }
        val output = process(input, 5f)
        val left = output[0].toInt()
        val right = output[1].toInt()
        assertTrue(left > 16_000)
        assertTrue(right > 8_000)
        assertTrue("stereo balance must remain unchanged", kotlin.math.abs(left - right * 2) <= 2)
    }

    private fun process(input: ShortArray, gain: Float): ShortArray {
        val buffer = ByteBuffer.allocateDirect(input.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        val view = buffer.asShortBuffer()
        input.forEachIndexed { index, sample -> view.put(index, sample) }
        VolumeBoost.apply(buffer, input.size * 2, gain, channels = 2, sampleRate = 48_000)
        val result = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return ShortArray(input.size) { result.get(it) }
    }
}
