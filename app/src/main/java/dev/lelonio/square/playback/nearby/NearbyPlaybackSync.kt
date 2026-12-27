package dev.lelonio.square.playback.nearby

import android.content.Context
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import android.os.Handler
import android.os.Looper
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
    private val STRATEGY = Strategy.P2P_STAR

    data class Peer(val id: String, val name: String)

    data class State(
        val advertising: Boolean = false,
        val discovering: Boolean = false,
        // The role must survive the discovery/advertising task stopping after a peer connects.
        val isLeader: Boolean = false,
        val connected: List<Peer> = emptyList(),
        val status: String? = null,
        val error: String? = null,
    )

    private val clientLock = Any()
    @Volatile private var client: ConnectionsClient? = null
    @Volatile private var localName: String = "Flixmode"
    private val peers = ConcurrentHashMap<String, Peer>()
    private val pendingPeers = ConcurrentHashMap<String, Peer>()
    private val pendingEndpoints = ConcurrentHashMap.newKeySet<String>()
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var activeMode: String? = null
    @Volatile private var activeContext: Context? = null
    @Volatile private var reconnectGeneration: Int = 0
    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    private val _messages = MutableSharedFlow<JSONObject>(
        replay = 0,
        extraBufferCapacity = 32,
    )
    val messages = _messages.asSharedFlow()

    private val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            pendingPeers[endpointId] = Peer(endpointId, info.endpointName.ifBlank { "Flixmode cihazı" })
            publish()
            val c = client ?: return
            if (!pendingEndpoints.add(endpointId)) return
            c.acceptConnection(endpointId, payloadCallback)
                .addOnFailureListener { failure ->
                    pendingEndpoints.remove(endpointId)
                    pendingPeers.remove(endpointId)
                    peers.remove(endpointId)
                    publish(failure.localizedMessage ?: "Cihaza bağlantı kabul edilemedi")
                    scheduleReconnect()
                }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            pendingEndpoints.remove(endpointId)
            if (result.status.isSuccess) {
                // A requested/accepted connection is not connected until both
                // sides report success. Keep it out of the send list and UI until now.
                val peer = pendingPeers.remove(endpointId)
                    ?: peers[endpointId]
                    ?: Peer(endpointId, "Flixmode cihazı")
                peers[endpointId] = peer
                // Stop discovery/advertising after a stable connection. The
                // established endpoint remains alive and can exchange payloads.
                client?.stopDiscovery()
                client?.stopAdvertising()
                publish()
            } else {
                pendingPeers.remove(endpointId)
                peers.remove(endpointId)
                publish(result.status.statusMessage)
                scheduleReconnect()
            }
        }

        override fun onDisconnected(endpointId: String) {
            peers.remove(endpointId)
            pendingPeers.remove(endpointId)
            pendingEndpoints.remove(endpointId)
            publish()
            scheduleReconnect()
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
        activeMode = "advertise"
        activeContext = context.applicationContext
        reconnectGeneration++
        _state.value = _state.value.copy(isLeader = true, discovering = false, error = null)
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
        activeMode = "discover"
        activeContext = context.applicationContext
        reconnectGeneration++
        _state.value = _state.value.copy(isLeader = false, advertising = false, error = null)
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
        val endpointIds = peers.keys.toList()
        if (endpointIds.isEmpty()) return
        val payload = Payload.fromBytes(bytes)
        c.sendPayload(endpointIds, payload).addOnFailureListener(::fail)
    }

    fun setError(message: String) {
        _state.value = _state.value.copy(error = message)
    }

    fun stop() {
        val c = client
        if (c != null) {
            runCatching { c.stopAdvertising() }
            runCatching { c.stopDiscovery() }
            runCatching { c.stopAllEndpoints() }
        }
        peers.clear()
        pendingPeers.clear()
        pendingEndpoints.clear()
        activeMode = null
        activeContext = null
        reconnectGeneration++
        _state.value = State()
    }

    private fun scheduleReconnect() {
        if (activeMode == null || activeContext == null) return
        val generation = reconnectGeneration
        mainHandler.postDelayed({
            if (generation != reconnectGeneration || peers.isNotEmpty() || pendingPeers.isNotEmpty()) return@postDelayed
            val context = activeContext ?: return@postDelayed
            val mode = activeMode
            // A disconnected nearby endpoint is not a reason to leave the
            // user in a permanently idle state. Re-enter the original role.
            when (mode) {
                "advertise" -> startAdvertising(context, localName)
                "discover" -> startDiscovery(context, localName)
            }
        }, 1_500L)
    }

    private fun getClient(context: Context): ConnectionsClient =
        synchronized(clientLock) {
            client ?: Nearby.getConnectionsClient(context.applicationContext).also { client = it }
        }

    private fun publish(error: String? = null) {
        _state.value = _state.value.copy(
            advertising = peers.isEmpty() && activeMode == "advertise",
            discovering = peers.isEmpty() && activeMode == "discover",
            // Advertising itself stops after pairing, but the leader/follower
            // role remains stable for the whole connected session.
            isLeader = activeMode == "advertise",
            connected = peers.values.sortedBy { it.name },
            status = when {
                peers.isNotEmpty() -> "Cihaza bağlandı"
                pendingPeers.isNotEmpty() -> "Cihaza bağlanıyor"
                else -> "Yakındaki cihaz bağlantısı bekleniyor"
            },
            error = error,
        )
    }

    private fun fail(error: Exception) {
        _state.value = _state.value.copy(error = error.localizedMessage ?: "Yakındaki cihaz bağlantısı başarısız")
    }
}
