package com.example.location

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.data.BabluRepository
import com.example.data.local.LocationRuleEntity
import com.example.model.LocationMode
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingClient
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class GeofenceManager(
    private val context: Context,
    private val repository: BabluRepository
) {
    private val client: GeofencingClient = LocationServices.getGeofencingClient(context)

    private val _syncStatus = MutableStateFlow("Geofences standby")
    val syncStatus: StateFlow<String> = _syncStatus.asStateFlow()

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun geofencePendingIntent(): PendingIntent {
        val intent = Intent(context, BabluGeofenceReceiver::class.java)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(context, 9102, intent, flags)
    }

    suspend fun syncGeofences(rules: List<LocationRuleEntity>): Result<String> {
        if (!hasLocationPermission()) {
            _syncStatus.value = "Needs Fine Location permission"
            return Result.failure(IllegalStateException("ACCESS_FINE_LOCATION permission grant karein."))
        }
        val active = rules.filter { it.radiusMeters >= 30 }
        if (active.isEmpty()) {
            removeAllGeofences()
            _syncStatus.value = "No geofence pins configured"
            return Result.success("No rules to register.")
        }

        val geofences = active.map { rule ->
            Geofence.Builder()
                .setRequestId(rule.id)
                .setCircularRegion(rule.latitude, rule.longitude, rule.radiusMeters.toFloat())
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
                .build()
        }

        val request = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofences(geofences)
            .build()

        return suspendCancellableCoroutine { cont ->
            try {
                client.removeGeofences(geofencePendingIntent()).addOnCompleteListener {
                    try {
                        client.addGeofences(request, geofencePendingIntent())
                            .addOnSuccessListener {
                                val msg = "${geofences.size} geofence(s) synced"
                                _syncStatus.value = msg
                                if (cont.isActive) cont.resume(Result.success(msg))
                            }
                            .addOnFailureListener { e ->
                                val msg = "Geofence sync unavailable: ${e.localizedMessage ?: "Play Services required"}"
                                _syncStatus.value = msg
                                if (cont.isActive) cont.resume(Result.failure(e))
                            }
                    } catch (se: SecurityException) {
                        _syncStatus.value = "Location permission required"
                        if (cont.isActive) cont.resume(Result.failure(se))
                    }
                }
            } catch (se: SecurityException) {
                _syncStatus.value = "Location permission required"
                if (cont.isActive) cont.resume(Result.failure(se))
            }
        }
    }

    fun removeAllGeofences() {
        runCatching { client.removeGeofences(geofencePendingIntent()) }
        _syncStatus.value = "Geofences cleared"
    }

    suspend fun applyRuleActions(rule: LocationRuleEntity, triggerSource: String) {
        val prefs = repository.nameStore.getSnapshot()
        if (prefs.killSwitchActive) return

        val locMode = LocationMode.entries.firstOrNull { it.key == rule.modeKey } ?: LocationMode.CUSTOM
        repository.nameStore.setLocationMode(locMode)

        // Apply DND if granted
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (nm != null && nm.isNotificationPolicyAccessGranted) {
            val targetFilter = if (rule.dndOn) {
                NotificationManager.INTERRUPTION_FILTER_PRIORITY
            } else {
                NotificationManager.INTERRUPTION_FILTER_ALL
            }
            runCatching { nm.setInterruptionFilter(targetFilter) }
        }

        // Apply volume level
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            val maxRing = am.getStreamMaxVolume(AudioManager.STREAM_RING)
            val targetRing = ((rule.volumePercent.coerceIn(0, 100) / 100.0) * maxRing).toInt()
            runCatching { am.setStreamVolume(AudioManager.STREAM_RING, targetRing, 0) }
        }

        repository.recordAudit(
            action = "location_rule_applied",
            target = rule.name,
            details = "$triggerSource: mode=${locMode.label}, dnd=${rule.dndOn}, rejectCalls=${rule.rejectCallsAutoReply}, silenceNotif=${rule.silenceNotifications}",
            status = "success",
            speakerRole = prefs.speakerRole.key,
            speakerName = prefs.speakerName
        )
    }

    suspend fun applyOutsideExit(ruleName: String) {
        val prefs = repository.nameStore.getSnapshot()
        if (prefs.killSwitchActive) return
        repository.nameStore.setLocationMode(LocationMode.OUTSIDE)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (nm != null && nm.isNotificationPolicyAccessGranted) {
            runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) }
        }
        repository.recordAudit(
            action = "geofence_exit",
            target = ruleName,
            details = "Exited $ruleName -> switched to Bahar (outside)",
            status = "success",
            speakerRole = prefs.speakerRole.key,
            speakerName = prefs.speakerName
        )
    }
}
