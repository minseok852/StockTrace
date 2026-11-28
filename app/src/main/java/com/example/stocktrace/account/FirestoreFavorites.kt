package com.example.stocktrace.account

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

internal class FirestoreFavorites(private val db: FirebaseFirestore) : FavoriteStore {
    private fun favorites(uid: String) = db.collection("users").document(uid).collection("favorites")

    override fun watch(uid: String, changed: (Set<String>) -> Unit, failed: () -> Unit): () -> Unit {
        val registration = favorites(uid).addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) failed()
            else changed(snapshot.documents.map { it.id }.toSet())
        }
        return registration::remove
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
}
