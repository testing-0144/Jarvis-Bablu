package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material.icons.outlined.Toll
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.AssistantPreferences
import com.example.data.local.ChatMessageEntity
import com.example.files.IndexedSafItem
import com.example.model.ToolName
import com.example.ui.components.StitchMenuAction
import com.example.ui.components.StitchOverflowMenu
import com.example.ui.components.WhatsAppGlyph
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalBabluColors

@Composable
fun ChatScreen(
    prefs: AssistantPreferences,
    messages: List<ChatMessageEntity>,
    safResults: List<IndexedSafItem>,
    isThinking: Boolean,
    streamingReply: String = "",
    isListening: Boolean,
    effectiveProviderLabel: String = prefs.activeProvider.label,
    monthlyTokensUsed: Long = 0L,
    onSendMessage: (text: String, attachmentUri: Uri?, attachmentName: String?) -> Unit,
    onConfirmTool: (ChatMessageEntity) -> Unit,
    onCancelTool: (ChatMessageEntity) -> Unit,
    onStartVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onClearChat: () -> Unit,
    onDeleteMessage: (Long) -> Unit = {},
    onCopyMessage: (String) -> Unit = {},
    onSpeakMessage: (String) -> Unit = {},
    onShareMessage: (String) -> Unit = {},
    onExportTranscript: () -> Unit = {},
    onSyncOtaNow: () -> Unit = {},
    onOpenDashboard: () -> Unit = {},
    onToggleSilentMode: () -> Unit = {},
    onSaveSafFolder: (Uri) -> Unit,
    onSearchSafFiles: (String) -> Unit,
    onSummarizeSafItem: (IndexedSafItem) -> Unit,
    onShareSafItem: (IndexedSafItem) -> Unit
) {
    val ext = LocalBabluColors.current
    var inputText by remember { mutableStateOf("") }
    var attachedUri by remember { mutableStateOf<Uri?>(null) }
    var attachedName by remember { mutableStateOf<String?>(null) }
    var showFilesPanel by remember { mutableStateOf(false) }
    var safSearchQuery by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            attachedUri = uri
            attachedName = "Selected photo"
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            attachedUri = uri
            attachedName = uri.lastPathSegment ?: "Attached document"
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            onSaveSafFolder(treeUri)
        }
    }

    LaunchedEffect(messages.size, streamingReply, imeBottom) {
        val lastIdx = (messages.size + if (streamingReply.isNotBlank()) 1 else 0) - 1
        if (lastIdx >= 0) {
            listState.animateScrollToItem(lastIdx)
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
                .imePadding()
        ) {
            // Google Stitch Top Header with Real-Time Token Pill & 3-Dot Menu
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, ext.divider),
                shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${prefs.assistantName} Chat",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "${prefs.activeMode.label} • $effectiveProviderLabel • ${formatCompactCount(monthlyTokensUsed)} tok",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                showFilesPanel = !showFilesPanel
                                if (showFilesPanel && prefs.safFolderUri.isNotBlank()) {
                                    onSearchSafFiles(safSearchQuery)
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(42.dp)
                                .testTag("chat_files_drawer_button")
                        ) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = "SAF files", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Files")
                        }
                        StitchOverflowMenu(
                            contentDescription = "Chat options",
                            testTag = "chat_more_menu",
                            actions = listOf(
                                StitchMenuAction("Export / Share Transcript", Icons.Outlined.Share, onClick = onExportTranscript),
                                StitchMenuAction("Token & API Breakdown", Icons.Outlined.Toll, onClick = onOpenDashboard),
                                StitchMenuAction("Toggle Voice / Silent Mode", Icons.Outlined.VolumeOff, onClick = onToggleSilentMode),
                                StitchMenuAction("Sync Live Skills Now", Icons.Outlined.CloudSync, onClick = onSyncOtaNow),
                                StitchMenuAction("Clear Chat History", Icons.Outlined.DeleteOutline, isDestructive = true, onClick = onClearChat)
                            )
                        )
                    }
                }
            }

            // Inline SAF Files Search & Summarize Panel (zero storage permission)
            AnimatedVisibility(visible = showFilesPanel) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, ext.divider),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "SAF Files & Photos (Zero-Permission)",
                                style = MaterialTheme.typography.titleSmall
                            )
                            TextButton(onClick = { folderPicker.launch(null) }) {
                                Text(if (prefs.safFolderUri.isBlank()) "Pick Folder" else "Change Folder")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = safSearchQuery,
                                onValueChange = { safSearchQuery = it },
                                placeholder = { Text("Search filename or type...") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onSearchSafFiles(safSearchQuery) },
                                modifier = Modifier.testTag("chat_saf_search_button")
                            ) {
                                Icon(Icons.Outlined.Search, contentDescription = "Search SAF files")
                            }
                        }

                        if (safResults.isEmpty()) {
                            Text(
                                text = if (prefs.safFolderUri.isBlank()) {
                                    "Tap 'Pick Folder' to link a folder via Android SAF — no broad storage permissions required."
                                } else {
                                    "No items loaded yet. Tap search icon to scan folder."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            safResults.take(4).forEach { item ->
                                Surface(
                                    color = ext.surfaceRaised,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = if (item.isImage) Icons.Outlined.PhotoLibrary else Icons.Outlined.Description,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Column {
                                                Text(item.name, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                                Text(
                                                    text = "${(item.sizeBytes / 1024L).coerceAtLeast(1L)} KB",
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Row {
                                            IconButton(onClick = {
                                                onSummarizeSafItem(item)
                                                showFilesPanel = false
                                            }) {
                                                Icon(Icons.Outlined.Summarize, contentDescription = "Summarize file")
                                            }
                                            IconButton(onClick = { onShareSafItem(item) }) {
                                                Icon(Icons.Outlined.Share, contentDescription = "Share file")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = isThinking,
                enter = fadeIn(tween(200)) + expandVertically(),
                exit = fadeOut(tween(150)) + shrinkVertically()
            ) {
                val pulse = rememberInfiniteTransition(label = "chat_thinking_pulse")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    repeat(3) { idx ->
                        val alpha by pulse.animateFloat(
                            initialValue = 0.25f,
                            targetValue = 1f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(550, delayMillis = idx * 160),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "chat_dot_$idx"
                        )
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = alpha))
                        )
                    }
                    Text(
                        text = "${prefs.assistantName} soch raha hai...",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Messages
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (messages.isEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                                                Color.Transparent
                                            )
                                        )
                                    )
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Bolo. Ho jayega.",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Hindi, Hinglish, Urdu, Kannada ya English mein bolein ya type karein. Har reply ke saath live token & cost telemetry aur 3-dot quick actions milenge.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                items(messages, key = { it.id }) { msg ->
                    val isUser = msg.role == "user"
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                fadeInSpec = tween(220),
                                placementSpec = spring()
                            ),
                        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
                    ) {
                        Surface(
                            shape = RoundedCornerShape(
                                topStart = 20.dp,
                                topEnd = 20.dp,
                                bottomStart = if (isUser) 20.dp else 6.dp,
                                bottomEnd = if (isUser) 6.dp else 20.dp
                            ),
                            border = if (isUser) null else BorderStroke(1.dp, ext.divider),
                            color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            modifier = Modifier.widthIn(max = 520.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (!msg.attachmentUri.isNullOrBlank()) {
                                    AsyncImage(
                                        model = Uri.parse(msg.attachmentUri),
                                        contentDescription = msg.attachmentName ?: "Attachment",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(end = 8.dp)
                                            .height(150.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = msg.content,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(top = 2.dp)
                                    )
                                    StitchOverflowMenu(
                                        contentDescription = "Message actions",
                                        testTag = "chat_msg_more_${msg.id}",
                                        tint = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        actions = listOf(
                                            StitchMenuAction("Copy", Icons.Outlined.ContentCopy, onClick = { onCopyMessage(msg.content) }),
                                            StitchMenuAction("Speak Aloud", Icons.Outlined.VolumeUp, onClick = { onSpeakMessage(msg.content) }),
                                            StitchMenuAction("Share", Icons.Outlined.Share, onClick = { onShareMessage(msg.content) }),
                                            StitchMenuAction("Ask Follow-up", Icons.AutoMirrored.Rounded.Reply, onClick = {
                                                inputText = "Iske baare mein aur batao: \"${msg.content.take(70)}\"\n"
                                            }),
                                            StitchMenuAction("Delete Message", Icons.Outlined.DeleteOutline, isDestructive = true, onClick = { onDeleteMessage(msg.id) })
                                        )
                                    )
                                }
                                if (!isUser && !msg.providerUsed.isNullOrBlank()) {
                                    val metaParts = buildList {
                                        add(msg.providerUsed)
                                        if (!msg.modelUsed.isNullOrBlank()) add(msg.modelUsed)
                                        if (msg.tokensUsed > 0) add("${msg.tokensUsed} tok")
                                    }.joinToString(" • ")
                                    Text(
                                        text = metaParts,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = if (msg.tokensUsed > 0) ext.goldAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(bottom = 4.dp)
                                    )
                                }
                            }
                        }

                        if (!msg.toolName.isNullOrBlank() && !msg.toolPromptText.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            ToolConfirmationCard(
                                message = msg,
                                successColor = ext.success,
                                onConfirm = { onConfirmTool(msg) },
                                onCancel = { onCancelTool(msg) }
                            )
                        }
                    }
                }

                if (streamingReply.isNotBlank()) {
                    item(key = "live_streaming_reply") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = tween(180),
                                    placementSpec = spring()
                                ),
                            horizontalAlignment = Alignment.Start
                        ) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .widthIn(max = 520.dp)
                                    .animateContentSize(spring())
                                    .testTag("chat_live_streaming_bubble")
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "$streamingReply ▋",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "LIVE • $effectiveProviderLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Quick Command Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val quickCommands = listOf(
                    "Morning briefing",
                    "Call Ammi",
                    "DND on karo",
                    "Flashlight on",
                    "Search files",
                    "Open WhatsApp",
                    "SMS Ammi Reached safely"
                )
                items(quickCommands) { cmd ->
                    AssistChip(
                        onClick = { onSendMessage(cmd, null, null) },
                        label = { Text(cmd) }
                    )
                }
            }

            // Pending attachment indicator
            if (attachedUri != null) {
                Surface(
                    color = ext.surfaceRaised,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Attached: ${attachedName ?: "item"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        IconButton(
                            onClick = {
                                attachedUri = null
                                attachedName = null
                            }
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove attachment", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Stitch Elevated Input Dock
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.divider),
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.testTag("chat_attach_photo_button")
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = "Attach photo")
                    }

                    IconButton(
                        onClick = { filePicker.launch(arrayOf("*/*")) },
                        modifier = Modifier.testTag("chat_attach_file_button")
                    ) {
                        Icon(Icons.Outlined.Folder, contentDescription = "Attach file")
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = { Text("Bolo ya likho...") },
                        maxLines = 3,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_message_input")
                    )

                    IconButton(
                        onClick = {
                            if (isListening) onStopVoice() else onStartVoice()
                        },
                        modifier = Modifier.testTag("chat_mic_button")
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (isListening) "Stop listening" else "Voice input",
                            tint = if (isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                    }

                    IconButton(
                        onClick = {
                            if (inputText.isNotBlank() || attachedUri != null) {
                                onSendMessage(inputText, attachedUri, attachedName)
                                inputText = ""
                                attachedUri = null
                                attachedName = null
                            }
                        },
                        modifier = Modifier.testTag("chat_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send message",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolConfirmationCard(
    message: ChatMessageEntity,
    successColor: Color,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    val tool = message.toolName?.let { ToolName.fromKey(it) }
    val status = message.toolStatus ?: "pending"
    val borderColor = when (status) {
        "executed" -> successColor
        "failed", "cancelled" -> MaterialTheme.colorScheme.outline
        else -> MaterialTheme.colorScheme.primary
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.6f)),
        modifier = Modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .testTag("tool_confirm_card_${message.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (tool) {
                    ToolName.CALL_CONTACT -> Icon(Icons.Outlined.Call, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    ToolName.SEND_SMS -> Icon(Icons.Outlined.Sms, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    ToolName.SEND_WHATSAPP -> WhatsAppGlyph(tint = successColor)
                    else -> Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                Text(
                    text = message.toolPromptText.orEmpty(),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (status == "pending") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("tool_cancel_${message.id}")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Cancel")
                    }
                    Button(
                        onClick = onConfirm,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("tool_confirm_${message.id}")
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Confirm")
                    }
                }
            } else {
                Text(
                    text = "Status: ${status.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = when (status) {
                        "executed" -> successColor
                        "failed" -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}
