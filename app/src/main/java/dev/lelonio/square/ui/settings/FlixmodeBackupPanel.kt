package dev.lelonio.square.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.lelonio.square.R
import dev.lelonio.square.data.FlixmodeBackupStore
import kotlinx.coroutines.launch

@Composable
internal fun FlixmodeBackupPanel(store: FlixmodeBackupStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var restoreUri by remember { mutableStateOf<android.net.Uri?>(null) }

    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) scope.launch {
            runCatching { store.exportTo(uri) }
                .onSuccess {
                    android.widget.Toast.makeText(
                        context,
                        context.getString(R.string.backup_exported),
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
                .onFailure {
                    android.util.Log.w("FlixmodeBackup", "backup export failed", it)
                    android.widget.Toast.makeText(
                        context,
                        context.getString(R.string.backup_failed),
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
        }
    }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        restoreUri = uri
    }

    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.flixmode_backup), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.flixmode_backup_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { exportPicker.launch("flixmode-backup.json") }) {
                    Text(stringResource(R.string.export_backup))
                }
                OutlinedButton(onClick = { importPicker.launch(arrayOf("application/json", "text/json", "text/plain")) }) {
                    Text(stringResource(R.string.import_backup))
                }
            }
        }
    }

    val source = restoreUri
    if (source != null) {
        AlertDialog(
            onDismissRequest = { restoreUri = null },
            title = { Text(stringResource(R.string.restore_backup_title)) },
            text = { Text(stringResource(R.string.restore_backup_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        restoreUri = null
                        scope.launch {
                            runCatching { store.restoreFrom(source) }
                                .onSuccess { imported ->
                                    android.widget.Toast.makeText(
                                        context,
                                        context.getString(R.string.backup_restored, imported),
                                        android.widget.Toast.LENGTH_LONG,
                                    ).show()
                                }
                                .onFailure {
                                    android.util.Log.w("FlixmodeBackup", "backup restore failed", it)
                                    android.widget.Toast.makeText(
                                        context,
                                        context.getString(R.string.backup_invalid),
                                        android.widget.Toast.LENGTH_LONG,
                                    ).show()
                                }
                        }
                    },
                ) { Text(stringResource(R.string.restore_backup_action)) }
            },
            dismissButton = {
                TextButton(onClick = { restoreUri = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}
