package dev.lelonio.square.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.lelonio.square.data.BlendRepository
import kotlinx.coroutines.awaitCancellation
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A factual 2026 recap for a shared Blend. Events start being collected from
 * the version that introduced this card; older plays are not backfilled.
 */
@Composable
internal fun Blend2026SummaryCard(blendId: String) {
    val repository = remember { BlendRepository() }
    var events by remember(blendId) { mutableStateOf<List<BlendRepository.HistoryEvent>?>(null) }
    var error by remember(blendId) { mutableStateOf<String?>(null) }

    LaunchedEffect(blendId) {
        val registration = repository.observeHistory(
            blendId = blendId,
            year = 2026,
            onChange = {
                events = it
                error = null
            },
            onError = {
                error = it.message ?: "Blend özeti yüklenemedi."
                events = emptyList()
            },
        )
        try {
            awaitCancellation()
        } finally {
            registration.remove()
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text("Blend 2026 Özeti", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            when {
                events == null -> Text(
                    "Blend hareketleri yükleniyor…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                error != null -> Text(
                    error.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                events.orEmpty().isEmpty() -> Text(
                    "Bu özet, bu güncellemeden itibaren gerçekleşen ekleme ve silmeleri kaydeder. Veri geldikçe istatistikler burada görünecek.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> {
                    val additions = events.orEmpty().filter { it.action == "added" }
                    val removals = events.orEmpty().count { it.action == "removed" }
                    val uniqueTracks = additions.map { it.uri }.filter { it.isNotBlank() }.distinct().size
                    val topArtist = additions
                        .map { it.artist.trim() }
                        .filter { it.isNotBlank() }
                        .groupingBy { it }
                        .eachCount()
                        .maxByOrNull { it.value }
                    val topMonth = additions
                        .groupingBy {
                            SimpleDateFormat("MMMM", Locale.forLanguageTag("tr-TR"))
                                .format(Date(it.createdAt))
                        }
                        .eachCount()
                        .maxByOrNull { it.value }

                    Text(
                        "${additions.size} ekleme · ${removals} silme · ${uniqueTracks} farklı şarkı",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    topArtist?.let {
                        Spacer(Modifier.height(5.dp))
                        Text("En çok eklenen sanatçı: ${it.key}", style = MaterialTheme.typography.bodySmall)
                    }
                    topMonth?.let {
                        Spacer(Modifier.height(3.dp))
                        Text("En hareketli ay: ${it.key}", style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(
                        "Geçmiş kayıtları bu sürümle başlar; eski dinlemeler için dakika veya çalma sayısı uydurulmaz.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
