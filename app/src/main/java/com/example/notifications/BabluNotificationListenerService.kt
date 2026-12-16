package com.example.notifications

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.example.BabluApplication
import com.example.model.LocationMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CapturedNotification(
    val key: String,
    val appName: String,
    val title: String,
    val snippet: String,
    val timestamp: Long,
    val silencedByRule: Boolean
)

class BabluNotificationListenerService : NotificationListenerService() {

    private val scope = CoroutineScope(Dispatchers.IO)

    companion object {
        private const val MAX_BUFFER = 40

        private val _recentNotifications = MutableStateFlow<List<CapturedNotification>>(emptyList())
        val recentNotifications: StateFlow<List<CapturedNotification>> = _recentNotifications.asStateFlow()

        fun isEnabled(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        fun openSettingsIntent(): Intent =
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

        fun buildSummaryText(limit: Int = 6): String {
            val items = _recentNotifications.value.take(limit)
            if (items.isEmpty()) return "Abhi koi unread notification summary nahi hai."
            return items.joinToString("\n") { n ->
                "• ${n.appName}: ${n.title}${if (n.snippet.isNotBlank()) " — ${n.snippet}" else ""}"
            }
        }

        fun clearBuffer() {
            _recentNotifications.value = emptyList()
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.packageName == packageName || sbn.isOngoing) return

        val extras = sbn.notification?.extras ?: return
        val category = sbn.notification.category
        if (category == Notification.CATEGORY_CALL || category == Notification.CATEGORY_ALARM) {
            return
        }

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val appLabel = runCatching {
            val ai = packageManager.getApplicationInfo(sbn.packageName, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(sbn.packageName.substringAfterLast('.'))

        val app = applicationContext as? BabluApplication ?: return
        scope.launch {
            val prefs = app.repository.nameStore.getSnapshot()
            val activeRules = app.repository.database.locationRuleDao().getActiveRules()
            val shouldSilence = !prefs.killSwitchActive && (
                prefs.locationMode == LocationMode.MASJID ||
                    activeRules.any { it.silenceNotifications }
                )

            if (shouldSilence && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { snoozeNotification(sbn.key, 30L * 60L * 1000L) }
            }

            val item = CapturedNotification(
                key = sbn.key,
                appName = appLabel,
                title = title.ifBlank { appLabel },
                snippet = text.take(120),
                timestamp = sbn.postTime,
                silencedByRule = shouldSilence
            )

            val updated = (listOf(item) + _recentNotifications.value.filterNot { it.key == item.key })
                .take(MAX_BUFFER)
            _recentNotifications.value = updated
        }
    }
}
