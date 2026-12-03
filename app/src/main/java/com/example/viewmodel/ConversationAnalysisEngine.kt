package com.example.viewmodel

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.example.data.ai.AiDistillationService
import com.example.data.model.ConversationSource
import com.example.data.model.DistillationResult
import com.example.data.model.DistillationTemplate
import com.example.data.model.ParsedConversation
import com.example.data.repository.LearningRepositoryContract
import com.example.domain.ConversationParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ENGINE_TAG = "ConversationEngine"

enum class AnalysisStage(val stepIndex: Int, val label: String) {
    IDLE(0, "等待导入对话"),
    PARSING(0, "正在清洗对话文本、解析结构或处理截图…"),
    EXTRACTING(1, "AI 引擎正在提炼关键概念、知识卡片与费曼标准…"),
    PREVIEW_READY(2, "提炼完成！可微调标题分类、勾选卡片后一键入库"),
    PERSISTING(2, "正在将提炼结果写入研习文库…"),
    COMPLETED(3, "研习记录已保存"),
    ERROR(0, "分析遇到异常")
}

data class ExtractedLearningPackage(
    val source: ConversationSource,
    val rawExcerpt: String,
    val result: DistillationResult,
    val selectedCardIndices: Set<Int> = result.flashcards.indices.toSet()
)

data class AnalysisEngineState(
    val stage: AnalysisStage = AnalysisStage.IDLE,
    val isRunning: Boolean = false,
    val batchCurrent: Int = 0,
    val batchTotal: Int = 0,
    val preview: ExtractedLearningPackage? = null,
    val completedSessionId: String? = null,
    val errorMessage: String? = null
)

/**
 * ViewModel-layer conversation processing engine powered by Firebase AI Logic.
 * Orchestrates transcript/screenshot preprocessing, structured extraction of
 * key concepts, spaced-repetition flashcards, and Feynman check rubrics,
 * interactive pre-save inspection, and atomic Firestore persistence.
 */
