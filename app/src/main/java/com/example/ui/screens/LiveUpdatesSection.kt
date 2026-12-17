package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.ota.DynamicOtaSkill
import com.example.ota.LiveOtaConfigManager
import com.example.ota.LiveOtaState
import com.example.ui.components.StitchMenuAction
import com.example.ui.components.StitchOverflowMenu
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalBabluColors
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveUpdatesAndSkillsSection(
    liveOtaState: LiveOtaState,
    savedGithubToken: String = "",
    isSyncingOta: Boolean,
    onSyncOta: (manifestUrl: String, releaseUrl: String, autoSync: Boolean, githubToken: String) -> Unit,
    onPushLiveConfigToGitHub: (repoInput: String, githubToken: String) -> Unit = { _, _ -> },
    onSaveLivePrompt: (String) -> Unit,
    onUpsertLiveSkill: (DynamicOtaSkill) -> Unit,
    onDeleteLiveSkill: (String) -> Unit,
    onOpenUpdateDownload: (String) -> Unit,
    onRunLiveSkill: (DynamicOtaSkill) -> Unit = {}
) {
    val ext = LocalBabluColors.current
    val clipboard = LocalClipboardManager.current

    var manifestUrl by remember(liveOtaState.manifestUrl) { mutableStateOf(liveOtaState.manifestUrl) }
    var releaseUrl by remember(liveOtaState.releaseCheckUrl) { mutableStateOf(liveOtaState.releaseCheckUrl) }
    var githubRepoInput by remember(liveOtaState.connectedRepoFullName, liveOtaState.manifestUrl, liveOtaState.releaseCheckUrl) {
        val inferred = liveOtaState.connectedRepoFullName.ifBlank {
            val ref = LiveOtaConfigManager.parseGitHubRepoRef(liveOtaState.manifestUrl)
                ?: LiveOtaConfigManager.parseGitHubRepoRef(liveOtaState.releaseCheckUrl)
            if (ref != null) "${ref.first}/${ref.second}" else ""
        }
        mutableStateOf(inferred)
    }
    var githubToken by remember(savedGithubToken) { mutableStateOf(savedGithubToken) }
    var showGhToken by remember { mutableStateOf(false) }
    var autoSync by remember(liveOtaState.autoSyncOnLaunch) { mutableStateOf(liveOtaState.autoSyncOnLaunch) }
    var promptAddendum by remember(liveOtaState.livePromptAddendum) { mutableStateOf(liveOtaState.livePromptAddendum) }

    var newTitle by remember { mutableStateOf("") }
    var newTrigger by remember { mutableStateOf("") }
    var newPromptTemplate by remember { mutableStateOf("") }
    var newTerminalCmd by remember { mutableStateOf("") }
    var showSampleJson by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Honest explanation + version status card
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            colors = CardDefaults.cardColors(containerColor = ext.surfaceRaised)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "App v${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE}) • Live Config v${liveOtaState.configVersion}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (liveOtaState.connectedRepoFullName.isNotBlank()) {
                    Surface(
                        color = ext.success.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ext.success.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val branchTag = liveOtaState.connectedDefaultBranch.ifBlank { "main" }
                        val visTag = liveOtaState.connectedRepoVisibility.ifBlank { "GitHub" }
                        val pushed = if (liveOtaState.connectedPushedAt.isNotBlank()) " • Pushed ${liveOtaState.connectedPushedAt}" else ""
                        Text(
                            text = "LIVE GitHub: ${liveOtaState.connectedRepoFullName} • $visTag • $branchTag$pushed",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = ext.success,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                if (liveOtaState.remoteModels.hasAnyOverride()) {
                    val rm = liveOtaState.remoteModels
                    Text(
                        text = buildString {
                            append("Live Models: ")
                            append(listOfNotNull(
                                rm.geminiModel.takeIf { it.isNotBlank() }?.let { "Gemini=$it" },
                                rm.geminiTtsModel.takeIf { it.isNotBlank() }?.let { "TTS=$it" },
                                rm.geminiLiveModel.takeIf { it.isNotBlank() }?.let { "Live=${it.removePrefix("models/")}" },
                                rm.claudeModel.takeIf { it.isNotBlank() }?.let { "Claude=$it" }
                            ).joinToString(" • "))
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = liveOtaState.lastSyncStatus,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Dual-Layer OTA: (1) Prompts, models (Gemini/Claude/TTS/Live) aur skills live-config.json se bina APK download ke real-time update hote hain. (2) Code push karne par GitHub Actions naya signed APK Release bana deta hai aur app mein Update popup aata hai.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Available App Update Alert Card
        val availableUpd = liveOtaState.availableUpdate
        if (availableUpd != null && availableUpd.isUpdateAvailable) {
            Card(
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.5.dp, ext.goldAccent),
                colors = CardDefaults.cardColors(containerColor = ext.goldAccent.copy(alpha = 0.12f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.NewReleases, contentDescription = "Update available", tint = ext.goldAccent)
                        Text(
                            text = "New Version Available: ${availableUpd.latestVersionName}",
                            style = MaterialTheme.typography.titleSmall,
                            color = ext.goldAccent
                        )
                    }
                    if (availableUpd.releaseNotes.isNotBlank()) {
                        Text(
                            text = availableUpd.releaseNotes,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Button(
                        onClick = { onOpenUpdateDownload(availableUpd.downloadUrl) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("download_ota_apk_button")
                    ) {
                        Text("Download Update Now")
                    }
                }
            }
        }

        // Remote Live Config + GitHub Release Checker
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Zero-APK Live Config & GitHub Link", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = githubRepoInput,
                    onValueChange = { githubRepoInput = it },
                    label = { Text("GitHub Repo Link (owner/repo ya URL)") },
                    placeholder = { Text("testing-0144/Jarvis-Bablu") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                LiveOtaConfigManager.suggestUrlsForRepo(githubRepoInput)?.let { (m, r) ->
                                    manifestUrl = m
                                    releaseUrl = r
                                    onSyncOta(m, r, autoSync, githubToken)
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Link, contentDescription = "Auto-link GitHub repo", tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ota_github_repo_input")
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.AssistChip(
                        onClick = {
                            githubRepoInput = LiveOtaConfigManager.DEFAULT_GITHUB_REPO
                            LiveOtaConfigManager.suggestUrlsForRepo(LiveOtaConfigManager.DEFAULT_GITHUB_REPO)?.let { (m, r) ->
                                manifestUrl = m
                                releaseUrl = r
                                onSyncOta(m, r, autoSync, githubToken)
                            }
                        },
                        label = { Text("Quick Link: ${LiveOtaConfigManager.DEFAULT_GITHUB_REPO}") }
                    )
                }
                OutlinedTextField(
                    value = githubToken,
                    onValueChange = { githubToken = it },
                    label = { Text("GitHub Token (Private Repo / Push ke liye optional)") },
                    placeholder = { Text("ghp_... / github_pat_...") },
                    visualTransformation = if (showGhToken) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = { showGhToken = !showGhToken }) {
                            Icon(
                                imageVector = if (showGhToken) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showGhToken) "Hide GitHub token" else "Show GitHub token"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ota_github_token_input")
                )
                OutlinedTextField(
                    value = manifestUrl,
                    onValueChange = { manifestUrl = it },
                    label = { Text("Live Config JSON URL (Auto-filled from Repo)") },
                    placeholder = { Text("https://raw.githubusercontent.com/.../live-config.json") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ota_manifest_url_input")
                )
                OutlinedTextField(
                    value = releaseUrl,
                    onValueChange = { releaseUrl = it },
                    label = { Text("APK Release Check URL (GitHub API or version.json)") },
                    placeholder = { Text("https://api.github.com/repos/OWNER/REPO/releases/latest") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ota_release_url_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Check & Show Update Popup on Launch", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "Har app launch par latest skills aur naya release popup check karega",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = autoSync,
                        onCheckedChange = { autoSync = it },
                        modifier = Modifier.testTag("ota_auto_sync_switch")
                    )
                }

                Button(
                    onClick = {
                        val effectiveRepoUrls = LiveOtaConfigManager.suggestUrlsForRepo(githubRepoInput)
                        val mOut = manifestUrl.trim().ifBlank { effectiveRepoUrls?.first.orEmpty() }
                        val rOut = releaseUrl.trim().ifBlank { effectiveRepoUrls?.second.orEmpty() }
                        manifestUrl = mOut
                        releaseUrl = rOut
                        onSyncOta(mOut, rOut, autoSync, githubToken)
                    },
                    enabled = !isSyncingOta,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("ota_sync_now_button")
                ) {
                    if (isSyncingOta) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Connecting & Syncing GitHub...")
                    } else {
                        Icon(Icons.Outlined.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Link & Sync GitHub Live")
                    }
                }

                val pushTarget = githubRepoInput.trim().ifBlank { manifestUrl.trim() }
                if (LiveOtaConfigManager.parseGitHubRepoRef(pushTarget) != null) {
                    OutlinedButton(
                        onClick = { onPushLiveConfigToGitHub(pushTarget, githubToken) },
                        enabled = !isSyncingOta,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("push_live_config_github_button")
                    ) {
                        Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Push live-config.json to GitHub Repo")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { showSampleJson = !showSampleJson }) {
                        Text(if (showSampleJson) "Hide Sample JSON" else "Show Sample Manifest JSON")
                    }
                    TextButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(LiveOtaConfigManager.sampleManifestTemplate()))
                        }
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy JSON", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Copy JSON")
                    }
                }

                if (showSampleJson) {
                    Surface(
                        color = ext.surfaceRaised,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = LiveOtaConfigManager.sampleManifestTemplate(),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        // Live Prompt Rules Editor (Zero-APK instant behavior change)
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Live System Prompt Rules (Instant Over-The-Air)", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Yahan koi bhi rule ya behavior likhein — bina APK rebuild ke agle hi reply mein AI par apply hoga.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = promptAddendum,
                    onValueChange = { promptAddendum = it },
                    label = { Text("Extra Instructions for AI Brain") },
                    placeholder = { Text("e.g., Replies hamesha 2 lines me rakho aur Hinglish me baat karo.") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("live_prompt_addendum_input")
                )
                OutlinedButton(
                    onClick = { onSaveLivePrompt(promptAddendum) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_live_prompt_button")
                ) {
                    Text("Apply Live Rule Immediately")
                }
            }
        }

        // Live Dynamic Skills List + Add New Live Skill
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Active Live Skills (${liveOtaState.dynamicSkills.size})", style = MaterialTheme.typography.titleSmall)
                liveOtaState.dynamicSkills.forEach { skill ->
                    Surface(
                        color = ext.surfaceRaised,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ext.divider),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${skill.title}${if (skill.isRemote) " • Remote" else ""}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "Trigger: \"${skill.triggerPhrase}\"",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontFamily = JetBrainsMonoFontFamily
                                )
                                val detail = skill.terminalCommand.ifBlank { skill.promptTemplate }
                                if (detail.isNotBlank()) {
                                    Text(
                                        text = detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (skill.triggerPhrase.isNotBlank()) {
                                    IconButton(onClick = { onRunLiveSkill(skill) }) {
                                        Icon(
                                            imageVector = Icons.Outlined.PlayArrow,
                                            contentDescription = "Run skill ${skill.title}",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                StitchOverflowMenu(
                                    testTag = "live_skill_more_${skill.id}",
                                    contentDescription = "Options for ${skill.title}",
                                    actions = buildList {
                                        if (skill.triggerPhrase.isNotBlank()) {
                                            add(
                                                StitchMenuAction(
                                                    label = "Run Skill Now",
                                                    icon = Icons.Outlined.PlayArrow,
                                                    onClick = { onRunLiveSkill(skill) }
                                                )
                                            )
                                            add(
                                                StitchMenuAction(
                                                    label = "Copy Trigger Phrase",
                                                    icon = Icons.Rounded.ContentCopy,
                                                    onClick = { clipboard.setText(AnnotatedString(skill.triggerPhrase)) }
                                                )
                                            )
                                        }
                                        add(
                                            StitchMenuAction(
                                                label = "Delete Skill",
                                                icon = Icons.Outlined.Delete,
                                                isDestructive = true,
                                                onClick = { onDeleteLiveSkill(skill.id) }
                                            )
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text("Add New Live Skill (No APK Rebuild Needed)", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    label = { Text("Skill Title") },
                    placeholder = { Text("e.g., Evening Expense Recap") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newTrigger,
                    onValueChange = { newTrigger = it },
                    label = { Text("Voice / Chat Trigger Phrase") },
                    placeholder = { Text("e.g., kharcha check karo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newPromptTemplate,
                    onValueChange = { newPromptTemplate = it },
                    label = { Text("AI Prompt Instructions (optional)") },
                    placeholder = { Text("Summarize today's spendings cleanly") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newTerminalCmd,
                    onValueChange = { newTerminalCmd = it },
                    label = { Text("Or Sandboxed Terminal Command (optional)") },
                    placeholder = { Text("e.g., jarvis doctor or netcheck") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val cleanTitle = newTitle.trim()
                        val cleanTrigger = newTrigger.trim()
                        if (cleanTitle.isNotBlank() && cleanTrigger.isNotBlank()) {
                            onUpsertLiveSkill(
                                DynamicOtaSkill(
                                    id = "local_${UUID.randomUUID().toString().take(8)}",
                                    title = cleanTitle,
                                    triggerPhrase = cleanTrigger,
                                    category = "Custom Live",
                                    promptTemplate = newPromptTemplate.trim(),
                                    terminalCommand = newTerminalCmd.trim(),
                                    isRemote = false
                                )
                            )
                            newTitle = ""
                            newTrigger = ""
                            newPromptTemplate = ""
                            newTerminalCmd = ""
                        }
                    },
                    enabled = newTitle.isNotBlank() && newTrigger.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("add_live_skill_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add & Activate Live Skill")
                }
            }
        }
    }
}
