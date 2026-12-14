package dev.lelonio.square.data

import android.content.Context
import android.os.Build
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * Nearby transport for Flixmode-to-Flixmode playback handoff.
 *
 * This transports playback metadata and control messages, never provider
 * passwords, OAuth tokens, Google cookies, or audio files. The receiving
 * Flixmode instance resolves the media with its own signed-in provider account.
 *
 * Callers must gate start/discover/connect/send on the app's Google/YouTube
 * account session. Nearby Connections itself only proves that a peer is
 * reachable; it is not an identity provider.
 */
object FlixmodeNearby {
    private const val SERVICE_ID = "dev.lelonio.square.nearby"
    private const val PROTOCOL_VERSION = 1

    data class Device(val id: String, val name: String, val connected: Boolean = false)

    data class TrackCommand(
        val action: String,
        val mediaId: String,
        val source: String,
        val title: String,
        val artist: String,
        val artworkUrl: String?,
        val positionMs: Long,
        val playing: Boolean,
    )

    private val _devices = MutableStateFlow<List<Device>>(emptyList())
    val devices = _devices.asStateFlow()

    private val _incoming = MutableSharedFlow<TrackCommand>(extraBufferCapacity = 16)
    val incoming = _incoming.asSharedFlow()

    private var client: ConnectionsClient? = null
    private var localName: String = Build.MODEL.orEmpty().ifBlank { "Flixmode" }
    private val connected = linkedSetOf<String>()

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            if (payload.type != Payload.Type.BYTES) return
            val bytes = payload.asBytes() ?: return
            val command = runCatching {
                val json = JSONObject(bytes.toString(Charsets.UTF_8))
                if (json.optInt("v") != PROTOCOL_VERSION || json.optString("kind") != "playback") {
                    null
                } else {
                    TrackCommand(
                        action = json.optString("action", "play"),
                        mediaId = json.optString("mediaId"),
                        source = json.optString("source"),
                        title = json.optString("title"),
                        artist = json.optString("artist"),
                        artworkUrl = json.optString("artworkUrl").takeIf(String::isNotBlank),
                        positionMs = json.optLong("positionMs").coerceAtLeast(0),
                        playing = json.optBoolean("playing", true),
                    )
                }
            }.getOrNull() ?: return

            if (command.mediaId.isNotBlank() && command.source.isNotBlank()) {
                _incoming.tryEmit(command)
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) = Unit
    }

    private val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            // The user has selected this discovered Flixmode peer. The OS-level
            // Nearby consent dialog is still shown by the platform when needed.
            client?.acceptConnection(endpointId, payloadCallback)
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (result.status.isSuccess) {
                connected += endpointId
                val current = _devices.value.toMutableList()
                val existing = current.indexOfFirst { it.id == endpointId }
                if (existing >= 0) current[existing] = current[existing].copy(connected = true)
                else current += Device(endpointId, endpointId, connected = true)
                _devices.value = current
            } else {
                connected -= endpointId
                _devices.value = _devices.value.filterNot { it.id == endpointId }
            }
        }

        override fun onDisconnected(endpointId: String) {
            connected -= endpointId
            _devices.value = _devices.value.map { if (it.id == endpointId) it.copy(connected = false) else it }
        }
    }

    private val discovery = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            val current = _devices.value.toMutableList()
            val item = Device(endpointId, info.endpointName.ifBlank { "Flixmode" }, endpointId in connected)
            val index = current.indexOfFirst { it.id == endpointId }
            if (index >= 0) current[index] = item else current += item
            _devices.value = current
        }

        override fun onEndpointLost(endpointId: String) {
            if (endpointId !in connected) _devices.value = _devices.value.filterNot { it.id == endpointId }
        }
    }

    /** Starts advertising and discovery only after the local Google session is confirmed. */
    @Synchronized
    fun start(context: Context, googleAccountSignedIn: Boolean) {
        check(googleAccountSignedIn) { "Önce Google hesabınla Flixmode'a giriş yapmalısın." }
        val nearby = client ?: Nearby.getConnectionsClient(context.applicationContext).also { client = it }
        localName = "Flixmode · " + Build.MODEL.orEmpty().ifBlank { "Android" }
        val strategy = Strategy.P2P_CLUSTER
        nearby.startAdvertising(
            localName,
            SERVICE_ID,
            lifecycle,
            AdvertisingOptions.Builder().setStrategy(strategy).build(),
        ).addOnFailureListener { /* surfaced by the device sheet through an empty scan state */ }
        nearby.startDiscovery(
            SERVICE_ID,
            discovery,
            DiscoveryOptions.Builder().setStrategy(strategy).build(),
        ).addOnFailureListener { /* surfaced by the device sheet through an empty scan state */ }
    }

    /** Connects to a device the user explicitly selected. */
    @Synchronized
    fun connect(endpointId: String, googleAccountSignedIn: Boolean) {
        check(googleAccountSignedIn) { "Önce Google hesabınla Flixmode'a giriş yapmalısın." }
        require(endpointId.isNotBlank())
        client?.requestConnection(localName, endpointId, lifecycle)
            ?: error("Yakındaki cihaz taraması başlatılmadı.")
    }

    /** Sends a playback handoff; media is resolved by the receiving device's own account. */
    @Synchronized
    fun send(command: TrackCommand, googleAccountSignedIn: Boolean) {
        check(googleAccountSignedIn) { "Önce Google hesabınla Flixmode'a giriş yapmalısın." }
        require(command.mediaId.isNotBlank() && command.source.isNotBlank())
        val json = JSONObject()
            .put("v", PROTOCOL_VERSION)
            .put("kind", "playback")
            .put("action", command.action)
            .put("mediaId", command.mediaId)
            .put("source", command.source)
            .put("title", command.title)
            .put("artist", command.artist)
            .put("artworkUrl", command.artworkUrl)
            .put("positionMs", command.positionMs.coerceAtLeast(0))
            .put("playing", command.playing)
        val payload = Payload.fromBytes(json.toString().toByteArray(Charsets.UTF_8))
        val peers = connected.toList()
        check(peers.isNotEmpty()) { "Önce bir Flixmode cihazına bağlanmalısın." }
        peers.forEach { client?.sendPayload(it, payload) }
    }

    @Synchronized
    fun stop() {
        client?.stopDiscovery()
        client?.stopAdvertising()
        client?.stopAllEndpoints()
        connected.clear()
        _devices.value = emptyList()
    }
}
