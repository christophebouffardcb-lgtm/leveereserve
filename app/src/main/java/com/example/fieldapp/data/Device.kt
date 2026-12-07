package com.example.fieldapp.data

import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude

enum class ReserveStatus(val label: String) {
    A_FAIRE("À faire"),
    FAIT("Fait"),
    NON_FAIT("Non fait"),
    DEVIS("Devis");

    companion object {
        fun fromString(value: String?): ReserveStatus = when (value) {
            "FAIT" -> FAIT
            "NON_FAIT" -> NON_FAIT
            "DEVIS" -> DEVIS
            else -> A_FAIRE
        }
    }
}

data class Appareil(
    @DocumentId val id: String = "",
    val nom: String = "",
    val adresse: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val statut: String = "A_FAIRE",
    val technicien: String = "",
    val indexCompteur: String = "",
    val dateLeve: String = "",
    val commentaire: String = ""
) {
    @get:Exclude
    val reserveStatus: ReserveStatus get() = ReserveStatus.fromString(statut)

    fun toMap(): Map<String, Any?> = mapOf(
        "nom" to nom,
        "adresse" to adresse,
        "latitude" to latitude,
        "longitude" to longitude,
        "statut" to statut,
        "technicien" to technicien,
        "indexCompteur" to indexCompteur,
        "dateLeve" to dateLeve,
        "commentaire" to commentaire
    )
}
