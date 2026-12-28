package dev.lelonio.square.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Recently played tracks, kept locally.
 *
 * Playback transitions record only tracks that actually start. No provider
 * history API or account credentials are needed.
 */
class RecentStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(CatalogTrack.serializer())

    private val _tracks = MutableStateFlow(load())
    val tracks: StateFlow<List<CatalogTrack>> = _tracks.asStateFlow()

    /** Records a play, moving a repeated track to the front. */
    suspend fun record(track: CatalogTrack) = withContext(Dispatchers.IO) {
        if (track.name.isBlank() || track.uri.isBlank()) return@withContext
        val updated = (listOf(track) + _tracks.value.filterNot { it.uri == track.uri })
            .filter { it.name.isNotBlank() && it.uri.isNotBlank() }
            .take(LIMIT)
        _tracks.value = updated
        prefs.edit()
            .putString(KEY_TRACKS, json.encodeToString(serializer, updated))
            .apply()
    }

    /** Replaces local history with validated entries from a Flixmode backup. */
    suspend fun replaceFromBackup(tracks: List<CatalogTrack>) = withContext(Dispatchers.IO) {
        val safe = tracks.asSequence()
            .filter { it.uri.isNotBlank() && it.name.isNotBlank() }
            .distinctBy { it.uri }
            .take(LIMIT)
            .toList()
        _tracks.value = safe
        prefs.edit()
            .putString(KEY_TRACKS, json.encodeToString(serializer, safe))
            .apply()
    }

    fun clear() {
        _tracks.value = emptyList()
        prefs.edit().remove(KEY_TRACKS).apply()
    }

    private fun load(): List<CatalogTrack> {
        val raw = prefs.getString(KEY_TRACKS, null) ?: return emptyList()
        return runCatching { json.decodeFromString(serializer, raw) }
            .getOrDefault(emptyList())
            .filter { it.name.isNotBlank() && it.uri.isNotBlank() }
            .take(LIMIT)
    }

    private companion object {
        const val FILE_NAME = "square_recent"
        const val KEY_TRACKS = "tracks"
        const val LIMIT = 20
    }
}
