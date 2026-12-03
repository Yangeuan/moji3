package com.example.viewmodel

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiDistillationService
import com.example.data.model.ConversationSource
import com.example.data.model.DailyStudyLog
import com.example.data.model.DistillationTemplate
import com.example.data.model.FeynmanAttempt
import com.example.data.model.FeynmanCheckCriterion
import com.example.data.model.FeynmanEvaluationResult
import com.example.data.model.Flashcard
import com.example.data.model.MisconceptionItem
import com.example.data.model.NoteSection
import com.example.data.model.ParsedConversation
import com.example.data.model.QuizQuestion
import com.example.data.model.SocraticMessage
import com.example.data.model.StudySession
import com.example.data.model.UiState
import com.example.data.repository.LearningRepositoryContract
import com.example.domain.ConversationLinkFetcher
import com.example.domain.ConversationParser
import com.example.domain.LinkNeedsFallbackException
import com.example.domain.ReviewRating
import com.example.share.IncomingSharePayload
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "MoWuViewModel"
private const val STOP_TIMEOUT_MS = 5000L

enum class ImportChannel(val label: String) {
    PASTE("粘贴文本"),
    LINK("分享链接"),
    SCREENSHOT("截图识图"),
    FILE("文件导入")
}

data class ImportUiState(
    val activeChannel: ImportChannel = ImportChannel.PASTE,
    val rawText: String = "",
    val urlInput: String = "",
    val isFetchingUrl: Boolean = false,
    val isLinkFallbackSuggested: Boolean = false,
    val titleHint: String = "",
    val selectedSource: ConversationSource = ConversationSource.DEEPSEEK,
    val selectedTemplate: DistillationTemplate = DistillationTemplate.GENERAL,
    val customPromptNote: String = "",
    val selectedScreenshotUris: List<Uri> = emptyList(),
    val candidateConversations: List<ParsedConversation> = emptyList(),
    val incomingShareOrigin: String? = null,
    val detectedCategory: String? = null,
    val engineState: AnalysisEngineState = AnalysisEngineState(),
    val fileErrorMessage: String? = null
) {
    val isDistilling: Boolean get() = engineState.isRunning || isFetchingUrl
    val progressStepIndex: Int get() = engineState.stage.stepIndex
    val batchCurrent: Int get() = engineState.batchCurrent
    val batchTotal: Int get() = engineState.batchTotal
    val completedSessionId: String? get() = engineState.completedSessionId
    val errorMessage: String? get() = fileErrorMessage ?: engineState.errorMessage
}

data class FeynmanLabState(
    val sessionId: String = "",
    val conceptTitle: String = "",
    val referenceContext: String = "",
    val activeRubric: FeynmanCheckCriterion? = null,
    val availableRubrics: List<FeynmanCheckCriterion> = emptyList(),
    val userExplanation: String = "",
    val isEvaluating: Boolean = false,
    val latestResult: FeynmanEvaluationResult? = null,
    val errorMessage: String? = null
)

data class SocraticCoachState(
    val sessionId: String = "",
    val sessionTitle: String = "",
    val sessionSummary: String = "",
    val messages: List<SocraticMessage> = emptyList(),
    val streamingReply: String = "",
    val draftInput: String = "",
    val isStreaming: Boolean = false,
    val isSavingInsight: Boolean = false,
    val errorMessage: String? = null
)

