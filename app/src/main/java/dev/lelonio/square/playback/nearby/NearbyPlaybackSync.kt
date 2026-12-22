package dev.lelonio.square.playback.nearby

import android.content.Context
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

/**
 * Nearby Connections transport for Flixmode's local multi-device playback.
 *
 * This class only transports playback snapshots and commands. Playback is
 * always rendered by each device's own player; Spotify Connect is untouched.
 */
object NearbyPlaybackSync {
    private const val SERVICE_ID = "dev.lelonio.square.nearby.playback"
    private const val STRATEGY = Strategy.P2P_STAR

    data class Peer(val id: String, val name: String)

    data class State(
        val advertising: Boolean = false,
        val discovering: Boolean = false,
        val connected: List<Peer> = emptyList(),
        val status: String? = null,
        val error: String? = null,
    )

    private val clientLock = Any()
    @Volatile private var client: ConnectionsClient? = null
    @Volatile private var localName: String = "Flixmode"
    private val peers = ConcurrentHashMap<String, Peer>()
    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    private val _messages = MutableSharedFlow<JSONObject>(
        replay = 0,
        extraBufferCapacity = 32,
    )
    val messages = _messages.asSharedFlow()

    private val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            peers[endpointId] = Peer(endpointId, info.endpointName.ifBlank { "Flixmode cihazı" })
            publish()
            val c = client ?: return
            c.acceptConnection(endpointId, payloadCallback)
                .addOnFailureListener { fail(it) }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (result.status.isSuccess) {
                publish()
            } else {
                peers.remove(endpointId)
                publish(result.status.statusMessage)
            }
        }

        override fun onDisconnected(endpointId: String) {
            peers.remove(endpointId)
            publish()
        }
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            if (payload.type != Payload.Type.BYTES) return
            val bytes = payload.asBytes() ?: return
            val message = runCatching {
                JSONObject(String(bytes, StandardCharsets.UTF_8))
            }.getOrNull() ?: return
            _messages.tryEmit(message)
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) = Unit
    }

    private val endpointCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            val c = client ?: return
            c.requestConnection(localName, endpointId, lifecycle)
                .addOnFailureListener { fail(it) }
        }

        override fun onEndpointLost(endpointId: String) {
            // A lost advertisement is not necessarily a lost established link.
        }
    }

    fun startAdvertising(context: Context, name: String = "Flixmode") {
        val c = getClient(context)
        localName = name.take(32).ifBlank { "Flixmode" }
        c.startAdvertising(
            localName,
            SERVICE_ID,
            lifecycle,
            AdvertisingOptions.Builder().setStrategy(STRATEGY).build(),
        ).addOnSuccessListener {
            _state.value = _state.value.copy(advertising = true, error = null, status = "Cihaz bekleniyor")
        }.addOnFailureListener(::fail)
    }

    fun startDiscovery(context: Context, name: String = "Flixmode") {
        val c = getClient(context)
        localName = name.take(32).ifBlank { "Flixmode" }
        c.startDiscovery(
            SERVICE_ID,
            endpointCallback,
            DiscoveryOptions.Builder().setStrategy(STRATEGY).build(),
        ).addOnSuccessListener {
            _state.value = _state.value.copy(discovering = true, error = null, status = "Yakındaki cihazlar aranıyor")
        }.addOnFailureListener(::fail)
    }

    fun send(message: JSONObject) {
        val c = client ?: return
        val bytes = message.toString().toByteArray(StandardCharsets.UTF_8)
        val payload = Payload.fromBytes(bytes)
        peers.keys.forEach { endpointId ->
            c.sendPayload(endpointId, payload).addOnFailureListener(::fail)
        }
    }

    fun setError(message: String) {\n        _state.value = _state.value.copy(error = message)\n    }\n\n    fun stop() {
        val c = client ?: return
        runCatching { c.stopAdvertising() }
        runCatching { c.stopDiscovery() }
        runCatching { c.stopAllEndpoints() }
        peers.clear()
        _state.value = State()
    }

    private fun getClient(context: Context): ConnectionsClient =
        synchronized(clientLock) {
            client ?: Nearby.getConnectionsClient(context.applicationContext).also { client = it }
        }

    private fun publish(error: String? = null) {
        _state.value = _state.value.copy(
            connected = peers.values.sortedBy { it.name },
            error = error,
        )
    }

    private fun fail(error: Exception) {
        _state.value = _state.value.copy(error = error.localizedMessage ?: "Yakındaki cihaz bağlantısı başarısız")
    }
}
