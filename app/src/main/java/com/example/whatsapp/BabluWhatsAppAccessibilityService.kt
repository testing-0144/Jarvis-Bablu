package com.example.whatsapp

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.BabluApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object WhatsAppAccessibilityBridge {
    @Volatile
    private var armedRecipient: String? = null

    @Volatile
    private var armedExpiresAtMs: Long = 0L

    fun armAutoSend(recipient: String) {
        armedRecipient = recipient
        armedExpiresAtMs = System.currentTimeMillis() + 30_000L
    }

    fun disarm() {
        armedRecipient = null
        armedExpiresAtMs = 0L
    }

    fun isArmed(): Boolean {
        if (armedRecipient == null) return false
        if (System.currentTimeMillis() > armedExpiresAtMs) {
            disarm()
            return false
        }
        return true
    }

    fun consumeArmedRecipient(): String? {
        if (!isArmed()) return null
        val r = armedRecipient
        disarm()
        return r
    }

    fun isServiceEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val colonSplitter = TextUtils.SimpleStringSplitter(':')
        colonSplitter.setString(enabled)
        val expected = "${context.packageName}/${BabluWhatsAppAccessibilityService::class.java.name}"
        val shortExpected = "${context.packageName}/.whatsapp.BabluWhatsAppAccessibilityService"
        while (colonSplitter.hasNext()) {
            val comp = colonSplitter.next()
            if (comp.equals(expected, ignoreCase = true) || comp.equals(shortExpected, ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    fun openAccessibilitySettingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
}

class BabluWhatsAppAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(Dispatchers.IO)

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !WhatsAppAccessibilityBridge.isArmed()) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg != "com.whatsapp") return

        val app = applicationContext as? BabluApplication ?: return
        val root = rootInActiveWindow ?: return

        val sendNodes = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/send")
            .ifEmpty { root.findAccessibilityNodeInfosByText("Send") }

        val clickableSend = sendNodes.firstOrNull { node ->
            node.isClickable && node.isEnabled
        } ?: return

        val recipient = WhatsAppAccessibilityBridge.consumeArmedRecipient() ?: return
        val clicked = clickableSend.performAction(AccessibilityNodeInfo.ACTION_CLICK)

        scope.launch {
            val prefs = app.repository.nameStore.getSnapshot()
            app.repository.recordAudit(
                action = "whatsapp_accessibility_send",
                target = recipient,
                details = if (clicked) "Dispatched via Accessibility Send button" else "Could not click Send button",
                status = if (clicked) "success" else "failed",
                speakerRole = prefs.speakerRole.key,
                speakerName = prefs.speakerName
            )
        }
    }

    override fun onInterrupt() {
        WhatsAppAccessibilityBridge.disarm()
    }
}
