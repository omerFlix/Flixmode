package dev.lelonio.square.data

import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.security.SecureRandom
import java.security.MessageDigest
import java.util.Base64
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Firestore is the canonical shared list; provider playlists remain user-owned. */
class BlendRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
) {
    companion object {
        const val URI_PREFIX = "flixmode:blend:"
        fun playlistUri(blendId: String): String = URI_PREFIX + blendId
    }

    data class Invite(val blendId: String, val token: String) {
        val deepLink: String get() = "flixmode://blend/$token"
    }
    data class SharedTrack(
        val id: String, val uri: String, val name: String, val artist: String,
        val artworkUrl: String?, val addedBy: String, val addedAt: Long,
        val durationMs: Long = 0L,
    )

    data class HistoryEvent(
        val id: String,
        val action: String,
        val uri: String,
        val name: String,
        val artist: String,
        val durationMs: Long,
        val actorUid: String,
        val createdAt: Long,
    )

    suspend fun ensureIdentity(): String {
        auth.currentUser?.uid?.let { return it }
        return auth.signInAnonymously().awaitResult().user?.uid
            ?: error("Flixmode kimliği oluşturulamadı.")
    }

    /** Creates a shared Blend and a cryptographically random, single-use invite. */
    suspend fun create(displayName: String, avatarUrl: String? = null): Invite {
        val uid = ensureIdentity()
        val blendRef = db.collection("blends").document()
        val token = newToken()
        val inviteRef = db.collection("blendInvites").document(token)
        val batch = db.batch()
        batch.set(blendRef, mapOf(
            "name" to "Flixmode Blend", "ownerUid" to uid,
            "memberUids" to listOf(uid),
            "members" to listOf(mapOf("uid" to uid, "displayName" to displayName.take(80), "avatarUrl" to avatarUrl)),
            "createdAt" to FieldValue.serverTimestamp(),
        ))
        batch.set(inviteRef, mapOf(
            "blendId" to blendRef.id, "ownerUid" to uid,
            "acceptedBy" to null, "createdAt" to FieldValue.serverTimestamp(),
        ))
        batch.set(db.collection("users").document(uid).collection("blends").document(blendRef.id), mapOf(
            "blendId" to blendRef.id,
            "name" to "Flixmode Blend",
            "createdAt" to FieldValue.serverTimestamp(),
        ))
        batch.commit().awaitResult()
        return Invite(blendRef.id, token)
    }

    /** Adds the accepting account to the shared member list in the same transaction as consuming the invite. */
    suspend fun accept(deepLinkOrToken: String, displayName: String, avatarUrl: String? = null): String {
        val uid = ensureIdentity()
        val token = deepLinkOrToken.substringAfterLast('/').trim()
        require(token.matches(Regex("[A-Za-z0-9_-]{32}"))) { "Blend davet bağlantısı geçersiz." }
        val inviteRef = db.collection("blendInvites").document(token)
        val invite = inviteRef.get().awaitResult()
        require(invite.exists()) { "Blend daveti bulunamadı veya daha önce kullanıldı." }
        val blendId = invite.getString("blendId") ?: error("Davet kaydı bozuk.")
        val blendRef = db.collection("blends").document(blendId)
        val existingBlend = blendRef.get().awaitResult()
        check(existingBlend.exists()) {
            "Bu davetin bağlı olduğu Blend artık mevcut değil. Blend sahibi yeni bir davet bağlantısı oluşturmalı."
        }
        val acceptedBy = invite.getString("acceptedBy")
        if (acceptedBy == uid) {
            // A previous acceptance may have succeeded even if the client lost
            // its response. Treat retrying the same invite as a successful no-op.
            db.collection("users").document(uid).collection("blends").document(blendId)
                .set(mapOf(
                    "blendId" to blendId,
                    "name" to (existingBlend.getString("name") ?: "Flixmode Blend"),
                    "createdAt" to FieldValue.serverTimestamp(),
                ), SetOptions.merge()).awaitResult()
            return blendId
        }
        check(acceptedBy == null) { "Bu Blend daveti daha önce başka biri tarafından kullanılmış." }
        val joinRef = blendRef.collection("joinRequests").document(uid)
        val joinSnapshot = joinRef.get().awaitResult()
        if (!joinSnapshot.exists()) {
            joinRef.set(mapOf("uid" to uid, "blendId" to blendId, "token" to token)).awaitResult()
        }
        return db.runTransaction { tx ->
            val currentInvite = tx.get(inviteRef)
            val currentBlend = tx.get(blendRef)
            check(currentInvite.exists() && currentInvite.get("acceptedBy") == null) {
                "Bu Blend daveti daha önce kullanılmış."
            }
            check(currentBlend.exists()) {
                "Bu davetin bağlı olduğu Blend artık mevcut değil. Blend sahibi yeni bir davet bağlantısı oluşturmalı."
            }
            val members = (currentBlend.get("members") as? List<*>)
                ?.filterIsInstance<Map<String, Any?>>()?.toMutableList() ?: mutableListOf()
            if (members.none { it["uid"] == uid }) {
                members += mapOf("uid" to uid, "displayName" to displayName.take(80), "avatarUrl" to avatarUrl)
            }
            tx.update(blendRef, mapOf("memberUids" to FieldValue.arrayUnion(uid), "members" to members))
            tx.update(inviteRef, "acceptedBy", uid)
            tx.set(db.collection("users").document(uid).collection("blends").document(blendId), mapOf(
                "blendId" to blendId,
                "name" to (currentBlend.getString("name") ?: "Flixmode Blend"),
                "createdAt" to FieldValue.serverTimestamp(),
            ))
            blendId
        }.awaitResult()
    }

    fun isCurrentUserOwner(ownerUid: String?): Boolean =
        !ownerUid.isNullOrBlank() && auth.currentUser?.uid == ownerUid

    /** Deletes the shared Blend for everyone. Either member may perform this operation. */
    suspend fun deleteBlendForEveryone(blendId: String) {
        val uid = ensureIdentity()
        val blendRef = db.collection("blends").document(blendId)
        val snapshot = blendRef.get().awaitResult()
        check(snapshot.exists()) { "Bu Blend zaten silinmiş." }
        val members = snapshot.get("memberUids") as? List<*>
        check(members?.contains(uid) == true) {
            "Bu Blend'i yalnızca üyeleri silebilir."
        }
        val memberUids = (members ?: emptyList<Any>())
            .filterIsInstance<String>()
            .filter(String::isNotBlank)
            .distinct()
        check(uid in memberUids) { "Bu Blend'in üye listesi geçersiz." }

        // Firestore does not cascade deletes into subcollections. Remove the
        // shared tracks and every member's library shortcut before deleting
        // the parent document, otherwise the other member keeps a dead tile.
        // Firestore does not cascade deletes into subcollections. Remove the
        // recorded Blend history as well as the live track list.
        for (collection in listOf("tracks", "history")) {
            val documents = blendRef.collection(collection).get().awaitResult().documents
            documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().awaitResult()
            }
        }

        memberUids.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { memberUid ->
                batch.delete(
                    db.collection("users").document(memberUid)
                        .collection("blends").document(blendId),
                )
            }
            batch.commit().awaitResult()
        }

        blendRef.delete().awaitResult()
    }

    /** Updates the shared playlist cover using artwork already present in the Blend. */
    suspend fun updateCover(blendId: String, artworkUrl: String?) {
        val uid = ensureIdentity()
        val blendRef = db.collection("blends").document(blendId)
        val snapshot = blendRef.get().awaitResult()
        check(snapshot.exists()) { "Bu Blend artık mevcut değil." }
        check((snapshot.get("memberUids") as? List<*>)?.contains(uid) == true) {
            "Bu Blend'in kapağını yalnızca üyeleri değiştirebilir."
        }
        blendRef.update("coverUrl", artworkUrl).awaitResult()
    }

    suspend fun removeMyBlendReference(blendId: String) {
        val uid = ensureIdentity()
        db.collection("users").document(uid).collection("blends")
            .document(blendId).delete().awaitResult()
    }

    suspend fun addTrack(blendId: String, track: CatalogTrack): String {
        val uid = ensureIdentity()
        val id = trackDocumentId(track.uri)
        val blendRef = db.collection("blends").document(blendId)
        val trackRef = blendRef.collection("tracks").document(id)
        val historyRef = blendRef.collection("history").document()

        // The live list stays de-duplicated. Only a new entry produces a
        // history event, so tapping an existing song again cannot inflate stats.
        db.runTransaction { transaction ->
            val existing = transaction.get(trackRef)
            if (existing.exists()) {
                transaction.update(trackRef, mapOf(
                    "name" to track.name,
                    "artist" to track.artist,
                    "artworkUrl" to track.artworkUrl,
                    "durationMs" to track.durationMs,
                ))
            } else {
                transaction.set(trackRef, mapOf(
                    "uri" to track.uri, "name" to track.name, "artist" to track.artist,
                    "artworkUrl" to track.artworkUrl, "durationMs" to track.durationMs,
                    "addedBy" to uid, "addedAt" to FieldValue.serverTimestamp(),
                ))
                transaction.set(historyRef, historyData(
                    "added", track.uri, track.name, track.artist,
                    track.artworkUrl, track.durationMs, uid,
                ))
            }
            id
        }.awaitResult()
        return id
    }

    suspend fun removeTrack(blendId: String, trackUri: String) {
        val uid = ensureIdentity()
        val id = trackDocumentId(trackUri)
        val blendRef = db.collection("blends").document(blendId)
        val trackRef = blendRef.collection("tracks").document(id)
        val historyRef = blendRef.collection("history").document()

        // The removal and its history record commit together.
        db.runTransaction { transaction ->
            val existing = transaction.get(trackRef)
            if (existing.exists()) {
                transaction.delete(trackRef)
                transaction.set(historyRef, historyData(
                    "removed",
                    trackUri,
                    existing.getString("name").orEmpty(),
                    existing.getString("artist").orEmpty(),
                    existing.getString("artworkUrl"),
                    existing.getLong("durationMs") ?: 0L,
                    uid,
                ))
            }
            true
        }.awaitResult()
    }

    /** Backfills durations for Blend entries created before duration metadata existed. */
    suspend fun updateTrackDurations(blendId: String, durations: Map<String, Long>) {
        ensureIdentity()
        val blendRef = db.collection("blends").document(blendId)
        durations.filterValues { it > 0L }.entries.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { (uri, durationMs) ->
                batch.update(
                    blendRef.collection("tracks").document(trackDocumentId(uri)),
                    "durationMs",
                    durationMs,
                )
            }
            batch.commit().awaitResult()
        }
    }

    private fun historyData(
        action: String,
        uri: String,
        name: String,
        artist: String,
        artworkUrl: String?,
        durationMs: Long,
        actorUid: String,
    ): Map<String, Any?> = mapOf(
        "action" to action,
        "uri" to uri,
        "name" to name,
        "artist" to artist,
        "artworkUrl" to artworkUrl,
        "durationMs" to durationMs.coerceAtLeast(0L),
        "actorUid" to actorUid,
        "createdAt" to FieldValue.serverTimestamp(),
    )

    fun observeHistory(
        blendId: String,
        year: Int,
        onChange: (List<HistoryEvent>) -> Unit,
        onError: (Exception) -> Unit = {},
    ): ListenerRegistration {
        fun boundary(value: Int): com.google.firebase.Timestamp {
            val calendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
            calendar.clear()
            calendar.set(java.util.Calendar.YEAR, value)
            calendar.set(java.util.Calendar.MONTH, java.util.Calendar.JANUARY)
            calendar.set(java.util.Calendar.DAY_OF_MONTH, 1)
            return com.google.firebase.Timestamp(calendar.time)
        }
        return db.collection("blends").document(blendId).collection("history")
            .whereGreaterThanOrEqualTo("createdAt", boundary(year))
            .whereLessThan("createdAt", boundary(year + 1))
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(error)
                    return@addSnapshotListener
                }
                onChange(snapshot?.documents.orEmpty().mapNotNull { doc ->
                    val at = doc.getTimestamp("createdAt")?.toDate()?.time ?: return@mapNotNull null
                    HistoryEvent(
                        id = doc.id,
                        action = doc.getString("action").orEmpty(),
                        uri = doc.getString("uri").orEmpty(),
                        name = doc.getString("name").orEmpty(),
                        artist = doc.getString("artist").orEmpty(),
                        durationMs = doc.getLong("durationMs") ?: 0L,
                        actorUid = doc.getString("actorUid").orEmpty(),
                        createdAt = at,
                    )
                })
            }
    }

    private fun trackDocumentId(uri: String): String =
        MessageDigest.getInstance("SHA-256").digest(uri.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }


    suspend fun observeMyBlends(
        onChange: (List<Pair<String, String>>) -> Unit,
        onError: (Exception) -> Unit = {},
    ): ListenerRegistration {
        val uid = ensureIdentity()
        return db.collection("users").document(uid).collection("blends")
            .addSnapshotListener { snapshot, error ->
                if (error != null) { onError(error); return@addSnapshotListener }
                onChange(snapshot?.documents.orEmpty().mapNotNull { doc ->
                    val id = doc.getString("blendId") ?: return@mapNotNull null
                    id to (doc.getString("name") ?: "Flixmode Blend")
                })
            }
    }

    fun observeTracks(
        blendId: String,
        onChange: (List<SharedTrack>) -> Unit,
        onError: (Exception) -> Unit = {},
    ): ListenerRegistration = db.collection("blends").document(blendId).collection("tracks")
        .orderBy("addedAt", Query.Direction.ASCENDING)
        .addSnapshotListener { snapshot, error ->
            if (error != null) { onError(error); return@addSnapshotListener }
            onChange(snapshot?.documents.orEmpty().mapNotNull { doc ->
                val uri = doc.getString("uri") ?: return@mapNotNull null
                SharedTrack(
                    id = doc.id, uri = uri, name = doc.getString("name").orEmpty(),
                    artist = doc.getString("artist").orEmpty(), artworkUrl = doc.getString("artworkUrl"),
                    addedBy = doc.getString("addedBy").orEmpty(),
                    addedAt = doc.getTimestamp("addedAt")?.toDate()?.time ?: 0L,
                    durationMs = doc.getLong("durationMs") ?: 0L,
                )
            }.distinctBy { it.uri })
        }

    fun observeBlend(
        blendId: String,
        onChange: (Map<String, Any>?) -> Unit,
        onError: (Exception) -> Unit = {},
    ): ListenerRegistration = db.collection("blends").document(blendId).addSnapshotListener { snapshot, error ->
        if (error != null) onError(error)
        else onChange(snapshot?.takeIf { it.exists() }?.data)
    }

    private fun newToken(): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(24).also { SecureRandom().nextBytes(it) })
}

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
        if (!continuation.isActive) return@addOnCompleteListener
        if (task.isSuccessful) {
            @Suppress("UNCHECKED_CAST")
            continuation.resume(task.result as T)
        } else {
            continuation.resumeWithException(task.exception ?: IllegalStateException("Firebase işlemi başarısız."))
        }
    }
}
