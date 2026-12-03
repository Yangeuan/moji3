package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.ContentPasteGo
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.ai.AiEngineConfigState
import com.example.data.model.ConversationSource
import com.example.data.model.DistillationTemplate
import com.example.data.model.ParsedConversation
import com.example.domain.ConversationLinkFetcher
import com.example.domain.ConversationParser
import com.example.ui.components.AnalysisPreviewPanel
import com.example.ui.components.CompactAiEngineBar
import com.example.ui.components.ErrorRecoveryCard
import com.example.ui.components.ImportPipelineStepperCard
import com.example.ui.components.MultiConversationPickerDialog
import com.example.ui.components.PaperCard
import com.example.ui.components.SourcePill
import com.example.ui.components.VermilionSealBadge
import com.example.ui.theme.LocalMoWuColors
import com.example.viewmodel.ImportChannel
import com.example.viewmodel.ImportUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ImportScreen(
    state: ImportUiState,
    existingSessionTitles: List<String> = emptyList(),
    isLocalMode: Boolean = false,
    aiConfig: AiEngineConfigState = AiEngineConfigState(),
    onSelectAiProfileId: (String?) -> Unit = {},
    onSelectAiModel: (String, String) -> Unit = { _, _ -> },
    onOpenEngineSettings: () -> Unit = {},
    onBack: () -> Unit,
    onSelectChannel: (ImportChannel) -> Unit = {},
    onTextChanged: (String) -> Unit,
    onCleanNoise: () -> Unit = {},
    onParsePastedJson: () -> Unit = {},
    onClearDraft: () -> Unit = {},
    onUrlChanged: (String) -> Unit,
    onImportUrl: () -> Unit,
    onSourceSelected: (ConversationSource) -> Unit,
    onTemplateSelected: (DistillationTemplate) -> Unit = {},
    onCustomPromptChanged: (String) -> Unit = {},
    onImportFileUri: (Uri) -> Unit,
    onAddScreenshots: (List<Uri>) -> Unit,
    onRemoveScreenshot: (Uri) -> Unit,
    onMoveScreenshot: (Int, Int) -> Unit = { _, _ -> },
    onSelectCandidate: (ParsedConversation) -> Unit,
    onBatchImportCandidates: (List<ParsedConversation>) -> Unit,
    onDismissCandidates: () -> Unit,
    onAnalyzeForPreview: () -> Unit,
    onCancelAnalysis: () -> Unit = {},
    onUpdatePreviewMetadata: (String, String) -> Unit = { _, _ -> },
    onTogglePreviewCard: (Int) -> Unit,
    onSelectAllPreviewCards: (Boolean) -> Unit = {},
    onCommitPreview: () -> Unit,
    onDiscardPreview: () -> Unit,
    onStartDistillation: () -> Unit,
    onSessionCreated: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Zero-permission SAF document picker for JSON / Markdown / TXT
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportFileUri(uri)
    }

    // Zero-permission Android Photo Picker for 1–5 screenshots (Google Play policy compliant)
    val screenshotPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        if (uris.isNotEmpty()) onAddScreenshots(uris)
    }

    // Lifecycle-aware smart clipboard detector (refreshes every time user switches back from another app)
    var clipboardCandidate by remember { mutableStateOf<String?>(null) }
    var dismissedClipText by remember { mutableStateOf<String?>(null) }

    fun readClipboardIfUseful() {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
            val isLink = !clipText.isNullOrBlank() && ConversationLinkFetcher.isPrimarilyLinkText(clipText)
            val isJson = !clipText.isNullOrBlank() && (clipText.startsWith("{") || clipText.startsWith("[")) && clipText.length >= 40
            if (!clipText.isNullOrBlank() &&
                (isLink || isJson || clipText.length >= 25) &&
                clipText != state.rawText.trim() &&
                clipText != state.urlInput.trim() &&
                clipText != dismissedClipText
            ) {
                clipboardCandidate = clipText
            }
        } catch (_: Exception) {
            // Clipboard unavailable in background
        }
    }

    LaunchedEffect(Unit) { readClipboardIfUseful() }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                readClipboardIfUseful()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.completedSessionId) {
        val createdId = state.completedSessionId
        if (!createdId.isNullOrBlank()) {
            onSessionCreated(createdId)
        }
    }

    if (state.candidateConversations.isNotEmpty()) {
        MultiConversationPickerDialog(
            candidates = state.candidateConversations,
            onDismiss = onDismissCandidates,
            onPickSingle = onSelectCandidate,
            onBatchImport = onBatchImportCandidates
        )
    }

    var configExpanded by remember { mutableStateOf(false) }
    val previewPkg = state.engineState.preview
    val hasValidText = state.rawText.trim().length >= 20
    val hasValidUrl = state.activeChannel == ImportChannel.LINK &&
        ConversationLinkFetcher.extractFirstUrl(state.urlInput) != null
    val hasScreenshots = state.selectedScreenshotUris.isNotEmpty()
    val canTriggerPrimary = !state.isDistilling && (hasScreenshots || hasValidText || hasValidUrl)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.import_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("import_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    if ((state.rawText.isNotBlank() || state.urlInput.isNotBlank() || hasScreenshots) && !state.isDistilling) {
                        TextButton(
                            onClick = onClearDraft,
                            modifier = Modifier.testTag("import_clear_all_button")
                        ) {
                            Text("清空")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            ImportStickyActionBar(
                state = state,
                isLocalMode = isLocalMode,
                canTriggerPrimary = canTriggerPrimary,
                hasValidUrlOnly = hasValidUrl && !hasValidText && !hasScreenshots,
                onPrimaryAnalyze = {
                    if (hasValidUrl && !hasValidText && !hasScreenshots) {
                        onImportUrl()
                    } else {
                        onAnalyzeForPreview()
                    }
                },
                onQuickDirectSave = {
                    if (hasValidUrl && !hasValidText && !hasScreenshots) {
                        onImportUrl()
                    } else {
                        onStartDistillation()
                    }
                },
                onCancel = onCancelAnalysis,
                onCommitPreview = onCommitPreview
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Compact Active AI Engine Quick Switcher
            CompactAiEngineBar(
                config = aiConfig,
                onSelectProfileId = onSelectAiProfileId,
                onSelectModel = onSelectAiModel,
                onManageClick = onOpenEngineSettings
            )

            // 2. System Share Origin Banner (only when launched via Android Share Sheet)
            val shareOrigin = state.incomingShareOrigin
            if (shareOrigin != null) {
                PaperCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("incoming_share_banner"),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.42f)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            VermilionSealBadge(text = shareOrigin, color = MaterialTheme.colorScheme.secondary)
                            SourcePill(source = state.selectedSource)
                            val cat = state.detectedCategory
                            if (!cat.isNullOrBlank()) {
                                VermilionSealBadge(text = "预分类：$cat", color = MaterialTheme.colorScheme.tertiary)
                            }
                        }
                        Text(
                            text = when {
                                state.isDistilling -> "已接收系统分享，正在自动完成内容清洗与结构化提炼…"
                                previewPkg != null -> "系统分享内容已提炼完成，核对标题与卡片后点击底部按钮存入文库。"
                                else -> "已从系统分享载入内容并自动识别来源与学科分类。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            // 3. Lifecycle-Aware Smart Clipboard Banner
            val clip = clipboardCandidate
            if (clip != null && clip != dismissedClipText && previewPkg == null && !state.isDistilling) {
                val clipIsLink = remember(clip) { ConversationLinkFetcher.isPrimarilyLinkText(clip) }
                val clipIsJson = remember(clip) {
                    (clip.startsWith("{") || clip.startsWith("[")) && clip.length >= 40
                }
                PaperCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (clipIsLink) Icons.Outlined.Link else Icons.Outlined.ContentPasteGo,
                            contentDescription = "读取剪贴板",
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    clipIsLink -> "剪贴板中有对话分享链接"
                                    clipIsJson -> "剪贴板中有 JSON 对话记录"
                                    else -> "剪贴板中有对话文本（${clip.length} 字）"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = clip.take(46).replace("\n", " "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                when {
                                    clipIsLink -> {
                                        onSelectChannel(ImportChannel.LINK)
                                        onUrlChanged(clip)
                                        onImportUrl()
                                    }
                                    clipIsJson -> {
                                        onSelectChannel(ImportChannel.PASTE)
                                        onTextChanged(clip)
                                        onParsePastedJson()
                                    }
                                    else -> {
                                        onSelectChannel(ImportChannel.PASTE)
                                        onTextChanged(clip)
                                    }
                                }
                                dismissedClipText = clip
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("clipboard_quick_paste_button")
                        ) {
                            Text(
                                when {
                                    clipIsLink -> "抓取分析"
                                    clipIsJson -> "解析 JSON"
                                    else -> "一键填入"
                                }
                            )
                        }
                        IconButton(
                            onClick = { dismissedClipText = clip },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "忽略剪贴板提示",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // 4. Live 3-Step Pipeline Progress Stepper (when fetching/distilling)
            if (state.isDistilling) {
                ImportPipelineStepperCard(
                    isFetchingUrl = state.isFetchingUrl,
                    stage = state.engineState.stage,
                    batchCurrent = state.batchCurrent,
                    batchTotal = state.batchTotal,
                    onCancel = onCancelAnalysis
                )
            }

            // 5. Editable Extraction Preview Panel (replaces cluttered input while reviewing)
            if (previewPkg != null && !state.isDistilling) {
                AnalysisPreviewPanel(
                    pkg = previewPkg,
                    existingSessionTitles = existingSessionTitles,
                    onUpdateMetadata = onUpdatePreviewMetadata,
                    onToggleCard = onTogglePreviewCard,
                    onSelectAllCards = onSelectAllPreviewCards,
                    onDiscard = onDiscardPreview
                )
            } else {
                // 6. Focused 4-Channel Switcher (Paste / Link / Screenshot / File)
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_channel_selector")
                ) {
                    ImportChannel.entries.forEachIndexed { idx, channel ->
                        SegmentedButton(
                            selected = state.activeChannel == channel,
                            onClick = { onSelectChannel(channel) },
                            enabled = !state.isDistilling,
                            shape = SegmentedButtonDefaults.itemShape(
                                index = idx,
                                count = ImportChannel.entries.size
                            ),
                            modifier = Modifier.testTag("import_channel_${channel.name.lowercase()}")
                        ) {
                            Text(
                                text = channel.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }

                // 7. Focused Channel Workspace
                when (state.activeChannel) {
                    ImportChannel.PASTE -> PasteChannelWorkspace(
                        state = state,
                        onTextChanged = onTextChanged,
                        onCleanNoise = onCleanNoise,
                        onConvertToLinkFetch = { url ->
                            onSelectChannel(ImportChannel.LINK)
                            onUrlChanged(url)
                            onImportUrl()
                        },
                        onParsePastedJson = onParsePastedJson,
                        onPasteFromClipboard = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                            if (clipText.isNotBlank()) onTextChanged(clipText)
                        }
                    )

                    ImportChannel.LINK -> LinkChannelWorkspace(
                        state = state,
                        onUrlChanged = onUrlChanged,
                        onImportUrl = onImportUrl,
                        onPasteLink = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                            if (clipText.isNotBlank()) onUrlChanged(clipText)
                        },
                        onSwitchToScreenshot = {
                            onSelectChannel(ImportChannel.SCREENSHOT)
                            screenshotPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onSwitchToPaste = { onSelectChannel(ImportChannel.PASTE) }
                    )

                    ImportChannel.SCREENSHOT -> ScreenshotChannelWorkspace(
                        state = state,
                        onPickScreenshots = {
                            screenshotPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onRemoveScreenshot = onRemoveScreenshot,
                        onMoveScreenshot = onMoveScreenshot,
                        onNoteChanged = onTextChanged
                    )

                    ImportChannel.FILE -> FileChannelWorkspace(
                        state = state,
                        onPickFile = {
                            filePicker.launch(
                                arrayOf("application/json", "text/markdown", "text/plain", "*/*")
                            )
                        }
                    )
                }

                // 8. Progressive-Disclosure Compact Config Bar (Source + Template + Custom Instruction)
                CompactImportConfigBar(
                    state = state,
                    expanded = configExpanded,
                    onToggleExpanded = { configExpanded = !configExpanded },
                    onSourceSelected = onSourceSelected,
                    onTemplateSelected = onTemplateSelected,
                    onCustomPromptChanged = onCustomPromptChanged
                )
            }

            // 9. Error Recovery + Smart Link Fallback Actions
            val errorMessage = state.errorMessage
            if (errorMessage != null) {
                ErrorRecoveryCard(
                    message = errorMessage,
                    onRetry = if (canTriggerPrimary) {
                        {
                            if (hasValidUrl && !hasValidText && !hasScreenshots) onImportUrl()
                            else onAnalyzeForPreview()
                        }
                    } else null
                )
                if (state.isLinkFallbackSuggested) {
                    PaperCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f),
                        borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "快捷替代方案（1 秒继续导入）",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        onSelectChannel(ImportChannel.SCREENSHOT)
                                        screenshotPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("fallback_to_screenshot_button"),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("改用截图识图")
                                }
                                OutlinedButton(
                                    onClick = { onSelectChannel(ImportChannel.PASTE) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("fallback_to_paste_button"),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("改用粘贴正文")
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PasteChannelWorkspace(
    state: ImportUiState,
    onTextChanged: (String) -> Unit,
    onCleanNoise: () -> Unit,
    onConvertToLinkFetch: (String) -> Unit,
    onParsePastedJson: () -> Unit,
    onPasteFromClipboard: () -> Unit
) {
    val trimmed = state.rawText.trim()
    val estimatedTurns = remember(trimmed) {
        if (trimmed.isBlank()) 0 else ConversationParser.estimateTurnCount(trimmed)
    }
    val platformLabel = remember(trimmed, state.selectedSource) {
        ConversationParser.detectPlatformLabel(trimmed, state.selectedSource)
    }
    val looksLikeLink = remember(trimmed) {
        trimmed.isNotBlank() && ConversationLinkFetcher.isPrimarilyLinkText(trimmed)
    }
    val looksLikeJson = remember(trimmed) {
        (trimmed.startsWith("{") || trimmed.startsWith("[")) && trimmed.length >= 40
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Quick toolbar above text box
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (trimmed.length >= 20) {
                    VermilionSealBadge(text = platformLabel, color = MaterialTheme.colorScheme.secondary)
                    val cat = state.detectedCategory
                    if (!cat.isNullOrBlank()) {
                        VermilionSealBadge(text = cat, color = MaterialTheme.colorScheme.tertiary)
                    }
                } else {
                    Text(
                        text = "直接粘贴任意 AI 对话记录",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                TextButton(
                    onClick = onPasteFromClipboard,
                    enabled = !state.isDistilling,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.testTag("paste_toolbar_clipboard_btn")
                ) {
                    Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("粘贴")
                }
                if (trimmed.length >= 20) {
                    TextButton(
                        onClick = onCleanNoise,
                        enabled = !state.isDistilling,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.testTag("paste_toolbar_clean_btn")
                    ) {
                        Icon(Icons.Outlined.CleaningServices, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("去噪")
                    }
                }
            }
        }

        // Smart inline detection banners when user pasted a URL or raw JSON into text box
        if (looksLikeLink) {
            val url = ConversationLinkFetcher.extractFirstUrl(trimmed).orEmpty()
            Surface(
                onClick = { onConvertToLinkFetch(url) },
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Link, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                    Text(
                        text = "检测到这是一条网页/分享链接，点此自动抓取正文并分析 →",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else if (looksLikeJson) {
            Surface(
                onClick = onParsePastedJson,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.UploadFile, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text(
                        text = "检测到 JSON 格式导出记录，点此解析对话列表 →",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        OutlinedTextField(
            value = state.rawText,
            onValueChange = onTextChanged,
            enabled = !state.isDistilling,
            placeholder = { Text(stringResource(R.string.import_paste_placeholder)) },
            supportingText = {
                Text(
                    text = if (trimmed.isBlank()) {
                        "支持 ChatGPT、DeepSeek、Claude、Gemini、Kimi、豆包等任意对话文本"
                    } else if (trimmed.length > 24_000) {
                        "已输入 ${trimmed.length} 字（约 $estimatedTurns 轮）· 超长对话将智能保留首尾与关键追问"
                    } else {
                        "已输入 ${trimmed.length} 字 · 预估约 $estimatedTurns 轮对话"
                    }
                )
            },
            minLines = 7,
            maxLines = 13,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("import_transcript_input")
        )
    }
}

@Composable
private fun LinkChannelWorkspace(
    state: ImportUiState,
    onUrlChanged: (String) -> Unit,
    onImportUrl: () -> Unit,
    onPasteLink: () -> Unit,
    onSwitchToScreenshot: () -> Unit,
    onSwitchToPaste: () -> Unit
) {
    PaperCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Link, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Text("粘贴分享链接自动抓取", style = MaterialTheme.typography.titleMedium)
                }
                TextButton(
                    onClick = onPasteLink,
                    enabled = !state.isDistilling,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("粘贴链接")
                }
            }

            OutlinedTextField(
                value = state.urlInput,
                onValueChange = onUrlChanged,
                enabled = !state.isDistilling,
                placeholder = { Text("https://chatgpt.com/share/… 或 DeepSeek / 知识网页链接") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("import_url_input")
            )

            Text(
                text = "提示：若遇到需登录校验的私密分享页，也可随时切换「截图识图」或「粘贴文本」。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onImportUrl,
                    enabled = !state.isDistilling && state.urlInput.trim().isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("import_url_fetch_button")
                ) {
                    if (state.isFetchingUrl) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("正在抓取…")
                    } else {
                        Text("抓取正文并开始分析")
                    }
                }
            }

            if (state.rawText.isNotBlank()) {
                HorizontalDivider(color = LocalMoWuColors.current.hairlineBorder)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "已抓取正文（${state.rawText.length} 字）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    TextButton(onClick = onSwitchToPaste) {
                        Text("查看/编辑正文")
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = onSwitchToScreenshot,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                    ) {
                        Text("打不开链接？改用截图识图 →")
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenshotChannelWorkspace(
    state: ImportUiState,
    onPickScreenshots: () -> Unit,
    onRemoveScreenshot: (Uri) -> Unit,
    onMoveScreenshot: (Int, Int) -> Unit,
    onNoteChanged: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaperCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.Image, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = "多模态对话截图识图 (${state.selectedScreenshotUris.size}/5)",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
                Text(
                    text = "无需复制文字，直接选取 1～5 张聊天长截图或分页截图；支持左右调整阅读顺序，AI 按序识别公式、代码与追问脉络。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = onPickScreenshots,
                    enabled = !state.isDistilling && state.selectedScreenshotUris.size < 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("import_screenshot_picker_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (state.selectedScreenshotUris.isEmpty()) "从相册选取对话截图（最多 5 张）"
                        else "继续添加截图（还可添加 ${5 - state.selectedScreenshotUris.size} 张）"
                    )
                }
            }
        }

        if (state.selectedScreenshotUris.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(state.selectedScreenshotUris, key = { _, uri -> uri.toString() }) { idx, uri ->
                    ScreenshotThumbnailTile(
                        index = idx,
                        total = state.selectedScreenshotUris.size,
                        uri = uri,
                        enabled = !state.isDistilling,
                        onMoveLeft = { onMoveScreenshot(idx, -1) },
                        onMoveRight = { onMoveScreenshot(idx, 1) },
                        onRemove = { onRemoveScreenshot(uri) }
                    )
                }
            }
        }

        OutlinedTextField(
            value = state.rawText,
            onValueChange = onNoteChanged,
            enabled = !state.isDistilling,
            label = { Text("补充背景或关注问题（选填）") },
            placeholder = { Text("例如：重点帮我梳理第 2 张图里的公式推导与易错点…") },
            minLines = 2,
            maxLines = 4,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun FileChannelWorkspace(
    state: ImportUiState,
    onPickFile: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaperCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.UploadFile, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("导入对话导出文件", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "支持 ChatGPT 官方 conversations.json、DeepSeek / Claude JSON 导出包（支持搜索、按轮次排序与最多 5 篇一键批量提炼），以及 Markdown / TXT 笔记。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = onPickFile,
                    enabled = !state.isDistilling,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("import_file_picker_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("选择 JSON / Markdown / TXT 文件")
                }
            }
        }

        PaperCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "更快的手机跨应用直传技巧",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "在 ChatGPT、DeepSeek、Kimi、浏览器或微信里选中文字/链接/截图，点击系统「分享」→ 选择「墨悟」，即可免切页面直接触发提炼。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompactImportConfigBar(
    state: ImportUiState,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSourceSelected: (ConversationSource) -> Unit,
    onTemplateSelected: (DistillationTemplate) -> Unit,
    onCustomPromptChanged: (String) -> Unit
) {
    PaperCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("distillation_template_card"),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = onToggleExpanded
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "${state.selectedSource.label} · ${state.selectedTemplate.label}" +
                                if (state.customPromptNote.isNotBlank()) " · 已设自定义侧重" else "",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = state.selectedTemplate.tagline,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "收起提炼设置" else "展开提炼设置",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = LocalMoWuColors.current.hairlineBorder)

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("对话来源归档", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ConversationSource.entries.forEach { src ->
                                FilterChip(
                                    selected = state.selectedSource == src,
                                    onClick = { onSourceSelected(src) },
                                    enabled = !state.isDistilling,
                                    label = { Text(src.label) },
                                    modifier = Modifier.testTag("source_chip_${src.name.lowercase()}")
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("提炼模板与研习风格", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            DistillationTemplate.entries.forEach { tpl ->
                                FilterChip(
                                    selected = state.selectedTemplate == tpl,
                                    onClick = { onTemplateSelected(tpl) },
                                    enabled = !state.isDistilling,
                                    label = { Text(tpl.label) },
                                    modifier = Modifier.testTag("template_chip_${tpl.name.lowercase()}")
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = state.customPromptNote,
                        onValueChange = onCustomPromptChanged,
                        enabled = !state.isDistilling,
                        label = { Text("自定义提炼指令（选填）") },
                        placeholder = { Text("例如：多给底层对比、面试高频追问或代码边界坑点…") },
                        maxLines = 3,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_prompt_note_input")
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportStickyActionBar(
    state: ImportUiState,
    isLocalMode: Boolean,
    canTriggerPrimary: Boolean,
    hasValidUrlOnly: Boolean,
    onPrimaryAnalyze: () -> Unit,
    onQuickDirectSave: () -> Unit,
    onCancel: () -> Unit,
    onCommitPreview: () -> Unit
) {
    val previewPkg = state.engineState.preview
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
        ) {
            HorizontalDivider(color = LocalMoWuColors.current.hairlineBorder)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    state.isDistilling -> {
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("sticky_cancel_analysis_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("正在分析中… 点击可取消")
                        }
                    }

                    previewPkg != null -> {
                        Button(
                            onClick = onCommitPreview,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("commit_preview_to_cloud_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            val targetLabel = if (isLocalMode) "本机文库" else "云端文库"
                            Text(
                                text = "确认存入$targetLabel（${previewPkg.selectedCardIndices.size} 张卡 · ${previewPkg.result.feynmanRubrics.size} 套费曼）",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    else -> {
                        Button(
                            onClick = onPrimaryAnalyze,
                            enabled = canTriggerPrimary,
                            modifier = Modifier
                                .weight(1.45f)
                                .height(52.dp)
                                .testTag("analyze_preview_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when {
                                    hasValidUrlOnly -> "抓取并预览"
                                    state.selectedScreenshotUris.isNotEmpty() -> "识图并预览"
                                    else -> "提炼并预览"
                                },
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        OutlinedButton(
                            onClick = onQuickDirectSave,
                            enabled = canTriggerPrimary,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("start_distillation_button"),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text(
                                text = "直接入库",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenshotThumbnailTile(
    index: Int,
    total: Int,
    uri: Uri,
    enabled: Boolean,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, uri) {
        value = withContext(Dispatchers.IO) {
            try {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)?.asImageBitmap()
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(width = 92.dp, height = 116.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap!!,
                    contentDescription = "已选对话截图第 ${index + 1} 张",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Image,
                    contentDescription = "截图预览",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(28.dp)
                )
            }
            // Sequence badge
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(5.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.86f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "#${index + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
            if (enabled) {
                Surface(
                    onClick = onRemove,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(24.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "移除第 ${index + 1} 张截图",
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        if (enabled && total > 1) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onMoveLeft,
                    enabled = index > 0,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                        contentDescription = "左移截图顺序",
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(
                    onClick = onMoveRight,
                    enabled = index < total - 1,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = "右移截图顺序",
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
