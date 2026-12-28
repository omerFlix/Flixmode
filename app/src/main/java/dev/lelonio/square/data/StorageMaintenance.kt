package dev.lelonio.square.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class StorageCleanupResult(
    val deletedFiles: Int,
    val freedBytes: Long,
)

/**
 * Removes only old .tmp/.temp files from the app cache directory.
 * Persistent downloaded audio lives under filesDir and is never scanned.
 */
object StorageMaintenance {
    private const val MINIMUM_AGE_MS = 7L * 24L * 60L * 60L * 1_000L
    private val TEMP_EXTENSIONS = setOf("tmp", "temp")

    suspend fun cleanStaleTemporaryFiles(context: Context): StorageCleanupResult = withContext(Dispatchers.IO) {
        val root = context.applicationContext.cacheDir.canonicalFile
        val cutoff = System.currentTimeMillis() - MINIMUM_AGE_MS
        var count = 0
        var bytes = 0L

        root.walkTopDown()
            .filter { file ->
                runCatching {
                    if (!file.isFile || file.lastModified() >= cutoff) return@runCatching false
                    val canonical = file.canonicalFile
                    if (!canonical.path.startsWith(root.path + File.separator)) return@runCatching false
                    canonical.extension.lowercase() in TEMP_EXTENSIONS
                }.getOrDefault(false)
            }
            .toList()
            .forEach { file ->
                val size = file.length()
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    count++
                    bytes += size
                }
            }

        StorageCleanupResult(count, bytes)
    }
}
