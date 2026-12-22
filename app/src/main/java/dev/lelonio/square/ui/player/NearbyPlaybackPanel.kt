package dev.lelonio.square.ui.player

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lelonio.square.playback.nearby.NearbyPlaybackSync

/**
 * Local phone/tablet pairing. Each device starts its own local player;
 * this panel only establishes the nearby transport between them.
 */
@Composable
fun NearbyPlaybackPanel() {
    val context = LocalContext.current
    val state by NearbyPlaybackSync.state.collectAsStateWithLifecycle()

    val permissions = remember {
        when {
            Build.VERSION.SDK_INT >= 33 -> arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.NEARBY_WIFI_DEVICES,
            )
            Build.VERSION.SDK_INT >= 31 -> arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.ACCESS_FINE_LOCATION,
            )
            else -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    var pendingAction = remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val allowed = permissions.all { permission ->
            results[permission] == true ||
                ContextCompat.checkSelfPermission(context, permission) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        val action = pendingAction.value
        pendingAction.value = null
        if (allowed) {
            when (action) {
                "advertise" -> NearbyPlaybackSync.startAdvertising(context, android.os.Build.MODEL)
                "discover" -> NearbyPlaybackSync.startDiscovery(context, android.os.Build.MODEL)
            }
        } else {
            NearbyPlaybackSync.setError("Yakındaki cihaz izni verilmedi")
        }
    }

    fun request(action: String) {
        val granted = permissions.all {
            ContextCompat.checkSelfPermission(context, it) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (granted) {
            when (action) {
                "advertise" -> NearbyPlaybackSync.startAdvertising(context, Build.MODEL)
                "discover" -> NearbyPlaybackSync.startDiscovery(context, Build.MODEL)
            }
        } else {
            pendingAction.value = action
            permissionLauncher.launch(permissions)
        }
    }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Yakındaki cihazlarla senkronizasyon", style = MaterialTheme.typography.titleMedium)
        Text(
            "Telefon ve tablet aynı Flixmode oturumunda eşleşir. Her cihaz sesi kendi hoparlöründen verir.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { request("advertise") },
                enabled = state.connected.isEmpty() && !state.advertising,
                modifier = Modifier.weight(1f),
            ) { Text("Bu cihazı yayınla") }
            OutlinedButton(
                onClick = { request("discover") },
                enabled = state.connected.isEmpty() && !state.discovering,
                modifier = Modifier.weight(1f),
            ) { Text("Cihaz ara") }
        }
        if (state.advertising || state.discovering) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(strokeWidth = 2.dp)
                Text(state.status ?: "Bağlantı bekleniyor", style = MaterialTheme.typography.bodyMedium)
            }
        }
        state.connected.forEach { peer ->
            Text("Bağlandı: ${peer.name}", color = MaterialTheme.colorScheme.primary)
        }
        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (state.advertising || state.discovering || state.connected.isNotEmpty()) {
            OutlinedButton(
                onClick = { NearbyPlaybackSync.stop() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Senkronizasyon bağlantısını durdur") }
        }
    }
}