class ConversationAnalysisEngine(
    private val aiService: AiDistillationService,
    private val repository: LearningRepositoryContract,
    private val currentUserId: String,
    private val isLocalMode: Boolean = false,
    private val scope: CoroutineScope,
    private val onNotify: (String) -> Unit
) {
    private val _state = MutableStateFlow(AnalysisEngineState())
    val state: StateFlow<AnalysisEngineState> = _state.asStateFlow()

    private var activeJob: Job? = null

    fun clearCompleted() {
        _state.update { it.copy(completedSessionId = null, stage = AnalysisStage.IDLE) }
    }

    fun clearError() {
        _state.update {
            if (it.stage == AnalysisStage.ERROR) {
                it.copy(stage = AnalysisStage.IDLE, errorMessage = null)
            } else {
                it.copy(errorMessage = null)
            }
        }
    }

    fun discardPreview() {
        _state.update {
            it.copy(
                stage = AnalysisStage.IDLE,
                preview = null,
                errorMessage = null
            )
        }
    }

    fun togglePreviewFlashcard(index: Int) {
        _state.update { current ->
            val pkg = current.preview ?: return@update current
            if (index !in pkg.result.flashcards.indices) return@update current
            val nextSet = if (index in pkg.selectedCardIndices) {
                pkg.selectedCardIndices - index
            } else {
                pkg.selectedCardIndices + index
            }
            current.copy(preview = pkg.copy(selectedCardIndices = nextSet))
        }
    }

    fun setAllPreviewCardsSelected(selectAll: Boolean) {
        _state.update { current ->
            val pkg = current.preview ?: return@update current
            val nextSet = if (selectAll) pkg.result.flashcards.indices.toSet() else emptySet()
            current.copy(preview = pkg.copy(selectedCardIndices = nextSet))
        }
    }

    fun updatePreviewMetadata(title: String, topic: String) {
        _state.update { current ->
            val pkg = current.preview ?: return@update current
            val updated = pkg.result.copy(
                title = title.take(160),
                topic = topic.take(80)
            )
            current.copy(preview = pkg.copy(result = updated))
        }
    }

    fun cancelAnalysis() {
        val wasRunning = _state.value.isRunning
        activeJob?.cancel()
        activeJob = null
        if (wasRunning) {
            _state.update {
                it.copy(
                    stage = if (it.preview != null) AnalysisStage.PREVIEW_READY else AnalysisStage.IDLE,
                    isRunning = false,
                    batchCurrent = 0,
                    batchTotal = 0,
                    errorMessage = null
                )
            }
            onNotify("已取消本次分析，原输入内容已保留")
        }
    }

    /**
     * Runs the Firebase AI analysis pipeline and either stops at [AnalysisStage.PREVIEW_READY]
     * for user inspection (key concepts + flashcards + Feynman rubrics) or commits directly.
     */
    fun analyzeInput(
        rawText: String,
        titleHint: String,
        source: ConversationSource,
        screenshotUris: List<Uri>,
        contentResolver: ContentResolver,
        previewBeforeSave: Boolean,
        template: DistillationTemplate = DistillationTemplate.GENERAL,
        customPromptNote: String = ""
    ) {
        val hasScreenshots = screenshotUris.isNotEmpty()
        val trimmed = rawText.trim()
        if (!hasScreenshots && trimmed.length < 20) {
            _state.update {
                it.copy(
                    stage = AnalysisStage.ERROR,
                    errorMessage = "请先粘贴至少 20 字的对话内容，或上传 1～5 张对话截图。"
                )
            }
            return
        }
        if (_state.value.isRunning) return

        activeJob?.cancel()
        activeJob = scope.launch {
            _state.value = AnalysisEngineState(
                stage = AnalysisStage.PARSING,
                isRunning = true
            )
            try {
                val (rawExcerpt, extracted) = runExtraction(
                    trimmed = trimmed,
                    titleHint = titleHint,
                    source = source,
                    screenshotUris = screenshotUris,
                    contentResolver = contentResolver,
                    template = template,
                    customPromptNote = customPromptNote
                )

                if (previewBeforeSave) {
                    val pkg = ExtractedLearningPackage(
                        source = source,
                        rawExcerpt = rawExcerpt,
                        result = extracted
                    )
                    _state.value = AnalysisEngineState(
                        stage = AnalysisStage.PREVIEW_READY,
                        isRunning = false,
                        preview = pkg
                    )
                    onNotify(
                        "提取完成：${extracted.keyConcepts.size} 个关键概念 · " +
                            "${extracted.flashcards.size} 张复习卡 · " +
                            "${extracted.feynmanRubrics.size} 套费曼标准"
                    )
                } else {
                    persistPackage(
                        source = source,
                        rawExcerpt = rawExcerpt,
                        result = extracted
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(ENGINE_TAG, "Conversation analysis engine failed", e)
                _state.value = AnalysisEngineState(
                    stage = AnalysisStage.ERROR,
                    isRunning = false,
                    errorMessage = e.localizedMessage ?: "Firebase AI 分析引擎处理失败，请重试。"
                )
            }
        }
    }

    /**
     * Persists the currently previewed extraction package (respecting selected flashcards) to Firestore.
     */
    fun commitPreviewToCloud() {
        val current = _state.value
        val pkg = current.preview ?: return
        if (current.isRunning) return

        val filteredCards = pkg.result.flashcards.filterIndexed { idx, _ ->
            idx in pkg.selectedCardIndices
        }
        val finalResult = pkg.result.copy(flashcards = filteredCards)

        activeJob?.cancel()
        activeJob = scope.launch {
            _state.update {
                it.copy(
                    stage = AnalysisStage.PERSISTING,
                    isRunning = true,
                    errorMessage = null
                )
            }
            try {
                persistPackage(
                    source = pkg.source,
                    rawExcerpt = pkg.rawExcerpt,
                    result = finalResult
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(ENGINE_TAG, "Commit preview failed", e)
                _state.update {
                    it.copy(
                        stage = AnalysisStage.PREVIEW_READY,
                        isRunning = false,
                        errorMessage = if (isLocalMode) {
                            "本机保存失败：${e.localizedMessage ?: "请稍后重试"}"
                        } else {
                            "云端保存失败：${e.localizedMessage ?: "请检查网络后重试"}"
                        }
                    )
                }
            }
        }
    }

    /**
     * Sequentially analyzes and persists multiple conversations parsed from a JSON export.
     */
    fun runBatchQueue(
        selected: List<ParsedConversation>,
        template: DistillationTemplate = DistillationTemplate.GENERAL,
        customPromptNote: String = ""
    ) {
        if (selected.isEmpty() || _state.value.isRunning) return

        activeJob?.cancel()
        activeJob = scope.launch {
            _state.value = AnalysisEngineState(
                stage = AnalysisStage.EXTRACTING,
                isRunning = true,
                batchCurrent = 0,
                batchTotal = selected.size
            )
            var lastSavedId: String? = null
            var succeeded = 0
            try {
                selected.forEachIndexed { idx, conv ->
                    _state.update {
                        it.copy(
                            stage = AnalysisStage.EXTRACTING,
                            batchCurrent = idx + 1
                        )
                    }
                    val distilled = aiService.distillConversation(
                        rawTranscript = conv.transcript,
                        source = conv.source,
                        titleHint = conv.title,
                        template = template,
                        customPromptNote = customPromptNote
                    )
                    _state.update { it.copy(stage = AnalysisStage.PERSISTING) }
                    val saveRes = repository.saveDistilledSession(
                        userId = currentUserId,
                        source = conv.source,
                        rawTranscript = conv.transcript,
                        result = distilled
                    )
                    saveRes.onSuccess { id ->
                        lastSavedId = id
                        succeeded++
                    }.onFailure { err ->
                        throw err
                    }
                }
                _state.value = AnalysisEngineState(
                    stage = AnalysisStage.COMPLETED,
                    isRunning = false,
                    completedSessionId = lastSavedId
                )
                onNotify("批量分析完成！共入库 $succeeded 篇研习记录")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(ENGINE_TAG, "Batch analysis queue failed after $succeeded items", e)
                _state.value = AnalysisEngineState(
                    stage = AnalysisStage.ERROR,
                    isRunning = false,
                    errorMessage = "批量提炼中断（已完成 $succeeded/${selected.size} 篇）：${e.localizedMessage ?: "请稍后重试"}"
                )
            }
        }
    }

    private suspend fun runExtraction(
        trimmed: String,
        titleHint: String,
        source: ConversationSource,
        screenshotUris: List<Uri>,
        contentResolver: ContentResolver,
        template: DistillationTemplate,
        customPromptNote: String
    ): Pair<String, DistillationResult> {
        val result = if (screenshotUris.isNotEmpty()) {
            val bitmaps = withContext(Dispatchers.IO) {
                screenshotUris.take(5).mapNotNull { uri ->
                    decodeScaledBitmap(contentResolver, uri, maxDim = 1400)
                }
            }
            if (bitmaps.isEmpty()) {
                throw IllegalStateException("无法读取所选截图，请重新选择清晰的图片。")
            }
            _state.update { it.copy(stage = AnalysisStage.EXTRACTING) }
            aiService.distillFromScreenshots(
                bitmaps = bitmaps,
                source = source,
                extraNote = trimmed,
                template = template,
                customPromptNote = customPromptNote
            )
        } else {
            val parsed = withContext(Dispatchers.Default) {
                ConversationParser.parseContent(trimmed).firstOrNull()
            }
            val transcript = parsed?.transcript ?: trimmed
            val resolvedHint = titleHint.ifBlank { parsed?.title.orEmpty() }
            _state.update { it.copy(stage = AnalysisStage.EXTRACTING) }
            aiService.distillConversation(
                rawTranscript = transcript,
                source = source,
                titleHint = resolvedHint,
                template = template,
                customPromptNote = customPromptNote
            )
        }

        val rawExcerpt = if (trimmed.isNotBlank()) {
            trimmed
        } else {
            "通过 ${screenshotUris.size} 张 ${source.label} 对话截图多模态识别导入"
        }
        return rawExcerpt to result
    }

    private suspend fun persistPackage(
        source: ConversationSource,
        rawExcerpt: String,
        result: DistillationResult
    ) {
        _state.update { it.copy(stage = AnalysisStage.PERSISTING) }
        val saveResult = repository.saveDistilledSession(
            userId = currentUserId,
            source = source,
            rawTranscript = rawExcerpt,
            result = result
        )
        saveResult.fold(
            onSuccess = { sessionId ->
                _state.value = AnalysisEngineState(
                    stage = AnalysisStage.COMPLETED,
                    isRunning = false,
                    completedSessionId = sessionId
                )
                onNotify(
                    "已入库！生成 ${result.keyConcepts.size} 个概念、" +
                        "${result.flashcards.size} 张卡片与 ${result.feynmanRubrics.size} 套费曼标准"
                )
            },
            onFailure = { err ->
                _state.update {
                    it.copy(
                        stage = AnalysisStage.ERROR,
                        isRunning = false,
                        errorMessage = if (isLocalMode) {
                            "本机保存失败：${err.localizedMessage ?: "请稍后重试"}"
                        } else {
                            "云端保存失败：${err.localizedMessage ?: "请检查网络后重试"}"
                        }
                    )
                }
            }
        )
    }

    private fun decodeScaledBitmap(
        contentResolver: ContentResolver,
        uri: Uri,
        maxDim: Int
    ): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (maxSide / (sampleSize * 2) >= maxDim) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bmp = contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null
            if (bmp.width <= maxDim && bmp.height <= maxDim) {
                bmp
            } else {
                val scale = maxDim.toFloat() / maxOf(bmp.width, bmp.height).toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * scale).toInt().coerceAtLeast(1),
                    (bmp.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled != bmp) bmp.recycle()
                scaled
            }
        } catch (e: Exception) {
            Log.e(ENGINE_TAG, "Failed to decode screenshot bitmap", e)
            null
        }
    }
}
