package com.example.fieldapp.geo

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.fieldapp.MainActivity
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent

class GeofenceBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return
        if (event.geofenceTransition != Geofence.GEOFENCE_TRANSITION_ENTER) return

        val ids = event.triggeringGeofences?.map { it.requestId }.orEmpty()
        if (ids.isEmpty()) return
        notify(context, ids)
    }

    private fun siteNames(context: Context, ids: List<String>): List<String> {
        val raw = context.getSharedPreferences(GeofenceHelper.PREFS_NAMES, Context.MODE_PRIVATE)
            .getString(GeofenceHelper.KEY_NAMES, null) ?: return emptyList()
        val json = org.json.JSONObject(raw)
        return ids.mapNotNull { id -> json.optString(id).ifEmpty { null } }
    }

    private fun notify(context: Context, appareilIds: List<String>) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Proximité appareils", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val noms = siteNames(context, appareilIds)
        val texte = if (appareilIds.size == 1) {
            val nom = noms.firstOrNull() ?: "Un appareil"
            "$nom est à proximité — levée de réserves à faire"
        } else {
            val liste = noms.take(3).joinToString(", ").ifEmpty { "${appareilIds.size} appareils" }
            "$liste et ${appareilIds.size - noms.take(3).size} autre(s) à proximité — levées de réserves à faire"
        }
        val openIntent = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_map)
            .setContentTitle("Levés de réserves à proximité")
            .setContentText(texte)
            .setStyle(NotificationCompat.BigTextStyle().bigText(texte))
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL_ID = "geofence_alerts"
        const val NOTIFICATION_ID = 1001
    }
}
