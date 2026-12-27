package dev.lelonio.square.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class EqualizerTest {
    @Test
    fun changingPreampEnablesTheCurveAndSnapsToHalfDecibels() {
        val key = "test:${UUID.randomUUID()}"

        Equalizer.setPreamp(key, 3.26f)

        val curve = Equalizer.curveFor(key)
        assertTrue(curve.enabled)
        assertEquals(3.5f, curve.preamp, 0.001f)
    }

    @Test
    fun preampIsClampedToTheSupportedRange() {
        val key = "test:${UUID.randomUUID()}"

        Equalizer.setPreamp(key, 99f)

        assertEquals(Equalizer.RANGE_DB, Equalizer.curveFor(key).preamp, 0.001f)
    }
}