class MoWuViewModel(
    private val repository: LearningRepositoryContract,
    private val aiService: AiDistillationService,
    val currentUserId: String,
    val isLocalMode: Boolean = false
) : ViewModel() {

    val sessionsState: StateFlow<UiState<List<StudySession>>> =
        repository.observeSessions(currentUserId).toUiStateFlow("加载研习文库失败")

    val flashcardsState: StateFlow<UiState<List<Flashcard>>> =
        repository.observeFlashcards(currentUserId).toUiStateFlow("加载知识卡片失败")

    val quizzesState: StateFlow<UiState<List<QuizQuestion>>> =
        repository.observeQuizQuestions(currentUserId).toUiStateFlow("加载随堂测验失败")

    val misconceptionsState: StateFlow<UiState<List<MisconceptionItem>>> =
        repository.observeMisconceptions(currentUserId).toUiStateFlow("加载误区档案失败")

    val feynmanAttemptsState: StateFlow<UiState<List<FeynmanAttempt>>> =
        repository.observeFeynmanAttempts(currentUserId).toUiStateFlow("加载费曼记录失败")

    val dailyLogsState: StateFlow<UiState<List<DailyStudyLog>>> =
        repository.observeDailyLogs(currentUserId).toUiStateFlow("加载研习日历失败")

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    // Dedicated ViewModel-layer Firebase AI Conversation Analysis Engine
    val analysisEngine: ConversationAnalysisEngine = ConversationAnalysisEngine(
        aiService = aiService,
        repository = repository,
        currentUserId = currentUserId,
        isLocalMode = isLocalMode,
        scope = viewModelScope,
        onNotify = ::showMessage
    )

    private val _importDraft = MutableStateFlow(ImportUiState())
    private var activeUrlFetchJob: Job? = null

    val importState: StateFlow<ImportUiState> = combine(
        _importDraft,
        analysisEngine.state
    ) { draft, engine ->
        draft.copy(engineState = engine)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = ImportUiState()
    )

    private val _feynmanState = MutableStateFlow(FeynmanLabState())
    val feynmanState: StateFlow<FeynmanLabState> = _feynmanState.asStateFlow()

    private val _socraticState = MutableStateFlow(SocraticCoachState())
    val socraticState: StateFlow<SocraticCoachState> = _socraticState.asStateFlow()

    private val _isGeneratingBonusQuiz = MutableStateFlow(false)
    val isGeneratingBonusQuiz: StateFlow<Boolean> = _isGeneratingBonusQuiz.asStateFlow()

    private fun <T> Flow<List<T>>.toUiStateFlow(fallbackError: String): StateFlow<UiState<List<T>>> =
        this.map<List<T>, UiState<List<T>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, fallbackError, rootError)
                emit(UiState.Error(rootError.localizedMessage ?: fallbackError))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    // --- Import Draft & Analysis Engine Orchestration ---

    fun applyDefaultSource(source: ConversationSource) {
        if (_importDraft.value.rawText.isBlank() && _importDraft.value.selectedScreenshotUris.isEmpty()) {
            _importDraft.update { it.copy(selectedSource = source) }
        }
    }

    fun applyDefaultTemplatePreferences(template: DistillationTemplate, customNote: String) {
        if (_importDraft.value.rawText.isBlank() && _importDraft.value.selectedScreenshotUris.isEmpty()) {
            _importDraft.update {
                it.copy(
                    selectedTemplate = template,
                    customPromptNote = customNote
                )
            }
        }
    }

    fun selectDistillationTemplate(template: DistillationTemplate) {
        _importDraft.update { it.copy(selectedTemplate = template) }
    }

    fun updateCustomPromptNote(note: String) {
        _importDraft.update { it.copy(customPromptNote = note.take(300)) }
    }

    fun selectImportChannel(channel: ImportChannel) {
        _importDraft.update {
            it.copy(
                activeChannel = channel,
                fileErrorMessage = null,
                isLinkFallbackSuggested = false
            )
        }
    }

    fun cleanImportDraftNoise() {
        val current = _importDraft.value.rawText
        if (current.isBlank()) return
        val cleaned = ConversationParser.cleanTranscriptNoise(current)
        val savedChars = (current.length - cleaned.length).coerceAtLeast(0)
        _importDraft.update { it.copy(rawText = cleaned, fileErrorMessage = null) }
        if (savedChars > 0) {
            showMessage("已清洗冗余按钮与空行，精简 $savedChars 字")
        } else {
            showMessage("对话正文已很干净，无需额外清洗")
        }
    }

    fun parsePastedJsonDraft() {
        val current = _importDraft.value.rawText.trim()
        if (current.isBlank()) return
        viewModelScope.launch {
            val parsedList = withContext(Dispatchers.Default) {
                ConversationParser.parseContent(current, "pasted.json")
            }
            when {
                parsedList.isEmpty() -> showMessage("未能从剪贴内容识别出对话 JSON 结构")
                parsedList.size == 1 -> {
                    val single = parsedList.first()
                    _importDraft.update {
                        it.copy(
                            activeChannel = ImportChannel.PASTE,
                            rawText = single.transcript,
                            titleHint = single.title,
                            selectedSource = single.source,
                            detectedCategory = ConversationParser.classifyQuickCategory(single.transcript, single.title),
                            fileErrorMessage = null
                        )
                    }
                    showMessage("已提取对话「${single.title.take(22)}」（约 ${single.turnCount} 轮）")
                }
                else -> {
                    _importDraft.update {
                        it.copy(
                            candidateConversations = parsedList.take(80),
                            fileErrorMessage = null
                        )
                    }
                }
            }
        }
    }

    fun clearImportDraft() {
        analysisEngine.discardPreview()
        _importDraft.update {
            it.copy(
                rawText = "",
                urlInput = "",
                titleHint = "",
                selectedScreenshotUris = emptyList(),
                incomingShareOrigin = null,
                detectedCategory = null,
                fileErrorMessage = null,
                isLinkFallbackSuggested = false
            )
        }
    }

    fun cancelImportAnalysis() {
        if (_importDraft.value.isFetchingUrl) {
            activeUrlFetchJob?.cancel()
            activeUrlFetchJob = null
            _importDraft.update { it.copy(isFetchingUrl = false) }
            showMessage("已取消链接抓取")
        }
        analysisEngine.cancelAnalysis()
    }

    fun updateImportText(text: String) {
        val detected = if (text.length >= 20 && _importDraft.value.rawText.isEmpty()) {
            ConversationParser.detectSource(text)
        } else {
            _importDraft.value.selectedSource
        }
        val quickCategory = if (text.length >= 30) {
            ConversationParser.classifyQuickCategory(text, _importDraft.value.titleHint)
        } else {
            null
        }
        analysisEngine.clearError()
        _importDraft.update {
            it.copy(
                rawText = text,
                selectedSource = detected,
                detectedCategory = quickCategory ?: it.detectedCategory,
                fileErrorMessage = null,
                isLinkFallbackSuggested = false
            )
        }
    }

    fun updateImportUrl(url: String) {
        analysisEngine.clearError()
        _importDraft.update {
            it.copy(
                urlInput = url,
                fileErrorMessage = null,
                isLinkFallbackSuggested = false
            )
        }
    }

    fun importFromUrl(
        contentResolver: ContentResolver,
        urlOverride: String? = null,
        autoAnalyze: Boolean = true,
        previewBeforeSave: Boolean = true,
        shareOriginLabel: String? = null
    ) {
        val candidateInput = (urlOverride ?: _importDraft.value.urlInput).trim()
        if (candidateInput.isBlank()) {
            _importDraft.update {
                it.copy(
                    activeChannel = ImportChannel.LINK,
                    fileErrorMessage = "请先粘贴对话分享链接（支持 ChatGPT / DeepSeek / 网页链接）。"
                )
            }
            return
        }
        if (_importDraft.value.isFetchingUrl || analysisEngine.state.value.isRunning) return

        analysisEngine.discardPreview()
        _importDraft.update {
            it.copy(
                activeChannel = ImportChannel.LINK,
                urlInput = candidateInput,
                isFetchingUrl = true,
                isLinkFallbackSuggested = false,
                incomingShareOrigin = shareOriginLabel ?: it.incomingShareOrigin,
                fileErrorMessage = null
            )
        }

        activeUrlFetchJob?.cancel()
        activeUrlFetchJob = viewModelScope.launch {
            val result = ConversationLinkFetcher.fetchConversationFromUrl(candidateInput)
            result.fold(
                onSuccess = { parsed ->
                    val quickCategory = ConversationParser.classifyQuickCategory(parsed.transcript, parsed.title)
                    _importDraft.update {
                        it.copy(
                            isFetchingUrl = false,
                            isLinkFallbackSuggested = false,
                            rawText = parsed.transcript,
                            titleHint = parsed.title,
                            selectedSource = parsed.source,
                            selectedScreenshotUris = emptyList(),
                            candidateConversations = emptyList(),
                            incomingShareOrigin = shareOriginLabel ?: "对话链接抓取导入",
                            detectedCategory = quickCategory,
                            fileErrorMessage = null
                        )
                    }
                    if (autoAnalyze && parsed.transcript.trim().length >= 20) {
                        showMessage("已成功读取链接对话（${parsed.source.label} · 预分类：$quickCategory），正在启动 AI 分析…")
                        val curDraft = _importDraft.value
                        analysisEngine.analyzeInput(
                            rawText = parsed.transcript,
                            titleHint = parsed.title,
                            source = parsed.source,
                            screenshotUris = emptyList(),
                            contentResolver = contentResolver,
                            previewBeforeSave = previewBeforeSave,
                            template = curDraft.selectedTemplate,
                            customPromptNote = curDraft.customPromptNote
                        )
                    } else {
                        showMessage("已抓取链接正文「${parsed.title.take(24)}」，点击下方按钮即可提炼。")
                    }
                },
                onFailure = { err ->
                    _importDraft.update {
                        it.copy(
                            isFetchingUrl = false,
                            isLinkFallbackSuggested = err is LinkNeedsFallbackException,
                            fileErrorMessage = err.localizedMessage ?: "无法读取该分享链接，请改用复制正文或截图识图导入。"
                        )
                    }
                }
            )
        }
    }

    /**
     * Receives a structured share payload from the Android System Share Intent Receiver
     * (ACTION_SEND / ACTION_SEND_MULTIPLE / ACTION_PROCESS_TEXT / ACTION_VIEW), classifies source & initial
     * topic domain, and automatically triggers link fetching or [ConversationAnalysisEngine] for deep analysis.
     */
    fun receiveSharedPayloadAndAnalyze(
        payload: IncomingSharePayload,
        contentResolver: ContentResolver
    ) {
        analysisEngine.discardPreview()

        // Branch 0: Shared conversation URL link (from ChatGPT / DeepSeek / Browser / WeChat / other apps)
        if (!payload.sharedUrl.isNullOrBlank() && payload.sharedFileUri == null && payload.sharedImageUris.isEmpty()) {
            _importDraft.update {
                it.copy(
                    urlInput = payload.sharedUrl,
                    titleHint = payload.subjectHint,
                    selectedSource = payload.detectedSource,
                    selectedScreenshotUris = emptyList(),
                    incomingShareOrigin = payload.originLabel,
                    detectedCategory = payload.detectedCategory,
                    fileErrorMessage = null
                )
            }
            showMessage("已接收「${payload.originLabel}」，正在自动抓取网页对话并分析…")
            importFromUrl(
                contentResolver = contentResolver,
                urlOverride = payload.sharedUrl,
                autoAnalyze = payload.autoAnalyze,
                previewBeforeSave = true,
                shareOriginLabel = payload.originLabel
            )
            return
        }

        // Branch 1: Shared JSON / Markdown / TXT file via EXTRA_STREAM
        if (payload.sharedFileUri != null) {
            _importDraft.update {
                it.copy(
                    rawText = payload.sharedText,
                    titleHint = payload.subjectHint,
                    selectedSource = payload.detectedSource,
                    selectedScreenshotUris = emptyList(),
                    incomingShareOrigin = payload.originLabel,
                    detectedCategory = payload.detectedCategory,
                    fileErrorMessage = null
                )
            }
            importFileFromUri(
                contentResolver = contentResolver,
                uri = payload.sharedFileUri,
                autoAnalyzeIfSingle = payload.autoAnalyze,
                shareOriginLabel = payload.originLabel
            )
            return
        }

        // Branch 2: Shared conversation screenshots (1..5 images)
        if (payload.sharedImageUris.isNotEmpty()) {
            val uris = payload.sharedImageUris.distinct().take(5)
            _importDraft.update {
                it.copy(
                    activeChannel = ImportChannel.SCREENSHOT,
                    rawText = payload.sharedText,
                    titleHint = payload.subjectHint,
                    selectedSource = payload.detectedSource,
                    selectedScreenshotUris = uris,
                    candidateConversations = emptyList(),
                    incomingShareOrigin = payload.originLabel,
                    detectedCategory = payload.detectedCategory,
                    fileErrorMessage = null
                )
            }
            showMessage("已通过「${payload.originLabel}」接收 ${uris.size} 张截图，正在自动分析与分类…")
            if (payload.autoAnalyze) {
                val curDraft = _importDraft.value
                analysisEngine.analyzeInput(
                    rawText = payload.sharedText,
                    titleHint = payload.subjectHint,
                    source = payload.detectedSource,
                    screenshotUris = uris,
                    contentResolver = contentResolver,
                    previewBeforeSave = true,
                    template = curDraft.selectedTemplate,
                    customPromptNote = curDraft.customPromptNote
                )
            }
            return
        }

        // Branch 3: Shared plain/markdown conversation text or ACTION_PROCESS_TEXT selection
        val parsed = ConversationParser.parseContent(payload.sharedText)
        val first = parsed.firstOrNull()
        val resolvedTranscript = first?.transcript ?: payload.sharedText
        val resolvedTitle = payload.subjectHint.ifBlank { first?.title.orEmpty() }
        val resolvedSource = if (payload.detectedSource != ConversationSource.OTHER) {
            payload.detectedSource
        } else {
            first?.source ?: ConversationParser.detectSource(resolvedTranscript)
        }
        val resolvedCategory = ConversationParser.classifyQuickCategory(resolvedTranscript, resolvedTitle)

        _importDraft.update {
            it.copy(
                activeChannel = ImportChannel.PASTE,
                rawText = resolvedTranscript,
                titleHint = resolvedTitle,
                selectedSource = resolvedSource,
                selectedScreenshotUris = emptyList(),
                candidateConversations = emptyList(),
                incomingShareOrigin = payload.originLabel,
                detectedCategory = resolvedCategory,
                fileErrorMessage = null
            )
        }

        if (payload.autoAnalyze && resolvedTranscript.trim().length >= 20) {
            showMessage("已接收${payload.originLabel}（${resolvedSource.label} · 预分类：$resolvedCategory），自动启动 AI 引擎分析…")
            val curDraft = _importDraft.value
            analysisEngine.analyzeInput(
                rawText = resolvedTranscript,
                titleHint = resolvedTitle,
                source = resolvedSource,
                screenshotUris = emptyList(),
                contentResolver = contentResolver,
                previewBeforeSave = true,
                template = curDraft.selectedTemplate,
                customPromptNote = curDraft.customPromptNote
            )
        } else {
            showMessage("已接收分享片段（当前不足 20 字），补充上下文后点击分析即可提炼。")
        }
    }

    fun dismissIncomingShareBanner() {
        _importDraft.update { it.copy(incomingShareOrigin = null, detectedCategory = null) }
    }

    fun selectImportSource(source: ConversationSource) {
        _importDraft.update { it.copy(selectedSource = source) }
    }

    fun addScreenshotUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        analysisEngine.clearError()
        _importDraft.update { current ->
            val merged = (current.selectedScreenshotUris + uris).distinct().take(5)
            current.copy(
                activeChannel = ImportChannel.SCREENSHOT,
                selectedScreenshotUris = merged,
                fileErrorMessage = null,
                isLinkFallbackSuggested = false
            )
        }
    }

    fun removeScreenshotUri(uri: Uri) {
        _importDraft.update { current ->
            current.copy(selectedScreenshotUris = current.selectedScreenshotUris.filterNot { it == uri })
        }
    }

    fun moveScreenshotUri(index: Int, delta: Int) {
        _importDraft.update { current ->
            val list = current.selectedScreenshotUris.toMutableList()
            val target = index + delta
            if (index !in list.indices || target !in list.indices) return@update current
            val item = list.removeAt(index)
            list.add(target, item)
            current.copy(selectedScreenshotUris = list)
        }
    }

    fun clearImportCompleted() {
        val prev = _importDraft.value
        _importDraft.value = ImportUiState(
            selectedSource = prev.selectedSource,
            selectedTemplate = prev.selectedTemplate,
            customPromptNote = prev.customPromptNote
        )
        analysisEngine.clearCompleted()
    }

    fun dismissCandidatePicker() {
        _importDraft.update { it.copy(candidateConversations = emptyList()) }
    }

    fun pickCandidateConversation(candidate: ParsedConversation) {
        analysisEngine.discardPreview()
        _importDraft.update {
            it.copy(
                activeChannel = ImportChannel.PASTE,
                rawText = candidate.transcript,
                titleHint = candidate.title,
                selectedSource = candidate.source,
                detectedCategory = ConversationParser.classifyQuickCategory(candidate.transcript, candidate.title),
                candidateConversations = emptyList(),
                fileErrorMessage = null
            )
        }
        showMessage("已载入对话「${candidate.title.take(24)}」（约 ${candidate.turnCount} 轮）")
    }

    fun batchImportCandidates(selected: List<ParsedConversation>) {
        if (selected.isEmpty()) return
        if (selected.size == 1) {
            pickCandidateConversation(selected.first())
            return
        }
        val curDraft = _importDraft.value
        _importDraft.update { it.copy(candidateConversations = emptyList(), fileErrorMessage = null) }
        analysisEngine.runBatchQueue(
            selected = selected,
            template = curDraft.selectedTemplate,
            customPromptNote = curDraft.customPromptNote
        )
    }

    fun importFileFromUri(
        contentResolver: ContentResolver,
        uri: Uri,
        autoAnalyzeIfSingle: Boolean = false,
        shareOriginLabel: String? = null
    ) {
        viewModelScope.launch {
            try {
                val (fileName, rawContent) = withContext(Dispatchers.IO) {
                    val name = queryFileName(contentResolver, uri)
                    val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                        val buffer = CharArray(750_000)
                        val count = reader.read(buffer)
                        if (count > 0) String(buffer, 0, count) else ""
                    }.orEmpty()
                    name to text
                }

                if (rawContent.isBlank()) {
                    _importDraft.update { it.copy(fileErrorMessage = "所选文件内容为空，请选择有效的 JSON、Markdown 或文本文件。") }
                    return@launch
                }

                val parsedList = withContext(Dispatchers.Default) {
                    ConversationParser.parseContent(rawContent, fileName)
                }

                when {
                    parsedList.isEmpty() -> {
                        _importDraft.update { it.copy(fileErrorMessage = "未能从文件中识别出有效对话内容，请检查文件格式。") }
                    }
                    parsedList.size == 1 -> {
                        val single = parsedList.first()
                        val quickCategory = ConversationParser.classifyQuickCategory(single.transcript, single.title)
                        _importDraft.update {
                            it.copy(
                                rawText = single.transcript,
                                titleHint = single.title,
                                selectedSource = single.source,
                                candidateConversations = emptyList(),
                                incomingShareOrigin = shareOriginLabel ?: it.incomingShareOrigin,
                                detectedCategory = quickCategory,
                                fileErrorMessage = null
                            )
                        }
                        if (autoAnalyzeIfSingle && single.transcript.trim().length >= 20) {
                            showMessage("已读取分享文件（${single.source.label} · 预分类：$quickCategory），自动启动 AI 引擎分析…")
                            val curDraft = _importDraft.value
                            analysisEngine.analyzeInput(
                                rawText = single.transcript,
                                titleHint = single.title,
                                source = single.source,
                                screenshotUris = emptyList(),
                                contentResolver = contentResolver,
                                previewBeforeSave = true,
                                template = curDraft.selectedTemplate,
                                customPromptNote = curDraft.customPromptNote
                            )
                        } else {
                            showMessage("已载入对话「${single.title.take(24)}」（约 ${single.turnCount} 轮）")
                        }
                    }
                    else -> {
                        _importDraft.update {
                            it.copy(
                                candidateConversations = parsedList.take(80),
                                fileErrorMessage = null
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to import file", e)
                _importDraft.update {
                    it.copy(fileErrorMessage = "读取文件失败：${e.localizedMessage ?: "未知错误"}")
                }
            }
        }
    }

    private fun queryFileName(contentResolver: ContentResolver, uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            uri.lastPathSegment
        }
    }

    fun analyzeForPreview(contentResolver: ContentResolver) {
        val draft = _importDraft.value
        _importDraft.update { it.copy(fileErrorMessage = null) }
        if (draft.selectedScreenshotUris.isEmpty() && ConversationLinkFetcher.isPrimarilyLinkText(draft.rawText)) {
            importFromUrl(
                contentResolver = contentResolver,
                urlOverride = draft.rawText.trim(),
                autoAnalyze = true,
                previewBeforeSave = true
            )
            return
        }
        analysisEngine.analyzeInput(
            rawText = draft.rawText,
            titleHint = draft.titleHint,
            source = draft.selectedSource,
            screenshotUris = draft.selectedScreenshotUris,
            contentResolver = contentResolver,
            previewBeforeSave = true,
            template = draft.selectedTemplate,
            customPromptNote = draft.customPromptNote
        )
    }

    fun startDistillation(contentResolver: ContentResolver) {
        val draft = _importDraft.value
        _importDraft.update { it.copy(fileErrorMessage = null) }
        if (draft.selectedScreenshotUris.isEmpty() && ConversationLinkFetcher.isPrimarilyLinkText(draft.rawText)) {
            importFromUrl(
                contentResolver = contentResolver,
                urlOverride = draft.rawText.trim(),
                autoAnalyze = true,
                previewBeforeSave = false
            )
            return
        }
        analysisEngine.analyzeInput(
            rawText = draft.rawText,
            titleHint = draft.titleHint,
            source = draft.selectedSource,
            screenshotUris = draft.selectedScreenshotUris,
            contentResolver = contentResolver,
            previewBeforeSave = false,
            template = draft.selectedTemplate,
            customPromptNote = draft.customPromptNote
        )
    }

    fun togglePreviewFlashcard(index: Int) {
        analysisEngine.togglePreviewFlashcard(index)
    }

    fun setAllPreviewCardsSelected(selectAll: Boolean) {
        analysisEngine.setAllPreviewCardsSelected(selectAll)
    }

    fun updatePreviewMetadata(title: String, topic: String) {
        analysisEngine.updatePreviewMetadata(title, topic)
    }

    fun commitPreviewToCloud() {
        analysisEngine.commitPreviewToCloud()
    }

    fun discardAnalysisPreview() {
        analysisEngine.discardPreview()
    }

    // --- Note Section Personal Annotations & Edits ---

    fun updateNoteSection(
        session: StudySession,
        index: Int,
        updated: NoteSection
    ) {
        if (index !in session.noteSections.indices) return
        val nextList = session.noteSections.toMutableList().apply {
            this[index] = updated
        }
        viewModelScope.launch {
            val res = repository.updateSessionNoteSections(currentUserId, session.id, nextList)
            res.fold(
                onSuccess = {
                    showMessage(if (isLocalMode) "笔记与个人批注已保存至本机" else "笔记与个人批注已同步云端")
                },
                onFailure = { err -> showMessage(err.localizedMessage ?: "保存笔记失败") }
            )
        }
    }

    // --- Flashcard SM-2 & CRUD ---

    fun reviewCard(card: Flashcard, rating: ReviewRating) {
        viewModelScope.launch {
            val result = repository.reviewFlashcard(currentUserId, card, rating)
            result.onFailure { err ->
                showMessage("记录复习进度失败：${err.localizedMessage ?: "请重试"}")
            }
        }
    }

    fun addManualFlashcard(session: StudySession, front: String, back: String, hint: String) {
        viewModelScope.launch {
            val result = repository.createFlashcard(currentUserId, session, front, back, hint)
            result.fold(
                onSuccess = { showMessage("已新增知识卡片") },
                onFailure = { err -> showMessage(err.localizedMessage ?: "新增卡片失败") }
            )
        }
    }

    fun editFlashcard(cardId: String, front: String, back: String, hint: String) {
        viewModelScope.launch {
            val result = repository.updateFlashcardContent(currentUserId, cardId, front, back, hint)
            result.fold(
                onSuccess = { showMessage("卡片已更新") },
                onFailure = { err -> showMessage(err.localizedMessage ?: "更新卡片失败") }
            )
        }
    }

    fun deleteFlashcard(cardId: String) {
        viewModelScope.launch {
            val result = repository.deleteFlashcard(currentUserId, cardId)
            result.fold(
                onSuccess = { showMessage("卡片已删除") },
                onFailure = { err -> showMessage(err.localizedMessage ?: "删除卡片失败") }
            )
        }
    }

    // --- Quiz Actions ---

    fun submitQuizChoice(question: QuizQuestion, selectedIndex: Int) {
        viewModelScope.launch {
            val result = repository.submitQuizAnswer(currentUserId, question, selectedIndex)
            result.onFailure { err ->
                showMessage("保存作答结果失败：${err.localizedMessage ?: "请重试"}")
            }
        }
    }

    fun generateMoreQuizForSession(session: StudySession, existingQuestions: List<QuizQuestion>) {
        if (_isGeneratingBonusQuiz.value) return
        viewModelScope.launch {
            _isGeneratingBonusQuiz.value = true
            try {
                val drafts = aiService.generateBonusQuiz(
                    sessionTitle = session.title,
                    summary = session.summary,
                    existingQuestions = existingQuestions.map { it.question }
                )
                val saveRes = repository.addBonusQuizQuestions(currentUserId, session, drafts)
                saveRes.fold(
                    onSuccess = { count ->
                        showMessage("已为「${session.title.take(14)}」补充 $count 道新测验题")
                    },
                    onFailure = { err ->
                        showMessage("保存新测验题失败：${err.localizedMessage ?: "请重试"}")
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage(e.localizedMessage ?: "生成补充测验失败，请重试")
            } finally {
                _isGeneratingBonusQuiz.value = false
            }
        }
    }

    // --- Misconception Toggle & Edit ---

    fun toggleMisconceptionResolved(item: MisconceptionItem) {
        viewModelScope.launch {
            val res = repository.toggleMisconceptionResolved(currentUserId, item)
            res.fold(
                onSuccess = {
                    val label = if (!item.resolved) "已标记为攻克" else "已重新加入待巩固"
                    showMessage(label)
                },
                onFailure = { err ->
                    showMessage(err.localizedMessage ?: "状态更新失败")
                }
            )
        }
    }

    fun editMisconception(
        itemId: String,
        trapSummary: String,
        correction: String,
        nextInquiry: String
    ) {
        viewModelScope.launch {
            val res = repository.updateMisconceptionContent(
                userId = currentUserId,
                misconceptionId = itemId,
                trapSummary = trapSummary,
                correction = correction,
                nextInquiry = nextInquiry
            )
            res.fold(
                onSuccess = { showMessage("误区反思已更新") },
                onFailure = { err -> showMessage(err.localizedMessage ?: "更新失败") }
            )
        }
    }

    // --- In-App Socratic Follow-Up Coach ---

    fun startSocraticCoach(session: StudySession, initialPrompt: String) {
        _socraticState.value = SocraticCoachState(
            sessionId = session.id,
            sessionTitle = session.title,
            sessionSummary = session.summary,
            messages = emptyList(),
            draftInput = initialPrompt
        )
        if (initialPrompt.isNotBlank()) {
            sendSocraticMessage(initialPrompt)
        }
    }

    fun updateSocraticDraft(text: String) {
        _socraticState.update { it.copy(draftInput = text, errorMessage = null) }
    }

    fun sendSocraticMessage(explicitMessage: String? = null) {
        val current = _socraticState.value
        val msg = (explicitMessage ?: current.draftInput).trim()
        if (msg.isBlank() || current.isStreaming) return

        val historyBefore = current.messages
        val updatedHistory = historyBefore + SocraticMessage(role = "user", text = msg)

        _socraticState.update {
            it.copy(
                messages = updatedHistory,
                draftInput = "",
                streamingReply = "",
                isStreaming = true,
                errorMessage = null
            )
        }

        viewModelScope.launch {
            var latestChunk = ""
            try {
                aiService.streamSocraticReply(
                    sessionTitle = current.sessionTitle,
                    sessionSummary = current.sessionSummary,
                    history = historyBefore,
                    userMessage = msg
                ).collect { accumulated ->
                    latestChunk = accumulated
                    _socraticState.update { it.copy(streamingReply = accumulated) }
                }
                _socraticState.update {
                    it.copy(
                        messages = it.messages + SocraticMessage(role = "model", text = latestChunk),
                        streamingReply = "",
                        isStreaming = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _socraticState.update {
                    it.copy(
                        streamingReply = "",
                        isStreaming = false,
                        errorMessage = e.localizedMessage ?: "追问对练请求失败，请重试"
                    )
                }
            }
        }
    }

    fun appendSocraticInsightToSession(session: StudySession) {
        val state = _socraticState.value
        if (state.messages.size < 2 || state.isSavingInsight) return
        viewModelScope.launch {
            _socraticState.update { it.copy(isSavingInsight = true, errorMessage = null) }
            try {
                val insightSection = aiService.distillSocraticInsight(
                    sessionTitle = session.title,
                    messages = state.messages
                )
                val updatedSections = (session.noteSections + insightSection).take(20)
                val res = repository.updateSessionNoteSections(currentUserId, session.id, updatedSections)
                res.fold(
                    onSuccess = {
                        _socraticState.update { it.copy(isSavingInsight = false) }
                        showMessage("已将追问新悟「${insightSection.heading}」追加到结构笔记！")
                    },
                    onFailure = { err ->
                        _socraticState.update {
                            it.copy(
                                isSavingInsight = false,
                                errorMessage = err.localizedMessage ?: "追加笔记失败"
                            )
                        }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _socraticState.update {
                    it.copy(
                        isSavingInsight = false,
                        errorMessage = e.localizedMessage ?: "提炼追问新悟失败，请重试"
                    )
                }
            }
        }
    }

    // --- Feynman Teach-Back Lab (Rubric-Guided Evaluation) ---

    fun prepareFeynmanConcept(
        sessionId: String,
        conceptTitle: String,
        referenceContext: String,
        rubrics: List<FeynmanCheckCriterion> = emptyList(),
        selectedRubric: FeynmanCheckCriterion? = null
    ) {
        val matchedSessionRubrics = if (rubrics.isNotEmpty()) {
            rubrics
        } else {
            (sessionsState.value as? UiState.Success)?.data
                ?.firstOrNull { it.id == sessionId }
                ?.feynmanRubrics
                .orEmpty()
        }
        val active = selectedRubric
            ?: matchedSessionRubrics.firstOrNull { it.conceptName.equals(conceptTitle, ignoreCase = true) }
            ?: matchedSessionRubrics.firstOrNull()

        _feynmanState.value = FeynmanLabState(
            sessionId = sessionId,
            conceptTitle = selectedRubric?.conceptName ?: conceptTitle,
            referenceContext = referenceContext,
            activeRubric = active,
            availableRubrics = matchedSessionRubrics
        )
    }

    fun selectActiveFeynmanRubric(rubric: FeynmanCheckCriterion) {
        _feynmanState.update {
            it.copy(
                conceptTitle = rubric.conceptName,
                activeRubric = rubric,
                errorMessage = null
            )
        }
    }

    fun updateFeynmanConceptTitle(title: String) {
        _feynmanState.update { it.copy(conceptTitle = title, errorMessage = null) }
    }

    fun updateFeynmanExplanation(text: String) {
        _feynmanState.update { it.copy(userExplanation = text, errorMessage = null) }
    }

    fun appendVoiceToFeynman(spokenText: String) {
        if (spokenText.isBlank()) return
        _feynmanState.update { cur ->
            val joined = if (cur.userExplanation.isBlank()) {
                spokenText.trim()
            } else {
                "${cur.userExplanation.trimEnd()}\n${spokenText.trim()}"
            }
            cur.copy(userExplanation = joined, errorMessage = null)
        }
    }

    fun evaluateFeynmanExplanation() {
        val state = _feynmanState.value
        if (state.conceptTitle.isBlank()) {
            _feynmanState.update { it.copy(errorMessage = "请先填写或选择一个想要复述的概念主题。") }
            return
        }
        if (state.userExplanation.trim().length < 15) {
            _feynmanState.update { it.copy(errorMessage = "试着用自己的话多写几句（至少 15 字），像给初学者讲解一样。") }
            return
        }
        if (state.isEvaluating) return

        viewModelScope.launch {
            _feynmanState.update { it.copy(isEvaluating = true, errorMessage = null) }
            try {
                val evaluation = aiService.evaluateFeynman(
                    conceptTitle = state.conceptTitle,
                    referenceContext = state.referenceContext,
                    userExplanation = state.userExplanation,
                    rubric = state.activeRubric
                )
                val saveRes = repository.saveFeynmanAttempt(
                    userId = currentUserId,
                    sessionId = state.sessionId,
                    conceptTitle = state.conceptTitle,
                    userExplanation = state.userExplanation,
                    evaluation = evaluation
                )
                saveRes.onFailure { err ->
                    Log.w(TAG, "Failed saving Feynman attempt", err)
                }
                _feynmanState.update {
                    it.copy(
                        isEvaluating = false,
                        latestResult = evaluation,
                        errorMessage = null
                    )
                }
                showMessage("费曼复述评估完成：${evaluation.score} 分")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Feynman evaluation failed", e)
                _feynmanState.update {
                    it.copy(
                        isEvaluating = false,
                        errorMessage = e.localizedMessage ?: "评估失败，请稍后重试。"
                    )
                }
            }
        }
    }

    // --- Delete Session Cascade ---

    fun deleteSession(session: StudySession) {
        viewModelScope.launch {
            val cards = (flashcardsState.value as? UiState.Success)?.data
                ?.filter { it.sessionId == session.id }?.map { it.id }.orEmpty()
            val quizzes = (quizzesState.value as? UiState.Success)?.data
                ?.filter { it.sessionId == session.id }?.map { it.id }.orEmpty()
            val miscs = (misconceptionsState.value as? UiState.Success)?.data
                ?.filter { it.sessionId == session.id }?.map { it.id }.orEmpty()

            val res = repository.deleteSessionCascade(
                userId = currentUserId,
                sessionId = session.id,
                relatedCardIds = cards,
                relatedQuizIds = quizzes,
                relatedMisconceptionIds = miscs
            )
            res.fold(
                onSuccess = { showMessage("已删除「${session.title.take(14)}」及相关卡片") },
                onFailure = { err -> showMessage(err.localizedMessage ?: "删除失败") }
            )
        }
    }
}
