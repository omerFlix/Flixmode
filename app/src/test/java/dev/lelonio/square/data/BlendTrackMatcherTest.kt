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
    fun resolvedTracksKeepTheirCanonicalSourceUris() {
        val sourceUri = "spotify:track:source"
        val resolved = track("ytmusic:track:target", "Night Drive", "Nova")

        val result = BlendTrackResolutionMapper.map(listOf(sourceUri to resolved))

        assertEquals(listOf(resolved), result.tracks)
        assertEquals(listOf(sourceUri), result.sourceUris[resolved.uri])
    }

    @Test
    fun duplicateResolutionsKeepOneRowAndItsFirstSourceUri() {
        val firstSource = "spotify:track:first"
        val secondSource = "ytmusic:track:second"
        val resolved = track("ytmusic:track:target", "Night Drive", "Nova")

        val result = BlendTrackResolutionMapper.map(
            listOf(firstSource to resolved, secondSource to resolved),
        )

        assertEquals(listOf(resolved), result.tracks)
        assertEquals(listOf(firstSource, secondSource), result.sourceUris[resolved.uri])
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
