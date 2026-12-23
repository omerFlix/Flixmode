package dev.lelonio.square.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.lelonio.square.data.BlendRepository
import dev.lelonio.square.data.CatalogTrack
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch

/** Lets a listener add the selected catalogue track to one of their shared lists. */
@Composable
fun BlendPickerDialog(
    track: CatalogTrack,
    onDismiss: () -> Unit,
    onAdded: () -> Unit,
) {
    val repository = remember { BlendRepository() }
    val scope = rememberCoroutineScope()
    var blends by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    var loading by remember { mutableStateOf(true) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var labels by remember { mutableStateOf(emptyMap<String, Pair<String, String>>()) }

    LaunchedEffect(repository) {
        var registration: com.google.firebase.firestore.ListenerRegistration? = null
        try {
            registration = repository.observeMyBlends(
                onChange = {
                    blends = it
                    loading = false
                },
                onError = {
                    error = it.message ?: "Blend listesi yüklenemedi."
                    loading = false
                },
            )
            awaitCancellation()
        } finally {
            registration?.remove()
        }
    }

    val blendIds = blends.map { it.first }
    DisposableEffect(blendIds) {
        val registrations = blendIds.map { blendId ->
            repository.observeBlend(
                blendId = blendId,
                onChange = { document ->
                    val names = (document?.get("members") as? List<*>).orEmpty()
                        .mapNotNull { member ->
                            (member as? Map<*, *>)?.get("displayName")?.toString()
                                ?.takeIf { it.isNotBlank() }
                        }.distinct()
                    val title = if (names.size >= 2) names.joinToString(" ve ") + " Blend"
                        else blends.firstOrNull { it.first == blendId }?.second ?: "Flixmode Blend"
                    labels = labels + (blendId to (title to names.joinToString(" · ")))
                },
                onError = { error = it.message ?: "Blend üyeleri yüklenemedi." },
            )
        }
        onDispose { registrations.forEach { it.remove() } }
    }

    AlertDialog(
        onDismissRequest = { if (busyId == null) onDismiss() },
        title = { Text("Blend’e ekle") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text(track.name, style = MaterialTheme.typography.titleSmall)
                Text(track.artist, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
                when {
                    loading -> CircularProgressIndicator()
                    blends.isEmpty() -> Text("Henüz Blend’in yok. Önce Kitaplık bölümünden bir Blend oluştur veya daveti kabul et.")
                    else -> blends.forEach { (blendId, name) ->
                        val (title, members) = labels[blendId]
                            ?: (name to "Üyeler yükleniyor…")
                        Column(Modifier.fillMaxWidth()) {
                        TextButton(
                            enabled = busyId == null,
                            onClick = {
                                scope.launch {
                                    busyId = blendId
                                    error = null
                                    try {
                                        repository.addTrack(blendId, track)
                                        onAdded()
                                    } catch (failure: Exception) {
                                        error = failure.message ?: "Şarkı Blend’e eklenemedi."
                                    } finally {
                                        busyId = null
                                    }
                                }
                            },
                        ) {
                            if (busyId == blendId) CircularProgressIndicator()
                            else Text(title, style = MaterialTheme.typography.titleSmall)
                        }
                        Text(
                            if (members.isBlank()) "Ortak çalma listesi" else members,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 12.dp, bottom = 6.dp),
                        )
                        }
                    }
                }
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = busyId == null, onClick = onDismiss) { Text("Kapat") }
        },
    )
}
