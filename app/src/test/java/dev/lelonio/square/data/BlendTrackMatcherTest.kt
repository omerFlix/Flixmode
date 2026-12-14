package dev.lelonio.square.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BlendTrackMatcherTest {

    private fun track(
        uri: String,
        name: String,
        artist: String,
        durationMs: Long = 180_000,
    ) = CatalogTrack(uri = uri, name = name, artist = artist, durationMs = durationMs)

    @Test
    fun matchesSameSongAcrossDifferentCatalogueIds() {
        val source = track("spotify:track:source", "Night Drive", "Nova", 181_000)
        val youtubeMatch = track("ytmusic:track:target", "Night Drive", "Nova", 180_000)

        assertEquals(youtubeMatch, BlendTrackMatcher.match(source, listOf(youtubeMatch)))
    }

    @Test
    fun rejectsSameTitleByDifferentArtist() {
        val source = track("spotify:track:source", "Stay", "Artist A")
        val wrong = track("ytmusic:track:wrong", "Stay", "Artist B")

        assertNull(BlendTrackMatcher.match(source, listOf(wrong)))
    }

    @Test
    fun rejectsLikelyDifferentRecordingByDuration() {
        val source = track("spotify:track:source", "Intro", "Artist A", 40_000)
        val wrong = track("ytmusic:track:wrong", "Intro", "Artist A", 95_000)

        assertNull(BlendTrackMatcher.match(source, listOf(wrong)))
    }
}
