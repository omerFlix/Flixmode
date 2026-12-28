package dev.lelonio.square.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
data class SavedQueue(
    val id: String,
    val name: String,
    val tracks: List<CatalogTrack>,
    val savedAt: Long,
)

/** Small, local queue library. It never writes to the connected music service. */
class SavedQueueStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(SavedQueue.serializer())

    private val _queues = MutableStateFlow(read())
    val queues: StateFlow<List<SavedQueue>> = _queues.asStateFlow()

    fun save(name: String, tracks: List<CatalogTrack>): SavedQueue {
        val cleanName = name.trim().take(MAX_NAME_LENGTH)
        require(cleanName.isNotEmpty()) { "Kuyruk adı boş olamaz." }
        require(tracks.isNotEmpty()) { "Kaydedilecek şarkı yok." }
        require(tracks.size <= MAX_TRACKS) { "Bir kuyruk en fazla $MAX_TRACKS şarkı içerebilir." }

        val saved = SavedQueue(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            tracks = tracks.toList(),
            savedAt = System.currentTimeMillis(),
        )
        publish((listOf(saved) + _queues.value).take(MAX_QUEUES))
        return saved
    }

    fun delete(id: String) {
        publish(_queues.value.filterNot { it.id == id })
    }

    fun replaceFromBackup(queues: List<SavedQueue>) {
        val safe = queues.asSequence()
            .filter { it.id.isNotBlank() && it.name.isNotBlank() && it.tracks.isNotEmpty() }
            .map { it.copy(name = it.name.trim().take(MAX_NAME_LENGTH), tracks = it.tracks.take(MAX_TRACKS)) }
            .filter { it.tracks.isNotEmpty() }
            .take(MAX_QUEUES)
            .toList()
        publish(safe)
    }

    private fun publish(value: List<SavedQueue>) {
        _queues.value = value
        prefs.edit().putString(KEY_QUEUES, json.encodeToString(serializer, value)).apply()
    }

    private fun read(): List<SavedQueue> {
        val raw = prefs.getString(KEY_QUEUES, null) ?: return emptyList()
        return runCatching { json.decodeFromString(serializer, raw) }
            .getOrDefault(emptyList())
            .filter { it.id.isNotBlank() && it.name.isNotBlank() && it.tracks.isNotEmpty() }
            .take(MAX_QUEUES)
    }

    private companion object {
        const val FILE_NAME = "flixmode_saved_queues"
        const val KEY_QUEUES = "queues"
        const val MAX_NAME_LENGTH = 40
        const val MAX_TRACKS = 250
        const val MAX_QUEUES = 30
    }
}
