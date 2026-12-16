package com.example.calls

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.example.BabluApplication
import com.example.model.LocationMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BabluCallScreeningService : CallScreeningService() {

    private val scope = CoroutineScope(Dispatchers.IO)

    companion object {
        fun isCallScreeningRoleHeld(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rm = context.getSystemService(RoleManager::class.java) ?: return false
                return rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
            }
            return false
        }

        fun createRequestRoleIntent(context: Context): Intent? {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rm = context.getSystemService(RoleManager::class.java) ?: return null
                if (rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                    return rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
                }
            }
            return null
        }
    }

    override fun onScreenCall(callDetails: Call.Details) {
        val app = applicationContext as? BabluApplication
        if (app == null) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val incomingNumber = callDetails.handle?.schemeSpecificPart.orEmpty()

        scope.launch {
            val prefs = app.repository.nameStore.getSnapshot()
            if (prefs.killSwitchActive) {
                respondToCall(callDetails, CallResponse.Builder().build())
                return@launch
            }

            val activeRules = app.repository.database.locationRuleDao().getActiveRules()
            val shouldReject = prefs.locationMode == LocationMode.MASJID ||
                activeRules.any { it.rejectCallsAutoReply }
            val silenceNotif = prefs.locationMode == LocationMode.MASJID ||
                activeRules.any { it.silenceNotifications }

            if (!shouldReject) {
                respondToCall(callDetails, CallResponse.Builder().build())
                return@launch
            }

            val response = CallResponse.Builder()
                .setDisallowCall(true)
                .setRejectCall(true)
                .setSkipCallLog(false)
                .setSkipNotification(silenceNotif)
                .build()
            respondToCall(callDetails, response)

            val autoReplyMsg =
                "Abhi ${prefs.ownerName} busy hain / namaz padh rahe hain. Baad mein baat karenge."
            val smsSent = sendAutoReplySms(incomingNumber, autoReplyMsg)

            app.repository.recordAudit(
                action = "call_screen_reject",
                target = incomingNumber.ifBlank { "Private/Unknown" },
                details = if (smsSent) "Rejected & auto-SMS sent: $autoReplyMsg" else "Rejected call (auto-SMS skipped: no SEND_SMS or invalid number)",
                status = "success",
                speakerRole = prefs.speakerRole.key,
                speakerName = prefs.speakerName
            )
        }
    }

    private fun sendAutoReplySms(number: String, text: String): Boolean {
        if (number.length < 6) return false
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        return runCatching {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            smsManager.sendTextMessage(number, null, text, null, null)
            true
        }.getOrDefault(false)
    }
}
