package com.example.location

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.BabluApplication
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BabluGeofenceReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return

        val transition = event.geofenceTransition
        if (transition != Geofence.GEOFENCE_TRANSITION_ENTER &&
            transition != Geofence.GEOFENCE_TRANSITION_EXIT
        ) {
            return
        }

        val app = context.applicationContext as? BabluApplication ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = app.repository.nameStore.getSnapshot()
                if (prefs.killSwitchActive) return@launch

                val rules = app.repository.observeRules().first()
                val triggeredIds = event.triggeringGeofences?.map { it.requestId }.orEmpty()
                if (triggeredIds.isEmpty()) return@launch

                if (transition == Geofence.GEOFENCE_TRANSITION_ENTER) {
                    val matched = rules.firstOrNull { it.id in triggeredIds } ?: return@launch
                    rules.forEach { r ->
                        val shouldBeActive = r.id == matched.id
                        if (r.isActive != shouldBeActive) {
                            app.repository.upsertRule(r.copy(isActive = shouldBeActive))
                        }
                    }
                    app.geofenceManager.applyRuleActions(matched, "Geofence ENTER")
                } else {
                    val matched = rules.firstOrNull { it.id in triggeredIds } ?: return@launch
                    if (matched.isActive) {
                        app.repository.upsertRule(matched.copy(isActive = false))
                        app.geofenceManager.applyOutsideExit(matched.name)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
