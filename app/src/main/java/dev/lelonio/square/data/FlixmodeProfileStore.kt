package dev.lelonio.square.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** The local profile shown by Flixmode; it is not a Spotify or YouTube account. */
data class FlixmodeProfile(
    val name: String,
    val avatarUri: String? = null,
)

class FlixmodeProfileStore(context: Context, fallbackName: String = "Flixmode") {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    private val _profile = MutableStateFlow(read(fallbackName))
    val profile: StateFlow<FlixmodeProfile> = _profile.asStateFlow()

    private fun read(fallbackName: String): FlixmodeProfile {
        val savedName = prefs.getString(KEY_NAME, null)
        val name = savedName?.trim()?.takeIf { it.isNotEmpty() }
            ?: fallbackName.trim().takeIf { it.isNotEmpty() }
            ?: "Flixmode"
        if (savedName.isNullOrBlank()) {
            prefs.edit().putString(KEY_NAME, name).apply()
        }
        return FlixmodeProfile(
            name = name,
            avatarUri = prefs.getString(KEY_AVATAR, null)?.takeIf { it.isNotBlank() },
        )
    }

    fun setName(value: String) {
        val name = value.trim().take(MAX_NAME_LENGTH)
        require(name.isNotEmpty()) { "Profil adı boş olamaz." }
        val updated = _profile.value.copy(name = name)
        prefs.edit().putString(KEY_NAME, name).apply()
        _profile.value = updated
    }

    /** Copies the chosen image into private storage; no temporary picker grant is retained. */
    suspend fun setAvatar(context: Context, source: Uri): String = withContext(Dispatchers.IO) {
        val resolver = context.applicationContext.contentResolver
        val mime = resolver.getType(source) ?: error("Seçilen dosyanın türü okunamadı.")
        require(mime.startsWith("image/")) { "Seçilen dosya bir resim değil." }

        val extension = when (mime.lowercase()) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            else -> "jpg"
        }
        val directory = File(appContext.filesDir, PROFILE_DIRECTORY)
        if (!directory.exists() && !directory.mkdirs()) {
            error("Profil fotoğrafı klasörü oluşturulamadı.")
        }

        val id = UUID.randomUUID().toString()
        val temporary = File(directory, "$id.tmp")
        val destination = File(directory, "$id.$extension")
        try {
            val input = resolver.openInputStream(source) ?: error("Fotoğraf okunamadı.")
            input.use { stream ->
                temporary.outputStream().buffered().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_AVATAR_BYTES) { "Profil fotoğrafı en fazla 5 MB olabilir." }
                        output.write(buffer, 0, count)
                    }
                    require(total > 0L) { "Seçilen fotoğraf boş." }
                }
            }
            if (!temporary.renameTo(destination)) {
                error("Profil fotoğrafı güvenli şekilde kaydedilemedi.")
            }

            val oldUri = _profile.value.avatarUri
            val savedUri = Uri.fromFile(destination).toString()
            val updated = _profile.value.copy(avatarUri = savedUri)
            prefs.edit().putString(KEY_AVATAR, savedUri).apply()
            _profile.value = updated
            deleteOwnedAvatar(oldUri, directory)
            savedUri
        } catch (error: Throwable) {
            temporary.delete()
            destination.delete()
            throw error
        }
    }

    fun removeAvatar() {
        val previous = _profile.value.avatarUri
        prefs.edit().remove(KEY_AVATAR).apply()
        _profile.value = _profile.value.copy(avatarUri = null)
        deleteOwnedAvatar(previous, File(appContext.filesDir, PROFILE_DIRECTORY))
    }

    private fun deleteOwnedAvatar(rawUri: String?, directory: File) {
        if (rawUri.isNullOrBlank()) return
        runCatching {
            val old = File(Uri.parse(rawUri).path ?: return)
            val root = directory.canonicalFile
            val candidate = old.canonicalFile
            if (candidate.parentFile == root && candidate.isFile) candidate.delete()
        }
    }

    private companion object {
        const val FILE_NAME = "flixmode_profile"
        const val KEY_NAME = "name"
        const val KEY_AVATAR = "avatar_uri"
        const val PROFILE_DIRECTORY = "flixmode-profile"
        const val MAX_NAME_LENGTH = 32
        const val MAX_AVATAR_BYTES = 5L * 1024L * 1024L
    }
}
