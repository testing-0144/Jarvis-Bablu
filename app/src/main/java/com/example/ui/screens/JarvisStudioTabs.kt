package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.brain.LocalVideoInfo
import com.example.data.local.AssistantPreferences
import com.example.terminal.GitHubRepoSnapshot
import com.example.terminal.InstalledAppInfo
import com.example.terminal.RepoInstallPlan
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalBabluColors
import com.example.ui.theme.MonoCodeStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JarvisAndEccTab(
    prefs: AssistantPreferences,
    isOnline: Boolean,
    isRunningEcc: Boolean,
    eccResult: String?,
    onRunEccWorkflow: (workflowKey: String, input: String) -> Unit,
    onSendToTerminal: (String) -> Unit
) {
    val ext = LocalBabluColors.current
    var eccInput by remember { mutableStateOf("") }
    var selectedFlow by remember { mutableStateOf("plan") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // OpenJarvis Engine Card
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("OpenJarvis Runtime (${prefs.assistantName})", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Local-first router (${prefs.activeProvider.label}), Termux/Sandbox terminal, voice wake-word & 4 GB RAM guard.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onRunEccWorkflow("apitest", "") },
                        enabled = !isRunningEcc,
                        modifier = Modifier.height(48.dp).testTag("jarvis_apitest_button")
                    ) {
                        Text("Test Live API")
                    }
                    OutlinedButton(
                        onClick = { onRunEccWorkflow("doctor", "") },
                        modifier = Modifier.height(48.dp).testTag("jarvis_doctor_button")
                    ) {
                        Icon(Icons.Outlined.MedicalServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Jarvis Doctor")
                    }
                    OutlinedButton(
                        onClick = { onSendToTerminal("jarvis skills") },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Outlined.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("List Skills")
                    }
                    OutlinedButton(
                        onClick = { onSendToTerminal("meminfo") },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("RAM Check")
                    }
                }
            }
        }

        // ECC Workflow Studio (affaan-m/ECC)
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("ECC Workflow Studio (affaan-m/ECC)", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Everything Claude Code style workflows — bina command yaad rakhe 1-tap mein Plan, Code Review, Security Audit aur TDD chalayein.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedFlow == "plan",
                        onClick = { selectedFlow = "plan" },
                        label = { Text("/plan") }
                    )
                    FilterChip(
                        selected = selectedFlow == "review",
                        onClick = { selectedFlow = "review" },
                        label = { Text("/code-review") }
                    )
                    FilterChip(
                        selected = selectedFlow == "security",
                        onClick = { selectedFlow = "security" },
                        label = { Text("/security") }
                    )
                    FilterChip(
                        selected = selectedFlow == "tdd",
                        onClick = { selectedFlow = "tdd" },
                        label = { Text("/tdd") }
                    )
                }

                if (selectedFlow != "security") {
                    OutlinedTextField(
                        value = eccInput,
                        onValueChange = { eccInput = it },
                        label = {
                            Text(
                                when (selectedFlow) {
                                    "plan" -> "Feature idea ya task likhein"
                                    "review" -> "Code snippet ya error log paste karein"
                                    else -> "Feature jiske unit tests chahiye"
                                }
                            )
                        },
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth().testTag("ecc_workflow_input")
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onRunEccWorkflow(selectedFlow, eccInput) },
                        enabled = !isRunningEcc,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("ecc_run_button")
                    ) {
                        if (isRunningEcc) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                        } else {
                            Icon(
                                imageVector = if (selectedFlow == "security") Icons.Outlined.Security else Icons.Outlined.BugReport,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(if (selectedFlow == "security") "Run Security Audit" else "Run /$selectedFlow")
                    }
                }

                if (!isOnline && selectedFlow != "security") {
                    Text(
                        text = "Tip: /security aur Jarvis Doctor offline chalte hain; /plan, /review, aur /tdd ke liye internet + API key chahiye.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.warning
                    )
                }

                AnimatedVisibility(
                    visible = !eccResult.isNullOrBlank(),
                    enter = fadeIn(tween(240)) + expandVertically(spring()),
                    exit = fadeOut(tween(160)) + shrinkVertically(spring())
                ) {
                    Surface(
                        color = ext.surfaceRaised,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().animateContentSize(spring())
                    ) {
                        Text(
                            text = eccResult.orEmpty(),
                            style = MonoCodeStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaAndVideoTab(
    installedApps: List<InstalledAppInfo>,
    selectedApp: InstalledAppInfo?,
    reaAiResult: String?,
    isRunningReaAi: Boolean,
    isInspectingRepo: Boolean,
    repoPlan: RepoInstallPlan?,
    repoSnapshot: GitHubRepoSnapshot?,
    isRunningVideoBreakdown: Boolean,
    videoBreakdownResult: String?,
    localVideoInfo: LocalVideoInfo?,
    onRefreshApps: (String) -> Unit,
    onSelectApp: (InstalledAppInfo) -> Unit,
    onExplainApp: (InstalledAppInfo) -> Unit,
    onInspectRepo: (String) -> Unit,
    onDismissRepoPlan: () -> Unit,
    onRunRepoInTerminal: (String) -> Unit,
    onPickLocalVideo: (Uri) -> Unit,
    onRunVideoBreakdown: (url: String, localUri: Uri?, notes: String) -> Unit
) {
    val ext = LocalBabluColors.current
    var appSearch by remember { mutableStateOf("") }
    var repoUrl by remember { mutableStateOf("https://github.com/open-jarvis/openjarvis") }
    var videoUrl by remember { mutableStateOf("") }
    var videoNotes by remember { mutableStateOf("") }
    var pickedVideoUri by remember { mutableStateOf<Uri?>(null) }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedVideoUri = uri
            onPickLocalVideo(uri)
        }
    }

    LaunchedEffect(Unit) {
        if (installedApps.isEmpty()) onRefreshApps("")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // REA Video (JuneYaooo/rea-video)
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Movie, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("REA Video Breakdown (rea-video)", style = MaterialTheme.typography.titleSmall)
                }
                Text(
                    text = "Video URL paste karein ya phone se video pick karein. Home Server par ffmpeg chalta hai, aur phone-only mode mein Gemini + local metadata analysis milta hai.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = videoUrl,
                    onValueChange = { videoUrl = it },
                    label = { Text("Video URL (optional)") },
                    placeholder = { Text("https://example.com/lecture.mp4") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("rea_video_url_input")
                )
                OutlinedTextField(
                    value = videoNotes,
                    onValueChange = { videoNotes = it },
                    label = { Text("Kya samajhna hai? (optional topic/notes)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Outlined.VideoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pick Video")
                    }
                    Button(
                        onClick = { onRunVideoBreakdown(videoUrl, pickedVideoUri, videoNotes) },
                        enabled = !isRunningVideoBreakdown,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("run_video_breakdown_button")
                    ) {
                        if (isRunningVideoBreakdown) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text("Analyze Video")
                    }
                }
                if (localVideoInfo != null) {
                    Text(
                        text = "Selected: ${localVideoInfo.displayName} (${localVideoInfo.durationFormatted}, ${localVideoInfo.resolution})",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.goldAccent
                    )
                }
                if (!videoBreakdownResult.isNullOrBlank()) {
                    Surface(
                        color = ext.surfaceRaised,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = videoBreakdownResult,
                            style = MonoCodeStyle,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        // REA App / APK Inspector (morluto/rea)
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Android, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("REA App & Permission Inspector (morluto/rea)", style = MaterialTheme.typography.titleSmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = appSearch,
                        onValueChange = {
                            appSearch = it
                            onRefreshApps(it)
                        },
                        label = { Text("Search installed app / package") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = { onRefreshApps(appSearch) }, modifier = Modifier.height(50.dp)) {
                        Text("Scan")
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    installedApps.take(10).forEach { app ->
                        AssistChip(
                            onClick = { onSelectApp(app) },
                            label = { Text(app.label, maxLines = 1) }
                        )
                    }
                }

                if (selectedApp != null) {
                    Surface(
                        color = ext.surfaceRaised,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${selectedApp.label} (${selectedApp.packageName})", style = MaterialTheme.typography.labelLarge, color = ext.goldAccent)
                            Text(
                                text = "v${selectedApp.versionName} • targetSdk ${selectedApp.targetSdk} • ${String.format("%.2f", selectedApp.apkSizeMb)} MB",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFontFamily
                            )
                            Text(
                                text = "Sensitive Permissions (${selectedApp.dangerousPermissions.size}/${selectedApp.totalPermissions}): ${selectedApp.dangerousPermissions.joinToString(", ").ifBlank { "None" }}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(
                                onClick = { onExplainApp(selectedApp) },
                                enabled = !isRunningReaAi,
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Text(if (isRunningReaAi) "Analyzing..." else "Explain Risks with AI")
                            }
                            if (!reaAiResult.isNullOrBlank()) {
                                Text(reaAiResult, style = MonoCodeStyle)
                            }
                        }
                    }
                }
            }
        }

        // REA GitHub Repo Analyzer
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Code, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("REA GitHub Repo Analyzer & Installer", style = MaterialTheme.typography.titleSmall)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "OpenJarvis" to "https://github.com/open-jarvis/openjarvis",
                        "REA" to "https://github.com/morluto/rea",
                        "REA-Video" to "https://github.com/JuneYaooo/rea-video",
                        "ECC" to "https://github.com/affaan-m/ECC"
                    ).forEach { (label, url) ->
                        AssistChip(onClick = { repoUrl = url }, label = { Text(label) })
                    }
                }
                OutlinedTextField(
                    value = repoUrl,
                    onValueChange = { repoUrl = it },
                    label = { Text("GitHub Repository URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("terminal_repo_url_input")
                )
                if (isInspectingRepo) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Button(
                    onClick = { onInspectRepo(repoUrl) },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("terminal_inspect_repo_button")
                ) {
                    Text("Inspect Repo & Generate Plan")
                }

                if (repoSnapshot != null) {
                    Surface(color = ext.surfaceRaised, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${repoSnapshot.owner}/${repoSnapshot.repo} • ★${repoSnapshot.stars}", style = MaterialTheme.typography.labelLarge, color = ext.goldAccent)
                            Text("${repoSnapshot.detectedStack} • License: ${repoSnapshot.license}", style = MaterialTheme.typography.bodySmall)
                            Text(repoSnapshot.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (repoSnapshot.topEntries.isNotEmpty()) {
                                Text("Root files: ${repoSnapshot.topEntries.joinToString(", ")}", style = MonoCodeStyle)
                            }
                        }
                    }
                }

                if (repoPlan != null) {
                    Surface(color = ext.surfaceRaised, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Install Plan: ${repoPlan.detectedStack}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            repoPlan.suggestedCommands.forEach { Text(it, style = MonoCodeStyle) }
                            Text(repoPlan.hardwareNote, style = MaterialTheme.typography.bodySmall, color = ext.warning)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        onRunRepoInTerminal(repoPlan.suggestedCommands.joinToString(" && "))
                                        onDismissRepoPlan()
                                    },
                                    modifier = Modifier.testTag("terminal_confirm_repo_install")
                                ) {
                                    Text("Run in Terminal (PIN)")
                                }
                                OutlinedButton(onClick = onDismissRepoPlan) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
