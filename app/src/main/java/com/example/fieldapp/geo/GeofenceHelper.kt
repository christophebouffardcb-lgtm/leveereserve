package com.example.fieldapp.geo

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.content.edit
import com.example.fieldapp.data.Appareil
import com.example.fieldapp.data.ReserveStatus
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingClient
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices

class GeofenceHelper(private val context: Context) {

    private val client: GeofencingClient = LocationServices.getGeofencingClient(context)

    private val pendingIntent: PendingIntent by lazy {
        val intent = Intent(context, GeofenceBroadcastReceiver::class.java).apply {
            action = ACTION_GEOFENCE
        }
        PendingIntent.getBroadcast(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun refreshGeofences(appareils: List<Appareil>, radiusMeters: Float = DEFAULT_RADIUS) {
        persistNames(appareils)
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Permission localisation manquante, geofences non mises à jour")
            return
        }
        client.removeAllGeofences(pendingIntent).addOnCompleteListener {
            val geofences = appareils
                .filter { it.reserveStatus != ReserveStatus.FAIT }
                .map { appareil ->
                    Geofence.Builder()
                        .setRequestId(appareil.id)
                        .setCircularRegion(appareil.latitude, appareil.longitude, radiusMeters)
                        .setExpirationDuration(Geofence.NEVER_EXPIRE)
                        .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
                        .build()
                }
            if (geofences.isEmpty()) return@addOnCompleteListener
            val request = GeofencingRequest.Builder()
                .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
                .addGeofences(geofences)
                .build()
            client.addGeofences(request, pendingIntent)
                .addOnSuccessListener { Log.d(TAG, "${geofences.size} geofences enregistrées") }
                .addOnFailureListener { e -> Log.e(TAG, "Échec ajout geofences", e) }
        }
    }

    fun clear() {
        client.removeAllGeofences(pendingIntent)
    }

    private fun persistNames(appareils: List<Appareil>) {
        val json = org.json.JSONObject()
        appareils.forEach { json.put(it.id, it.nom) }
        context.getSharedPreferences(PREFS_NAMES, Context.MODE_PRIVATE)
            .edit { putString(KEY_NAMES, json.toString()) }
    }

    companion object {
        const val ACTION_GEOFENCE = "com.example.fieldapp.ACTION_GEOFENCE"
        const val DEFAULT_RADIUS = 200f
        const val PREFS_NAMES = "geofence_names"
        const val KEY_NAMES = "noms"
        private const val TAG = "GeofenceHelper"
    }
}
