package com.example.tools

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.example.data.BabluRepository
import com.example.data.local.AssistantPreferences
import com.example.files.SafFileAssistant
import com.example.location.GeofenceManager
import com.example.model.LocationMode
import com.example.model.SpeakerRole
import com.example.model.ToolName
import com.example.model.ToolPermissionMode
import com.example.notifications.BabluNotificationListenerService
import com.example.whatsapp.WhatsAppAccessibilityBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.net.URLEncoder

data class ToolExecutionResult(
    val success: Boolean,
    val message: String,
    val needsConfirmation: Boolean = false
)

class PhoneToolExecutor(
    private val context: Context,
    private val repository: BabluRepository,
    private val geofenceManager: GeofenceManager,
    private val safFileAssistant: SafFileAssistant
) {
    fun checkPermissionPolicy(tool: ToolName, prefs: AssistantPreferences): ToolExecutionResult? {
        if (prefs.killSwitchActive) {
            return ToolExecutionResult(false, "Automation paused hai kyunki Kill Switch ON hai.")
        }
        if (prefs.speakerRole == SpeakerRole.GUEST) {
            return ToolExecutionResult(false, "Guest role ko phone tools ki permission nahi hai.")
        }
        if (prefs.speakerRole == SpeakerRole.FAMILY) {
            val allowedForFamily = setOf(ToolName.CALL_CONTACT, ToolName.GET_LOCATION_MODE)
            if (tool !in allowedForFamily) {
                return ToolExecutionResult(false, "Is action ke liye Owner ki permission zaroori hai.")
            }
        }
        if (prefs.locationMode == LocationMode.MASJID && tool == ToolName.CALL_CONTACT && prefs.speakerRole != SpeakerRole.OWNER) {
            return ToolExecutionResult(false, "Masjid mode active hai — calls paused hain.")
        }
        val mode = if (tool == ToolName.RUN_TERMINAL) ToolPermissionMode.ASK else (prefs.toolPermissions[tool] ?: tool.defaultPermission)
        if (mode == ToolPermissionMode.OFF) {
            return ToolExecutionResult(false, "${tool.label} tool Settings mein OFF kiya gaya hai.")
        }
        return null
    }

    suspend fun execute(
        tool: ToolName,
        args: Map<String, String>,
        isOnline: Boolean
    ): ToolExecutionResult = withContext(Dispatchers.IO) {
        val prefs = repository.nameStore.getSnapshot()
        val policyBlock = checkPermissionPolicy(tool, prefs)
        if (policyBlock != null) {
            repository.recordAudit(tool.key, args["target"] ?: "-", policyBlock.message, "denied", prefs.speakerRole.key, prefs.speakerName)
            return@withContext policyBlock
        }

        if (!isOnline && !tool.offlineCapable) {
            val msg = "${tool.label} ke liye internet zaroori hai."
            repository.recordAudit(tool.key, args["target"] ?: "-", msg, "failed", prefs.speakerRole.key, prefs.speakerName)
            return@withContext ToolExecutionResult(false, msg)
        }

        val result = when (tool) {
            ToolName.CALL_CONTACT -> handleCallContact(args["target"].orEmpty())
            ToolName.SEND_SMS -> handleSendSms(args["target"].orEmpty(), args["message"].orEmpty())
            ToolName.SEND_WHATSAPP -> handleWhatsApp(args["target"].orEmpty(), args["message"].orEmpty(), prefs)
            ToolName.OPEN_APP -> handleOpenApp(args["target"].orEmpty())
            ToolName.SET_DND -> handleSetDnd(args["enable"]?.toBooleanStrictOrNull() ?: true)
            ToolName.SET_VOLUME -> handleSetVolumeOrTorch(args)
            ToolName.GET_LOCATION_MODE -> ToolExecutionResult(true, "Current location mode: ${prefs.locationMode.label}.")
            ToolName.SET_RULE -> handleSetRule(args["target"].orEmpty(), prefs)
            ToolName.SEARCH_FILES -> handleSearchFiles(args, prefs)
            ToolName.SEND_PHOTO -> handleSendPhoto(args, prefs)
            ToolName.READ_NOTIFICATIONS -> handleReadNotifications(prefs)
            ToolName.RUN_TERMINAL -> ToolExecutionResult(false, "Terminal commands Settings > Developer > Terminal se chalayein.")
        }

        repository.recordAudit(
            action = tool.key,
            target = args["target"] ?: args["level"] ?: args["enable"] ?: "-",
            details = result.message,
            status = if (result.success) "success" else "failed",
            speakerRole = prefs.speakerRole.key,
            speakerName = prefs.speakerName
        )
        result
    }

    private fun handleReadNotifications(prefs: AssistantPreferences): ToolExecutionResult {
        if (prefs.locationMode == LocationMode.MASJID) {
            return ToolExecutionResult(false, "Masjid mode mein notifications silent hain.")
        }
        if (!BabluNotificationListenerService.isEnabled(context)) {
            return ToolExecutionResult(false, "Notification Access enable karein Settings > Permissions mein.")
        }
        return ToolExecutionResult(true, BabluNotificationListenerService.buildSummaryText())
    }

    private suspend fun handleSetRule(target: String, prefs: AssistantPreferences): ToolExecutionResult {
        if (prefs.speakerRole != SpeakerRole.OWNER) {
            return ToolExecutionResult(false, "Sirf Owner location rules change kar sakta hai.")
        }
        val query = target.trim().lowercase()
        val rules = repository.observeRules().first()
        val matched = rules.firstOrNull {
            it.name.lowercase().contains(query) || it.modeKey.lowercase().contains(query)
        } ?: return ToolExecutionResult(false, "\"$target\" rule nahi mila. Rules tab mein check karein.")

        rules.forEach { r ->
            val active = r.id == matched.id
            if (r.isActive != active) repository.upsertRule(r.copy(isActive = active))
        }
        val updated = matched.copy(isActive = true)
        geofenceManager.applyRuleActions(updated, "Voice/Chat Rule Switch")
        return ToolExecutionResult(true, "${matched.name} rule activate ho gaya.")
    }

    private fun handleCallContact(target: String): ToolExecutionResult {
        if (target.isBlank()) return ToolExecutionResult(false, "Kisko call karna hai? Naam batayein.")
        val resolved = resolvePhoneNumber(target)
        if (resolved is ContactLookup.Ambiguous) {
            return ToolExecutionResult(false, "Multiple contacts mile: ${resolved.names.joinToString(", ")}. Kaun sa call karun?")
        }
        val number = when (resolved) {
            is ContactLookup.Found -> resolved.number
            ContactLookup.MissingPermission -> return ToolExecutionResult(false, "Contacts permission (READ_CONTACTS) allow karein.")
            ContactLookup.NotFound -> {
                val digits = target.filter { it.isDigit() || it == '+' }
                if (digits.length >= 6) digits else return ToolExecutionResult(false, "\"$target\" contacts mein nahi mila.")
            }
            else -> return ToolExecutionResult(false, "Contact lookup failed.")
        }

        val hasCallPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val intent = if (hasCallPerm) {
            Intent(Intent.ACTION_CALL, Uri.parse("tel:$number"))
        } else {
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            if (hasCallPerm) {
                ToolExecutionResult(true, "$target ($number) ko call laga raha hoon.")
            } else {
                ToolExecutionResult(true, "CALL_PHONE permission nahi hai, isliye dialer khol diya hai ($number).")
            }
        }.getOrElse { e ->
            ToolExecutionResult(false, "Call start nahi ho paya: ${e.message}")
        }
    }

    private fun handleSendSms(target: String, message: String): ToolExecutionResult {
        if (target.isBlank() || message.isBlank()) {
            return ToolExecutionResult(false, "Recipient aur SMS message dono zaroori hain.")
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            return ToolExecutionResult(false, "SEND_SMS permission allow karein Settings > Permissions mein.")
        }
        val resolved = resolvePhoneNumber(target)
        if (resolved is ContactLookup.Ambiguous) {
            return ToolExecutionResult(false, "Multiple contacts mile: ${resolved.names.joinToString(", ")}. Kis number par bhejun?")
        }
        val number = when (resolved) {
            is ContactLookup.Found -> resolved.number
            ContactLookup.MissingPermission -> return ToolExecutionResult(false, "READ_CONTACTS permission allow karein.")
            ContactLookup.NotFound -> {
                val digits = target.filter { it.isDigit() || it == '+' }
                if (digits.length >= 6) digits else return ToolExecutionResult(false, "\"$target\" contact nahi mila.")
            }
            else -> return ToolExecutionResult(false, "Contact lookup failed.")
        }

        return runCatching {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            smsManager.sendTextMessage(number, null, message, null, null)
            ToolExecutionResult(true, "$target ($number) ko SMS bhej diya gaya.")
        }.getOrElse { e ->
            ToolExecutionResult(false, "SMS send nahi ho paya: ${e.message}")
        }
    }

    private suspend fun handleSearchFiles(args: Map<String, String>, prefs: AssistantPreferences): ToolExecutionResult {
        val uriString = prefs.safFolderUri
        if (uriString.isBlank()) {
            return ToolExecutionResult(
                false,
                "Pehle Settings > Permissions ya Chat > Files drawer se ek SAF folder select karein."
            )
        }
        val query = args["query"].orEmpty()
        val mode = args["mode"].orEmpty()
        val items = safFileAssistant.searchFolder(Uri.parse(uriString), query, maxResults = 10)
        if (items.isEmpty()) {
            return ToolExecutionResult(false, "Indexed folder mein \"$query\" se matching koi file nahi mili.")
        }
        if (mode == "summarize") {
            val summary = safFileAssistant.summarizeUriOffline(items.first().uri)
            return ToolExecutionResult(true, summary)
        }
        val listing = items.take(5).joinToString("\n") { item ->
            val kb = (item.sizeBytes / 1024L).coerceAtLeast(1L)
            "• ${item.name} (${kb} KB)"
        }
        return ToolExecutionResult(true, "${items.size} file(s) mili:\n$listing")
    }

    private suspend fun handleSendPhoto(args: Map<String, String>, prefs: AssistantPreferences): ToolExecutionResult {
        val uriString = prefs.safFolderUri
        if (uriString.isBlank()) {
            return ToolExecutionResult(false, "Chat ke photo icon se pick karein ya Settings > Permissions mein SAF folder link karein.")
        }
        val query = args["query"].orEmpty()
        val items = safFileAssistant.searchFolder(Uri.parse(uriString), query, maxResults = 12)
        val photo = items.firstOrNull { it.isImage } ?: items.firstOrNull()
            ?: return ToolExecutionResult(false, "Indexed folder mein matching photo nahi mili.")
        val shared = safFileAssistant.shareUri(photo.uri, photo.mimeType, "Share ${photo.name}")
        return if (shared) {
            ToolExecutionResult(true, "${photo.name} share karne ke liye chooser open kar diya.")
        } else {
            ToolExecutionResult(false, "${photo.name} share nahi ho payi.")
        }
    }

    private fun handleWhatsApp(target: String, message: String, prefs: AssistantPreferences): ToolExecutionResult {
        val cleanTarget = target.trim()
        val resolved = resolvePhoneNumber(cleanTarget)
        val phoneDigits = when (resolved) {
            is ContactLookup.Found -> resolved.number.filter { it.isDigit() }
            else -> cleanTarget.filter { it.isDigit() }
        }
        val encoded = URLEncoder.encode(message.ifBlank { "Assalamu alaikum" }, "UTF-8")
        val uri = if (phoneDigits.length >= 8) {
            Uri.parse("https://wa.me/$phoneDigits?text=$encoded")
        } else {
            Uri.parse("https://wa.me/?text=$encoded")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.whatsapp")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val autoSendReady = prefs.whatsappAutoSend && WhatsAppAccessibilityBridge.isServiceEnabled(context)
        if (autoSendReady) {
            WhatsAppAccessibilityBridge.armAutoSend(cleanTarget.ifBlank { "WhatsApp" })
        }
        return runCatching {
            context.startActivity(intent)
            if (autoSendReady) {
                ToolExecutionResult(true, "WhatsApp open & auto-send armed (30s TTL) for ${cleanTarget.ifBlank { "recipient" }}.")
            } else {
                ToolExecutionResult(true, "WhatsApp open kar diya hai ${cleanTarget.ifBlank { "" }} ke liye.")
            }
        }.getOrElse {
            WhatsAppAccessibilityBridge.disarm()
            ToolExecutionResult(false, "WhatsApp installed nahi hai ya open nahi ho paya.")
        }
    }

    private fun handleOpenApp(query: String): ToolExecutionResult {
        if (query.isBlank()) return ToolExecutionResult(false, "Kaun sa app kholna hai?")
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(mainIntent, 0)
        val lower = query.trim().lowercase()
        val match = apps.firstOrNull { info ->
            val label = info.loadLabel(pm).toString().lowercase()
            label == lower || label.contains(lower) || info.activityInfo.packageName.lowercase().contains(lower)
        } ?: return ToolExecutionResult(false, "\"$query\" app phone mein nahi mila.")

        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return ToolExecutionResult(false, "\"$query\" launch intent available nahi hai.")

        context.startActivity(launch)
        val appLabel = match.loadLabel(pm).toString()
        return ToolExecutionResult(true, "$appLabel open kar diya.")
    }

    private fun handleSetDnd(enable: Boolean): ToolExecutionResult {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return ToolExecutionResult(false, "NotificationManager unavailable.")
        if (!nm.isNotificationPolicyAccessGranted) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
            return ToolExecutionResult(false, "DND Access permission enable karein (Settings screen open kar di hai).")
        }
        val filter = if (enable) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL
        nm.setInterruptionFilter(filter)
        return ToolExecutionResult(true, if (enable) "Do Not Disturb ON ho gaya." else "Do Not Disturb OFF ho gaya.")
    }

    private fun handleSetVolumeOrTorch(args: Map<String, String>): ToolExecutionResult {
        val torchArg = args["torch"]
        if (torchArg != null) {
            val enable = torchArg.toBooleanStrictOrNull() ?: true
            return runCatching {
                val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val camId = cm.cameraIdList.firstOrNull() ?: return@runCatching ToolExecutionResult(false, "Camera flash nahi mila.")
                cm.setTorchMode(camId, enable)
                ToolExecutionResult(true, if (enable) "Flashlight ON ho gayi." else "Flashlight OFF ho gayi.")
            }.getOrElse { e ->
                ToolExecutionResult(false, "Flashlight control fail hua: ${e.message}")
            }
        }

        val pct = args["level"]?.toIntOrNull()?.coerceIn(0, 100) ?: 50
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ToolExecutionResult(false, "AudioManager unavailable.")
        val maxMedia = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val targetVol = ((pct / 100.0) * maxMedia).toInt().coerceIn(0, maxMedia)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, AudioManager.FLAG_SHOW_UI)
        return ToolExecutionResult(true, "Media volume $pct% set kar diya.")
    }

    private sealed class ContactLookup {
        data class Found(val name: String, val number: String) : ContactLookup()
        data class Ambiguous(val names: List<String>) : ContactLookup()
        data object NotFound : ContactLookup()
        data object MissingPermission : ContactLookup()
    }

    private fun resolvePhoneNumber(nameQuery: String): ContactLookup {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return ContactLookup.MissingPermission
        }
        val matches = linkedMapOf<String, String>()
        val cursor = context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
            arrayOf("%$nameQuery%"),
            null
        )
        cursor?.use {
            while (it.moveToNext()) {
                val name = it.getString(0) ?: continue
                val num = it.getString(1) ?: continue
                if (!matches.containsKey(name)) matches[name] = num
            }
        }
        return when {
            matches.isEmpty() -> ContactLookup.NotFound
            matches.size == 1 -> {
                val entry = matches.entries.first()
                ContactLookup.Found(entry.key, entry.value)
            }
            else -> {
                val exact = matches.entries.firstOrNull { it.key.equals(nameQuery, ignoreCase = true) }
                if (exact != null) ContactLookup.Found(exact.key, exact.value)
                else ContactLookup.Ambiguous(matches.keys.take(4).toList())
            }
        }
    }
}
