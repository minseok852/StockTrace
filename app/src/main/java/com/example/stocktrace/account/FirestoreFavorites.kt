package com.example.stocktrace.account

import android.os.Handler
import android.os.Looper
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges

internal class FirestoreFavorites(private val db: FirebaseFirestore) : FavoriteStore {
    private fun favorites(uid: String) = db.collection("users").document(uid).collection("favorites")

    override fun watch(uid: String, changed: (Set<String>, Boolean) -> Unit, failed: (Boolean) -> Unit): () -> Unit {
        // Firestore can keep retrying a missing or unreachable database after delivering its cache.
        val handler = Handler(Looper.getMainLooper())
        val deadline = Runnable { failed(true) }
        var waitingForServer = true
        handler.postDelayed(deadline, SERVER_WAIT_MS)
        val registration = favorites(uid).addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null || snapshot == null) {
                handler.removeCallbacks(deadline)
                failed(false)
                return@addSnapshotListener
            }
            val confirmed = !snapshot.metadata.isFromCache && !snapshot.metadata.hasPendingWrites()
            if (confirmed) handler.removeCallbacks(deadline)
            else if (!waitingForServer) handler.postDelayed(deadline, SERVER_WAIT_MS)
            waitingForServer = !confirmed
            changed(snapshot.documents.map { it.id }.toSet(), confirmed)
        }
        return {
            registration.remove()
            handler.removeCallbacks(deadline)
        }
    }

    override fun save(uid: String, code: String, present: Boolean, done: (Boolean) -> Unit) {
        val document = favorites(uid).document(code)
        db.runTransaction { transaction ->
            val exists = transaction.get(document).exists()
            if (present && !exists) {
                transaction.set(document, mapOf("stockCode" to code, "createdAt" to FieldValue.serverTimestamp()))
            } else if (!present && exists) {
                transaction.delete(document)
            }
            Unit
        }.addOnCompleteListener { done(it.isSuccessful) }
    }

    private companion object {
        const val SERVER_WAIT_MS = 15_000L
    }
}
