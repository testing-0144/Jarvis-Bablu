package com.example.schedule

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.BabluApplication
import com.example.MainActivity
import com.example.R
import com.example.brain.OfflineMiniModel
import com.example.data.local.ChatMessageEntity
import com.example.model.AssistantMode
import com.example.model.LocationMode
import com.example.notifications.BabluNotificationListenerService
import kotlinx.coroutines.flow.first
import java.util.Calendar
import java.util.concurrent.TimeUnit

object BriefingScheduler {
    private const val PERIODIC_WORK_NAME = "bablu_morning_briefing_daily"

    fun scheduleDailyBriefing(context: Context, hour: Int, minute: Int, enabled: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(PERIODIC_WORK_NAME)
            return
        }
        val now = Calendar.getInstance()
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            if (before(now)) add(Calendar.DAY_OF_YEAR, 1)
        }
        val initialDelayMs = (next.timeInMillis - now.timeInMillis).coerceAtLeast(60_000L)

        val request = PeriodicWorkRequestBuilder<MorningBriefingWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS)
            .build()

        wm.enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun triggerImmediateBriefing(context: Context) {
        val req = OneTimeWorkRequestBuilder<MorningBriefingWorker>().build()
        WorkManager.getInstance(context).enqueue(req)
    }
}

class MorningBriefingWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val BRIEFING_CHANNEL_ID = "bablu_morning_briefing_channel"
        const val BRIEFING_NOTIF_ID = 4208
    }

    override suspend fun doWork(): Result {
        val app = applicationContext as? BabluApplication ?: return Result.success()
        val prefs = app.repository.nameStore.getSnapshot()
        if (prefs.killSwitchActive) return Result.success()

        val monthlyUsed = app.repository.observeMonthlyTokens().first()
        val remaining = (prefs.monthlyTokenLimit - monthlyUsed).coerceAtLeast(0L)
        val notifCount = BabluNotificationListenerService.recentNotifications.value.size
        val enabledTasks = app.repository.observeScheduledTasks().first()
            .filter { it.enabled }
            .map { "${it.title} (${String.format("%02d:%02d", it.hour, it.minute)})" }

        val briefingText = OfflineMiniModel.synthesizeOfflineBriefing(
            assistantName = prefs.assistantName,
            ownerName = prefs.ownerName,
            locationLabel = prefs.locationMode.label,
            tokensRemaining = remaining,
            notifCount = notifCount,
            tasksDue = enabledTasks
        )

        app.repository.insertMessage(
            ChatMessageEntity(
                role = "assistant",
                content = briefingText,
                providerUsed = "Morning Briefing"
            )
        )
        app.repository.recordAudit(
            action = "morning_briefing",
            target = prefs.ownerName,
            details = briefingText,
            status = "success",
            speakerRole = prefs.speakerRole.key,
            speakerName = prefs.speakerName
        )

        postNotification(prefs.assistantName, briefingText)

        if (prefs.activeMode != AssistantMode.SILENT && prefs.locationMode != LocationMode.MASJID) {
            app.ttsManager.speak(briefingText)
        }
        return Result.success()
    }

    private fun postNotification(assistantName: String, body: String) {
        val nm = applicationContext.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                BRIEFING_CHANNEL_ID,
                "Morning Briefing & Tasks",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            nm.createNotificationChannel(ch)
        }
        val openIntent = PendingIntent.getActivity(
            applicationContext,
            12,
            Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(applicationContext, BRIEFING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("$assistantName Morning Briefing")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(BRIEFING_NOTIF_ID, notif) }
    }
}
