package dev.lelonio.square.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class FlixmodeBackupPayload(
    val schemaVersion: Int,
    val exportedAt: Long,
    val profileName: String,
    val recentTracks: List<CatalogTrack>,
    val savedQueues: List<SavedQueue>,
)

/**
 * Imports and exports only Flixmode-owned data. Provider credentials, OAuth
 * tokens, YouTube cookies, API keys and account sessions are never included.
 */
class FlixmodeBackupStore(
    context: Context,
    private val profile: FlixmodeProfileStore,
    private val recent: RecentStore,
    private val queues: SavedQueueStore,
) {
    private val appContext = context.applicationContext
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    suspend fun exportTo(destination: Uri) = withContext(Dispatchers.IO) {
        val payload = FlixmodeBackupPayload(
            schemaVersion = SCHEMA_VERSION,
            exportedAt = System.currentTimeMillis(),
            profileName = profile.profile.value.name,
            recentTracks = recent.tracks.value,
            savedQueues = queues.queues.value,
        )
        val bytes = json.encodeToString(FlixmodeBackupPayload.serializer(), payload).toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_BACKUP_BYTES) { "Yedek dosyası 8 MB sınırını aşıyor." }
        val output = appContext.contentResolver.openOutputStream(destination, "wt")
            ?: error("Yedek dosyası yazılamadı.")
        output.use { it.write(bytes) }
    }

    suspend fun restoreFrom(source: Uri): Int = withContext(Dispatchers.IO) {
        val input = appContext.contentResolver.openInputStream(source)
            ?: error("Yedek dosyası okunamadı.")
        val bytes = input.use { stream ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_BACKUP_BYTES) { "Yedek dosyası 8 MB sınırını aşıyor." }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
        val payload = json.decodeFromString(
            FlixmodeBackupPayload.serializer(),
            bytes.toString(Charsets.UTF_8),
        )
        require(payload.schemaVersion == SCHEMA_VERSION) { "Bu yedek dosyasının sürümü desteklenmiyor." }
        require(payload.profileName.isNotBlank()) { "Yedek dosyasında profil adı bulunamadı." }

        // All imported values are local app data; no connected account is touched.
        profile.setName(payload.profileName)
        recent.replaceFromBackup(payload.recentTracks)
        queues.replaceFromBackup(payload.savedQueues)
        payload.recentTracks.size + payload.savedQueues.sumOf { it.tracks.size }
    }

    private companion object {
        const val SCHEMA_VERSION = 1
        const val MAX_BACKUP_BYTES = 8 * 1024 * 1024
    }
}
