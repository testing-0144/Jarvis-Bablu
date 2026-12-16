package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.brain.LocalVideoInfo
import com.example.data.local.AssistantPreferences
import com.example.terminal.CommandCatalog
import com.example.terminal.CommandCategory
import com.example.terminal.GitHubRepoSnapshot
import com.example.terminal.InstalledAppInfo
import com.example.terminal.NaturalLanguageCommandSuggestion
import com.example.terminal.RepoInstallPlan
import com.example.terminal.TerminalLine
import com.example.terminal.TerminalLineKind
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalBabluColors
import com.example.ui.theme.MonoCodeStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JarvisStudioScreen(
    prefs: AssistantPreferences,
    isOwner: Boolean,
    isOnline: Boolean,
    isTermuxInstalled: Boolean,
    currentDir: String,
    outputLines: List<TerminalLine>,
    history: List<String>,
    isRunning: Boolean,
    nlSuggestion: NaturalLanguageCommandSuggestion?,
    isSuggestingCommand: Boolean,
    installedApps: List<InstalledAppInfo>,
    selectedApp: InstalledAppInfo?,
    reaAiResult: String?,
    isRunningReaAi: Boolean,
    isInspectingRepo: Boolean,
    repoPlan: RepoInstallPlan?,
    repoSnapshot: GitHubRepoSnapshot?,
    isRunningEcc: Boolean,
    eccResult: String?,
    isRunningVideoBreakdown: Boolean,
    videoBreakdownResult: String?,
    localVideoInfo: LocalVideoInfo?,
    initialTab: Int = 0,
    onRunCommand: (command: String, useTermuxBridge: Boolean) -> Unit,
    onSendStdin: (String) -> Unit,
    onStopProcess: () -> Unit,
    onClearOutput: () -> Unit,
    onSuggestCommand: (query: String, useAi: Boolean) -> Unit,
    onRefreshApps: (String) -> Unit,
    onSelectApp: (InstalledAppInfo) -> Unit,
    onExplainApp: (InstalledAppInfo) -> Unit,
    onInspectRepo: (String) -> Unit,
    onDismissRepoPlan: () -> Unit,
    onRunEccWorkflow: (workflowKey: String, input: String) -> Unit,
    onPickLocalVideo: (Uri) -> Unit,
    onRunVideoBreakdown: (url: String, localUri: Uri?, notes: String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val ext = LocalBabluColors.current
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    var useTermuxBridge by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("terminal_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Icon(Icons.Outlined.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text("${prefs.assistantName} Jarvis Studio", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Realtime Terminal • REA • REA-Video • ECC",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            val headerTransition = rememberInfiniteTransition(label = "studio_live_pulse")
            val pulseAlpha by headerTransition.animateFloat(
                initialValue = 0.35f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse),
                label = "studio_pulse_alpha"
            )
            val isAnyBusy = isRunning || isRunningEcc || isRunningReaAi || isRunningVideoBreakdown
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ext.surfaceRaised,
                border = BorderStroke(1.dp, if (isAnyBusy) MaterialTheme.colorScheme.primary else ext.divider)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .alpha(if (isAnyBusy || isOnline) pulseAlpha else 0.7f)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isAnyBusy -> MaterialTheme.colorScheme.primary
                                    isOnline -> ext.success
                                    else -> ext.warning
                                }
                            )
                    )
                    Text(
                        text = when {
                            isAnyBusy -> "LIVE RUN"
                            isOnline -> "ONLINE"
                            else -> "OFFLINE"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = when {
                            isAnyBusy -> MaterialTheme.colorScheme.primary
                            isOnline -> ext.success
                            else -> ext.warning
                        }
                    )
                }
            }
        }

        PrimaryTabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Terminal", maxLines = 1) },
                modifier = Modifier.testTag("studio_tab_terminal")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Jarvis & ECC", maxLines = 1) },
                modifier = Modifier.testTag("studio_tab_ecc")
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("REA & Video", maxLines = 1) },
                modifier = Modifier.testTag("studio_tab_rea")
            )
        }

        if (!isOwner && selectedTab == 0) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Access Denied: Developer Terminal sirf Owner role ke liye hai.",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(16.dp)
                )
            }
            return@Column
        }

        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                val direction = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(240)) { it / 5 * direction } + fadeIn(tween(220)))
                    .togetherWith(slideOutHorizontally(tween(200)) { -it / 5 * direction } + fadeOut(tween(180)))
            },
            label = "studio_tab_switch",
            modifier = Modifier.weight(1f)
        ) { tabIndex ->
            when (tabIndex) {
                0 -> RealtimeTerminalTab(
                    isTermuxInstalled = isTermuxInstalled,
                    useTermuxBridge = useTermuxBridge,
                    onToggleTermux = { useTermuxBridge = it },
                    currentDir = currentDir,
                    outputLines = outputLines,
                    history = history,
                    isRunning = isRunning,
                    nlSuggestion = nlSuggestion,
                    isSuggestingCommand = isSuggestingCommand,
                    onRunCommand = onRunCommand,
                    onSendStdin = onSendStdin,
                    onStopProcess = onStopProcess,
                    onClearOutput = onClearOutput,
                    onSuggestCommand = onSuggestCommand
                )

                1 -> JarvisAndEccTab(
                    prefs = prefs,
                    isOnline = isOnline,
                    isRunningEcc = isRunningEcc,
                    eccResult = eccResult,
                    onRunEccWorkflow = onRunEccWorkflow,
                    onSendToTerminal = { cmd ->
                        selectedTab = 0
                        onRunCommand(cmd, useTermuxBridge)
                    }
                )

                else -> ReaAndVideoTab(
                    installedApps = installedApps,
                    selectedApp = selectedApp,
                    reaAiResult = reaAiResult,
                    isRunningReaAi = isRunningReaAi,
                    isInspectingRepo = isInspectingRepo,
                    repoPlan = repoPlan,
                    repoSnapshot = repoSnapshot,
                    isRunningVideoBreakdown = isRunningVideoBreakdown,
                    videoBreakdownResult = videoBreakdownResult,
                    localVideoInfo = localVideoInfo,
                    onRefreshApps = onRefreshApps,
                    onSelectApp = onSelectApp,
                    onExplainApp = onExplainApp,
                    onInspectRepo = onInspectRepo,
                    onDismissRepoPlan = onDismissRepoPlan,
                    onRunRepoInTerminal = { cmds ->
                        selectedTab = 0
                        onRunCommand(cmds, useTermuxBridge)
                    },
                    onPickLocalVideo = onPickLocalVideo,
                    onRunVideoBreakdown = onRunVideoBreakdown
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RealtimeTerminalTab(
    isTermuxInstalled: Boolean,
    useTermuxBridge: Boolean,
    onToggleTermux: (Boolean) -> Unit,
    currentDir: String,
    outputLines: List<TerminalLine>,
    history: List<String>,
    isRunning: Boolean,
    nlSuggestion: NaturalLanguageCommandSuggestion?,
    isSuggestingCommand: Boolean,
    onRunCommand: (command: String, useTermuxBridge: Boolean) -> Unit,
    onSendStdin: (String) -> Unit,
    onStopProcess: () -> Unit,
    onClearOutput: () -> Unit,
    onSuggestCommand: (query: String, useAi: Boolean) -> Unit
) {
    val ext = LocalBabluColors.current
    val context = LocalContext.current
    var cmdInput by remember { mutableStateOf("") }
    var stdinInput by remember { mutableStateOf("") }
    var askQuery by remember { mutableStateOf("") }
    var showHelper by remember { mutableStateOf(true) }
    var activeCategory by remember { mutableStateOf(CommandCategory.ALL) }

    val consoleListState = rememberLazyListState()
    LaunchedEffect(outputLines.size) {
        if (outputLines.isNotEmpty()) {
            consoleListState.animateScrollToItem(outputLines.lastIndex)
        }
    }

    val filteredSuggestions = remember(activeCategory, cmdInput) {
        CommandCatalog.filterSuggestions(activeCategory, cmdInput).take(10)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Real-Time Console Card
        val consoleBorderColor by animateColorAsState(
            targetValue = if (isRunning) MaterialTheme.colorScheme.primary else ext.divider,
            animationSpec = tween(300),
            label = "console_border_color"
        )
        val cursorAnim = rememberInfiniteTransition(label = "terminal_cursor")
        val cursorAlpha by cursorAnim.animateFloat(
            initialValue = 0.15f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse),
            label = "terminal_cursor_alpha"
        )

        Card(
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(if (isRunning) 1.5.dp else 1.dp, consoleBorderColor),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF060A13)),
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(spring())
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "cwd: ${currentDir.substringAfterLast('/')}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = ext.goldAccent,
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AssistChip(
                            onClick = { onRunCommand("jarvis apitest", useTermuxBridge) },
                            label = {
                                Text(
                                    text = "Test API",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily
                                )
                            },
                            modifier = Modifier.testTag("terminal_test_api_chip")
                        )
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val text = outputLines.joinToString("\n") { it.text }
                                cm.setPrimaryClip(ClipData.newPlainText("Bablu Terminal", text))
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy output", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onClearOutput, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Clear output", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                AnimatedVisibility(visible = isRunning) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                LazyColumn(
                    state = consoleListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    items(outputLines, key = { it.id }) { line ->
                        Text(
                            text = line.text,
                            style = MonoCodeStyle,
                            color = when (line.kind) {
                                TerminalLineKind.ERROR -> MaterialTheme.colorScheme.error
                                TerminalLineKind.COMMAND -> MaterialTheme.colorScheme.primary
                                TerminalLineKind.SUCCESS -> ext.success
                                TerminalLineKind.HEADER -> ext.goldAccent
                                TerminalLineKind.INFO -> Color(0xFF93A4BF)
                                TerminalLineKind.OUTPUT -> Color(0xFFD6E2F0)
                            }
                        )
                    }
                    item(key = "live_prompt_cursor") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "$ ",
                                style = MonoCodeStyle,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "▋",
                                style = MonoCodeStyle,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.alpha(cursorAlpha)
                            )
                        }
                    }
                }

                // Live interactive STDIN bar when a shell process is running
                AnimatedVisibility(visible = isRunning) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = stdinInput,
                            onValueChange = { stdinInput = it },
                            placeholder = { Text("Process running — send input (stdin)...") },
                            singleLine = true,
                            textStyle = MonoCodeStyle,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                onSendStdin(stdinInput)
                                stdinInput = ""
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send stdin", tint = MaterialTheme.colorScheme.primary)
                        }
                        Button(
                            onClick = onStopProcess,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = "Stop", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Live Autocomplete Chips matching what the user is typing
        if (cmdInput.isNotBlank() && filteredSuggestions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                filteredSuggestions.take(6).forEach { sug ->
                    AssistChip(
                        onClick = {
                            if (sug.autoRun) {
                                onRunCommand(sug.command, useTermuxBridge)
                                cmdInput = ""
                            } else {
                                cmdInput = sug.command
                            }
                        },
                        label = {
                            Text(
                                text = "${sug.title} (${sug.command.trim()})",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily
                            )
                        }
                    )
                }
            }
        }

        // Command Input & Run Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = cmdInput,
                onValueChange = { cmdInput = it },
                label = { Text("Command likhein ya neeche se tap karein") },
                textStyle = MonoCodeStyle,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (cmdInput.isNotBlank()) {
                            onRunCommand(cmdInput, useTermuxBridge)
                            cmdInput = ""
                        }
                    }
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("terminal_command_input")
            )
            Button(
                onClick = {
                    if (cmdInput.isNotBlank()) {
                        onRunCommand(cmdInput, useTermuxBridge)
                        cmdInput = ""
                    }
                },
                modifier = Modifier
                    .height(54.dp)
                    .testTag("terminal_run_button")
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Run command")
                Spacer(modifier = Modifier.width(4.dp))
                Text("Run")
            }
        }

        // "Mujhe Command Nahi Aata" Hinglish Helper Card
        Card(
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, ext.divider),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showHelper = !showHelper },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = ext.goldAccent, modifier = Modifier.size(18.dp))
                        Text("Command Helper (Commands yaad rakhne ki zaroorat nahi)", style = MaterialTheme.typography.labelLarge)
                    }
                    Text(
                        text = if (showHelper) "Hide" else "Show",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                AnimatedVisibility(
                    visible = showHelper,
                    enter = fadeIn(tween(220)) + expandVertically(spring()),
                    exit = fadeOut(tween(160)) + shrinkVertically(spring())
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = askQuery,
                                onValueChange = {
                                    askQuery = it
                                    if (it.length >= 2) onSuggestCommand(it, false)
                                },
                                label = { Text("Hinglish mein batayein kya karna hai") },
                                placeholder = { Text("e.g. phone ki ram aur storage check karo") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("terminal_nl_helper_input")
                            )
                            OutlinedButton(
                                onClick = { onSuggestCommand(askQuery, true) },
                                enabled = !isSuggestingCommand && askQuery.isNotBlank(),
                                modifier = Modifier.height(50.dp)
                            ) {
                                Text("AI")
                            }
                        }

                        if (isSuggestingCommand) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }

                        if (nlSuggestion != null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = ext.surfaceRaised,
                                border = BorderStroke(1.dp, ext.divider),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "$ ${nlSuggestion.command}",
                                        style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${nlSuggestion.explanation} (${nlSuggestion.source})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = { cmdInput = nlSuggestion.command }) {
                                            Text("Fill")
                                        }
                                        Button(
                                            onClick = { onRunCommand(nlSuggestion.command, useTermuxBridge) },
                                            modifier = Modifier.testTag("terminal_nl_run_button")
                                        ) {
                                            Text("Run Suggestion")
                                        }
                                    }
                                }
                            }
                        }

                        // Category filter row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CommandCategory.entries.forEach { cat ->
                                FilterChip(
                                    selected = activeCategory == cat,
                                    onClick = { activeCategory = cat },
                                    label = { Text(cat.label) }
                                )
                            }
                        }

                        // Tap-to-run / Tap-to-fill suggestion cards
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            CommandCatalog.filterSuggestions(activeCategory, "").take(8).forEach { item ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = ext.surfaceRaised,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (item.autoRun) {
                                                onRunCommand(item.command, useTermuxBridge)
                                            } else {
                                                cmdInput = item.command
                                            }
                                        }
                                        .testTag("suggestion_${item.command.trim().replace(" ", "_")}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                                            Text(item.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (item.autoRun) "RUN" else "FILL",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            color = if (item.autoRun) MaterialTheme.colorScheme.primary else ext.goldAccent
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Recent History + Termux Bridge Footer
        if (history.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                history.take(6).forEach { prev ->
                    AssistChip(
                        onClick = { cmdInput = prev },
                        label = { Text(prev, style = MonoCodeStyle, maxLines = 1) }
                    )
                }
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Termux RUN_COMMAND Bridge", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = if (isTermuxInstalled) "Termux detected on device" else "Built-in Sandbox active (no root, safe)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = useTermuxBridge,
                    onCheckedChange = onToggleTermux,
                    enabled = isTermuxInstalled
                )
            }
        }
    }
}
