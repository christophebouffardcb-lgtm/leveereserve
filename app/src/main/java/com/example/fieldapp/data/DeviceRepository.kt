package com.example.fieldapp.data

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.ktx.toObjects
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class DeviceRepository(private val db: FirebaseFirestore = FirebaseFirestore.getInstance()) {

    fun observeAppareils(): Flow<List<Appareil>> = callbackFlow {
        val registration = db.collection(COLLECTION)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val list = snapshot?.toObjects<Appareil>().orEmpty()
                trySend(list.sortedBy { it.nom })
            }
        awaitClose { registration.remove() }
    }

    suspend fun updateStatut(id: String, statut: ReserveStatus, technicien: String, index: String, commentaire: String) {
        val updates = mapOf(
            "statut" to statut.name,
            "technicien" to technicien,
            "indexCompteur" to index,
            "dateLeve" to java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date()),
            "commentaire" to commentaire
        )
        db.collection(COLLECTION).document(id).update(updates).await()
    }

    suspend fun upsert(appareil: Appareil) {
        val doc = if (appareil.id.isNotEmpty()) {
            db.collection(COLLECTION).document(appareil.id)
        } else {
            db.collection(COLLECTION).document()
        }
        doc.set(appareil.copy(id = doc.id).toMap(), SetOptions.merge()).await()
    }

    companion object {
        const val COLLECTION = "appareils"
    }
}
