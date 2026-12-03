package com.example.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.rememberStudyTtsSpeaker
import com.example.data.model.FeynmanAttempt
import com.example.data.model.FeynmanCheckCriterion
import com.example.data.model.Flashcard
import com.example.data.model.QuizQuestion
import com.example.data.model.QuizStatus
import com.example.data.model.StudySession
import com.example.data.model.UiState
import com.example.domain.ReviewRating
import com.example.domain.Sm2Scheduler
import com.example.ui.components.BookPageTurnDeck
import com.example.ui.components.EmptyStudyState
import com.example.ui.components.ErrorRecoveryCard
import com.example.ui.components.MasteryProgressRing
import com.example.ui.components.PageTurnDirection
import com.example.ui.components.PageTurnTransition
import com.example.ui.components.PaperCard
import com.example.ui.components.ScholarlySectionHeader
import com.example.ui.components.VermilionSealBadge
import com.example.ui.theme.LocalMoWuColors
import com.example.ui.theme.MoWuTheme
import com.example.ui.theme.PaperElevationLevel
import com.example.viewmodel.FeynmanLabState

enum class PracticeMode(val labelRes: Int) {
    FLASHCARDS(R.string.practice_flashcards),
    QUIZ(R.string.practice_quiz),
    FEYNMAN(R.string.practice_feynman)
}

@Composable
fun PracticeHubScreen(
    initialMode: PracticeMode,
    filterSessionId: String?,
    filterTopic: String?,
    sessions: List<StudySession>,
    flashcardsState: UiState<List<Flashcard>>,
    quizzesState: UiState<List<QuizQuestion>>,
    feynmanAttemptsState: UiState<List<FeynmanAttempt>>,
    feynmanLabState: FeynmanLabState,
    isGeneratingBonusQuiz: Boolean,
    onModeChanged: (PracticeMode) -> Unit,
    onClearFilter: () -> Unit,
    onReviewCard: (Flashcard, ReviewRating) -> Unit,
    onSubmitQuiz: (QuizQuestion, Int) -> Unit,
    onGenerateMoreQuiz: (StudySession, List<QuizQuestion>) -> Unit,
    onSelectFeynmanConcept: (String, String, String) -> Unit,
    onSelectFeynmanRubric: (FeynmanCheckCriterion) -> Unit,
    onFeynmanConceptChanged: (String) -> Unit,
    onFeynmanExplanationChanged: (String) -> Unit,
    onAppendVoiceFeynman: (String) -> Unit,
    onEvaluateFeynman: () -> Unit,
    onShowMessage: (String) -> Unit,
    onOpenImport: () -> Unit
) {
    val flashcards = (flashcardsState as? UiState.Success)?.data.orEmpty()
    val quizzes = (quizzesState as? UiState.Success)?.data.orEmpty()
    val feynmanHistory = (feynmanAttemptsState as? UiState.Success)?.data.orEmpty()

    val filteredCards = remember(flashcards, filterSessionId, filterTopic) {
        when {
            filterSessionId != null -> flashcards.filter { it.sessionId == filterSessionId }
            filterTopic != null -> flashcards.filter { it.topic == filterTopic }
            else -> flashcards
        }
    }

    val filteredQuizzes = remember(quizzes, sessions, filterSessionId, filterTopic) {
        when {
            filterSessionId != null -> quizzes.filter { it.sessionId == filterSessionId }
            filterTopic != null -> {
                val topicSessionIds = sessions.filter { it.topic == filterTopic }.map { it.id }.toSet()
                quizzes.filter { it.sessionId in topicSessionIds }
            }
            else -> quizzes
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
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
                VermilionSealBadge(text = "演练")
                Text(
                    text = "主动回忆实验室",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            if (filterSessionId != null || filterTopic != null) {
                TextButton(onClick = onClearFilter) {
                    Text(if (filterTopic != null) "专题：$filterTopic ×" else "查看全部")
                }
            }
        }

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            PracticeMode.entries.forEachIndexed { idx, mode ->
                SegmentedButton(
                    selected = initialMode == mode,
                    onClick = { onModeChanged(mode) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = idx,
                        count = PracticeMode.entries.size
                    ),
                    modifier = Modifier.testTag("practice_mode_${mode.name.lowercase()}")
                ) {
                    Text(stringResource(mode.labelRes), maxLines = 1)
                }
            }
        }

        when (initialMode) {
            PracticeMode.FLASHCARDS -> FlashcardReviewPane(
                allCards = filteredCards,
                onReviewCard = onReviewCard,
                onShowMessage = onShowMessage,
                onOpenImport = onOpenImport
            )
            PracticeMode.QUIZ -> QuizPracticePane(
                sessions = sessions,
                allQuizzes = filteredQuizzes,
                isGeneratingBonusQuiz = isGeneratingBonusQuiz,
                onSubmitQuiz = onSubmitQuiz,
                onGenerateMoreQuiz = onGenerateMoreQuiz,
                onOpenImport = onOpenImport
            )
            PracticeMode.FEYNMAN -> FeynmanLabPane(
                sessions = sessions,
                labState = feynmanLabState,
                history = feynmanHistory,
                onPickSession = { s -> onSelectFeynmanConcept(s.id, s.title, s.summary) },
                onSelectRubric = onSelectFeynmanRubric,
                onConceptChanged = onFeynmanConceptChanged,
                onExplanationChanged = onFeynmanExplanationChanged,
                onAppendVoiceText = onAppendVoiceFeynman,
                onEvaluate = onEvaluateFeynman,
                onShowMessage = onShowMessage
            )
        }
    }
}

@Composable
private fun FlashcardReviewPane(
    allCards: List<Flashcard>,
    onReviewCard: (Flashcard, ReviewRating) -> Unit,
    onShowMessage: (String) -> Unit,
    onOpenImport: () -> Unit
) {
    val ttsSpeaker = rememberStudyTtsSpeaker()
    var dueOnly by remember { mutableStateOf(true) }
    var currentIndex by remember { mutableIntStateOf(0) }
    var isFlipped by remember { mutableStateOf(false) }
    var showHint by remember { mutableStateOf(false) }
    var turnCounter by remember { mutableLongStateOf(0L) }
    var activeTurn by remember { mutableStateOf<PageTurnTransition<Flashcard>?>(null) }

    val now = remember(allCards, dueOnly) { System.currentTimeMillis() }
    val queue = remember(allCards, dueOnly, now) {
        if (dueOnly) allCards.filter { it.nextReviewAtMillis <= now } else allCards
    }

    val safeIndex = if (queue.isEmpty()) 0 else currentIndex.coerceIn(0, queue.lastIndex)
    val currentCard = queue.getOrNull(safeIndex)
    val canTurnBetweenCards = queue.size > 1
    val nextPreviewCard = if (canTurnBetweenCards) queue[(safeIndex + 1) % queue.size] else null
    val previousPreviewCard = if (canTurnBetweenCards) queue[(safeIndex - 1 + queue.size) % queue.size] else null

    fun triggerPageTurn(direction: PageTurnDirection) {
        val fromCard = currentCard ?: return
        if (!canTurnBetweenCards || activeTurn != null) return
        ttsSpeaker.stop()
        val targetIdx = when (direction) {
            PageTurnDirection.NEXT -> (safeIndex + 1) % queue.size
            PageTurnDirection.PREVIOUS -> (safeIndex - 1 + queue.size) % queue.size
        }
        val toCard = queue[targetIdx]
        turnCounter += 1L
        activeTurn = PageTurnTransition(
            id = turnCounter,
            direction = direction,
            fromItem = fromCard,
            fromWasFlipped = isFlipped,
            toItem = toCard
        )
        currentIndex = targetIdx
        isFlipped = false
        showHint = false
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = dueOnly,
                    onClick = {
                        ttsSpeaker.stop()
                        dueOnly = true
                        currentIndex = 0
                        isFlipped = false
                        showHint = false
                        activeTurn = null
                    },
                    label = { Text("今日到期 (${allCards.count { it.nextReviewAtMillis <= now }})") }
                )
                FilterChip(
                    selected = !dueOnly,
                    onClick = {
                        ttsSpeaker.stop()
                        dueOnly = false
                        currentIndex = 0
                        isFlipped = false
                        showHint = false
                        activeTurn = null
                    },
                    label = { Text("自由复习全部 (${allCards.size})") }
                )
            }
        }

        if (allCards.isEmpty()) {
            item {
                EmptyStudyState(
                    title = "还没有待复习的知识卡片",
                    subtitle = "导入一段与 GPT 或 DeepSeek 的对话，墨悟会自动提炼 SM-2 间隔复习卡片。",
                    actionLabel = "去导入对话",
                    onAction = onOpenImport
                )
            }
        } else if (currentCard == null && activeTurn == null) {
            item {
                EmptyStudyState(
                    title = "今日到期卡片已全部复习完毕",
                    subtitle = "干得漂亮！按遗忘曲线节奏休息一下，或切换「自由复习全部」继续巩固。",
                    actionLabel = "自由复习全部卡片",
                    onAction = { dueOnly = false }
                )
            }
        } else {
            val displayCard = currentCard ?: activeTurn!!.toItem

            // Folio Header with Page Index & Tactile Prev/Next Page-Turn Controls
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "第 ${safeIndex + 1} / ${queue.size.coerceAtLeast(1)} 页 · ${displayCard.topic}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (canTurnBetweenCards) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Swipe,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                                )
                                Text(
                                    text = "左右轻滑可模拟纸质书卷翻页",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val cardTtsTag = "card_${displayCard.id}_${if (isFlipped) "back" else "front"}"
                        val isReadingCard = ttsSpeaker.isSpeaking && ttsSpeaker.activeTag == cardTtsTag
                        IconButton(
                            onClick = {
                                val textToRead = if (isFlipped) {
                                    "参考答案：${displayCard.back}"
                                } else {
                                    "问题：${displayCard.front}"
                                }
                                val ok = ttsSpeaker.toggleSpeak(textToRead, cardTtsTag)
                                if (!ok) {
                                    onShowMessage("本机语音朗读引擎尚未就绪，请稍后再试")
                                }
                            },
                            modifier = Modifier.testTag("flashcard_tts_button")
                        ) {
                            Icon(
                                imageVector = if (isReadingCard) Icons.Outlined.StopCircle else Icons.Outlined.VolumeUp,
                                contentDescription = if (isReadingCard) "停止朗读卡片" else "朗读当前卡片",
                                tint = if (isReadingCard) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (canTurnBetweenCards) {
                            IconButton(
                                onClick = { triggerPageTurn(PageTurnDirection.PREVIOUS) },
                                enabled = activeTurn == null,
                                modifier = Modifier.testTag("flashcard_prev_page_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                                    contentDescription = "翻至上一页卡片",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = { triggerPageTurn(PageTurnDirection.NEXT) },
                                enabled = activeTurn == null,
                                modifier = Modifier.testTag("flashcard_next_page_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                    contentDescription = "翻至下一页卡片",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            // 3D Paper Book Page-Turn Deck + Front/Back Flip
            item {
                BookPageTurnDeck(
                    currentItem = displayCard,
                    nextPreviewItem = nextPreviewCard,
                    previousPreviewItem = previousPreviewCard,
                    activeTransition = activeTurn,
                    canTurnNext = canTurnBetweenCards,
                    canTurnPrevious = canTurnBetweenCards,
                    onInteractiveTurnComplete = { direction ->
                        if (queue.size > 1) {
                            currentIndex = when (direction) {
                                PageTurnDirection.NEXT -> (safeIndex + 1) % queue.size
                                PageTurnDirection.PREVIOUS -> (safeIndex - 1 + queue.size) % queue.size
                            }
                            isFlipped = false
                            showHint = false
                        }
                    },
                    onProgrammaticTurnFinished = {
                        val finishedTargetId = activeTurn?.toItem?.id
                        activeTurn = null
                        if (finishedTargetId != null) {
                            val updatedIdx = queue.indexOfFirst { it.id == finishedTargetId }
                            if (updatedIdx >= 0) {
                                currentIndex = updatedIdx
                            } else if (queue.isNotEmpty()) {
                                currentIndex = currentIndex.coerceIn(0, queue.lastIndex)
                            } else {
                                currentIndex = 0
                            }
                        }
                    },
                    minCardHeight = 278.dp
                ) { card, isTurningLeaf, forceFlipped ->
                    FlashcardFolioPage(
                        card = card,
                        isFlipped = forceFlipped ?: isFlipped,
                        animateFlip = forceFlipped == null,
                        showHint = if (forceFlipped == null) showHint else false,
                        interactive = !isTurningLeaf && activeTurn == null,
                        onToggleFlip = { isFlipped = !isFlipped },
                        onRevealHint = { showHint = true }
                    )
                }
            }

            if (isFlipped && activeTurn == null) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReviewRating.entries.forEach { rating ->
                            val preview = remember(displayCard, rating) {
                                Sm2Scheduler.previewIntervalLabel(displayCard, rating)
                            }
                            val tint = when (rating) {
                                ReviewRating.AGAIN -> MaterialTheme.colorScheme.error
                                ReviewRating.HARD -> MaterialTheme.colorScheme.tertiary
                                ReviewRating.GOOD -> MaterialTheme.colorScheme.secondary
                                ReviewRating.EASY -> MaterialTheme.colorScheme.primary
                            }
                            Surface(
                                onClick = {
                                    val nextCard = if (dueOnly) {
                                        queue.getOrNull(safeIndex + 1)
                                            ?: queue.firstOrNull { it.id != displayCard.id }
                                    } else {
                                        if (queue.size > 1) queue[(safeIndex + 1) % queue.size] else null
                                    }

                                    if (nextCard != null) {
                                        turnCounter += 1L
                                        activeTurn = PageTurnTransition(
                                            id = turnCounter,
                                            direction = PageTurnDirection.NEXT,
                                            fromItem = displayCard,
                                            fromWasFlipped = true,
                                            toItem = nextCard
                                        )
                                        if (!dueOnly) {
                                            currentIndex = (safeIndex + 1) % queue.size
                                        }
                                    }
                                    ttsSpeaker.stop()
                                    isFlipped = false
                                    showHint = false
                                    onReviewCard(displayCard, rating)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sm2_rate_${rating.name.lowercase()}"),
                                shape = RoundedCornerShape(12.dp),
                                color = tint.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, tint.copy(alpha = 0.4f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = rating.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = tint,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = preview,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    Button(
                        onClick = { isFlipped = true },
                        enabled = activeTurn == null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("reveal_answer_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(if (activeTurn != null) "书页翻动中…" else "翻面核对答案")
                    }
                }
            }
        }
    }
}

@Composable
private fun FlashcardFolioPage(
    card: Flashcard,
    isFlipped: Boolean,
    animateFlip: Boolean,
    showHint: Boolean,
    interactive: Boolean,
    onToggleFlip: () -> Unit,
    onRevealHint: () -> Unit
) {
    val animatedRotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "card_flip"
    )
    val rotation = if (animateFlip) animatedRotation else if (isFlipped) 180f else 0f
    val showingBack = rotation > 90f

    PaperCard(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 278.dp)
            .graphicsLayer {
                rotationY = rotation
                cameraDistance = 14f * density
            }
            .then(
                if (interactive) {
                    Modifier
                        .clickable(onClick = onToggleFlip)
                        .testTag("flashcard_flip_surface")
                } else {
                    Modifier
                }
            ),
        containerColor = if (showingBack) {
            MaterialTheme.colorScheme.surfaceContainerLow
        } else {
            MoWuTheme.colors.cardElevated
        },
        elevationLevel = PaperElevationLevel.Raised
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 278.dp)
                .padding(start = 24.dp, end = 22.dp, top = 22.dp, bottom = 22.dp)
                .graphicsLayer {
                    if (showingBack) rotationY = 180f
                },
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                VermilionSealBadge(
                    text = if (showingBack) "参考答案" else "主动回忆",
                    color = if (showingBack) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                )
                Text(
                    text = card.sessionTitle.take(18),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = if (showingBack) card.back else card.front,
                style = if (showingBack) {
                    MoWuTheme.editorialTypography.readingPassage
                } else {
                    MaterialTheme.typography.headlineSmall
                },
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(Modifier.height(18.dp))

            if (!showingBack) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (card.hint.isNotBlank()) {
                        if (showHint) {
                            Text(
                                text = "线索：${card.hint}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        } else {
                            TextButton(
                                onClick = onRevealHint,
                                enabled = interactive,
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(Icons.Outlined.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("查看助记线索")
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Outlined.TouchApp,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "先在脑中回想答案，轻触卡片翻面核对",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Text(
                    text = "如实评估你的回忆流畅度，评分后自动翻至下一页：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun QuizPracticePane(
    sessions: List<StudySession>,
    allQuizzes: List<QuizQuestion>,
    isGeneratingBonusQuiz: Boolean,
    onSubmitQuiz: (QuizQuestion, Int) -> Unit,
    onGenerateMoreQuiz: (StudySession, List<QuizQuestion>) -> Unit,
    onOpenImport: () -> Unit
) {
    var filterMode by remember { mutableIntStateOf(0) } // 0 = All, 1 = Incorrect, 2 = Unanswered
    var currentIndex by remember { mutableIntStateOf(0) }
    var localSelection by remember { mutableStateOf<Int?>(null) }

    val filtered = remember(allQuizzes, filterMode) {
        when (filterMode) {
            1 -> allQuizzes.filter { it.statusEnum == QuizStatus.INCORRECT }
            2 -> allQuizzes.filter { it.statusEnum == QuizStatus.UNANSWERED }
            else -> allQuizzes
        }
    }

    val safeIndex = if (filtered.isEmpty()) 0 else currentIndex.coerceIn(0, filtered.lastIndex)
    val question = filtered.getOrNull(safeIndex)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = filterMode == 0,
                        onClick = { filterMode = 0; currentIndex = 0; localSelection = null },
                        label = { Text("全部 (${allQuizzes.size})") }
                    )
                }
                item {
                    FilterChip(
                        selected = filterMode == 2,
                        onClick = { filterMode = 2; currentIndex = 0; localSelection = null },
                        label = { Text("未作答 (${allQuizzes.count { it.statusEnum == QuizStatus.UNANSWERED }})") }
                    )
                }
                item {
                    FilterChip(
                        selected = filterMode == 1,
                        onClick = { filterMode = 1; currentIndex = 0; localSelection = null },
                        label = { Text("错题本 (${allQuizzes.count { it.statusEnum == QuizStatus.INCORRECT }})") }
                    )
                }
            }
        }

        if (allQuizzes.isEmpty()) {
            item {
                EmptyStudyState(
                    title = "暂无随堂测验题",
                    subtitle = "导入任意对话后，墨悟会自动提炼带深度解析的辨析题。",
                    actionLabel = "导入对话生成测验",
                    onAction = onOpenImport
                )
            }
        } else if (question == null) {
            item {
                EmptyStudyState(
                    title = "当前筛选下没有题目",
                    subtitle = "不错！可以切换回全部题目，或让 AI 基于你的笔记补充新题。",
                    actionLabel = "查看全部题目",
                    onAction = { filterMode = 0 }
                )
            }
        } else {
            val activeSelection = localSelection
            item {
                PaperCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            VermilionSealBadge(text = question.conceptTag, color = MaterialTheme.colorScheme.secondary)
                            Text(
                                text = "${safeIndex + 1} / ${filtered.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = question.question,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))

                        val optionLetters = listOf("A", "B", "C", "D", "E", "F")
                        question.options.forEachIndexed { idx, optionText ->
                            val isSelected = activeSelection == idx
                            val isCorrectOption = idx.toLong() == question.correctIndex
                            val bgColor: Color
                            val borderColor: Color
                            if (activeSelection != null) {
                                when {
                                    isCorrectOption -> {
                                        bgColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                                        borderColor = MaterialTheme.colorScheme.secondary
                                    }
                                    isSelected -> {
                                        bgColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                                        borderColor = MaterialTheme.colorScheme.error
                                    }
                                    else -> {
                                        bgColor = MaterialTheme.colorScheme.surfaceContainerLow
                                        borderColor = LocalMoWuColors.current.hairlineBorder
                                    }
                                }
                            } else {
                                bgColor = MaterialTheme.colorScheme.surfaceContainerLow
                                borderColor = LocalMoWuColors.current.hairlineBorder
                            }

                            Surface(
                                onClick = {
                                    if (activeSelection == null) {
                                        localSelection = idx
                                        onSubmitQuiz(question, idx)
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = bgColor,
                                border = BorderStroke(1.dp, borderColor),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("quiz_option_$idx")
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = optionLetters.getOrElse(idx) { "${idx + 1}" },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = optionText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        if (activeSelection != null) {
                            val isRight = activeSelection.toLong() == question.correctIndex
                            HorizontalDivider(color = LocalMoWuColors.current.hairlineBorder)
                            Text(
                                text = if (isRight) "回答正确！" else "再思考一下，看看核心解析：",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isRight) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = question.explanation,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    OutlinedButton(
                        onClick = {
                            if (safeIndex > 0) {
                                currentIndex = safeIndex - 1
                                localSelection = null
                            }
                        },
                        enabled = safeIndex > 0,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("上一题")
                    }
                    Button(
                        onClick = {
                            currentIndex = (safeIndex + 1) % filtered.size
                            localSelection = null
                        },
                        enabled = filtered.size > 1,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("下一题")
                    }
                }
            }

            // Bonus AI quiz generation button
            val matchingSession = sessions.firstOrNull { it.id == question.sessionId } ?: sessions.firstOrNull()
            if (matchingSession != null) {
                item {
                    OutlinedButton(
                        onClick = {
                            onGenerateMoreQuiz(
                                matchingSession,
                                allQuizzes.filter { it.sessionId == matchingSession.id }
                            )
                        },
                        enabled = !isGeneratingBonusQuiz,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("generate_bonus_quiz_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (isGeneratingBonusQuiz) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("正在让 AI 出 3 道新题…")
                        } else {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("基于《${matchingSession.title.take(12)}》再出 3 道新题")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeynmanLabPane(
    sessions: List<StudySession>,
    labState: FeynmanLabState,
    history: List<FeynmanAttempt>,
    onPickSession: (StudySession) -> Unit,
    onSelectRubric: (FeynmanCheckCriterion) -> Unit,
    onConceptChanged: (String) -> Unit,
    onExplanationChanged: (String) -> Unit,
    onAppendVoiceText: (String) -> Unit,
    onEvaluate: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    // Zero-permission system speech recognizer intent for spoken Feynman teach-back
    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull().orEmpty()
            if (spoken.isNotBlank()) {
                onAppendVoiceText(spoken)
                onShowMessage("已将语音口述转入费曼复述框")
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            PaperCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Psychology,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "费曼复述检验法（支持语音口述）",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        text = "如果你不能用简单的大白话把一个概念讲明白，说明你还没有真正理解它。支持直接「语音口述」或打字讲给初学者听，让 AI 教练帮你找出逻辑漏洞。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (sessions.isNotEmpty()) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(sessions.take(8), key = { it.id }) { session ->
                        FilterChip(
                            selected = labState.sessionId == session.id,
                            onClick = { onPickSession(session) },
                            label = { Text(session.title.take(16)) }
                        )
                    }
                }
            }
        }

        // Selectable Feynman Check Standards extracted by the Analysis Engine
        if (labState.availableRubrics.size > 1) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(labState.availableRubrics, key = { it.conceptName }) { rubric ->
                        FilterChip(
                            selected = labState.activeRubric?.conceptName == rubric.conceptName,
                            onClick = { onSelectRubric(rubric) },
                            label = { Text("标准：${rubric.conceptName.take(14)}") }
                        )
                    }
                }
            }
        }

        labState.activeRubric?.let { rubric ->
            item {
                PaperCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("feynman_active_rubric_card"),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.28f),
                    borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            VermilionSealBadge(
                                text = "本次复述检查标准",
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = "AI 批改将逐项核对",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        rubric.mustCoverPoints.forEach { pt ->
                            Text(
                                text = "• 必讲要点：$pt",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (rubric.jargonAvoidanceHint.isNotBlank()) {
                            Text(
                                text = "避坑提醒：${rubric.jargonAvoidanceHint}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                        Text(
                            text = "通过标准：${rubric.passingChecklist}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = labState.conceptTitle,
                onValueChange = onConceptChanged,
                enabled = !labState.isEvaluating,
                label = { Text("我要复述的概念 / 主题") },
                placeholder = { Text("例如：Transformer 自注意力为什么要缩放点积？") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("feynman_concept_input")
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = labState.userExplanation,
                    onValueChange = onExplanationChanged,
                    enabled = !labState.isEvaluating,
                    label = { Text("用你自己的大白话讲给初学者听") },
                    placeholder = { Text("试着避开死记硬背的术语，用生活类比说明它的原理、解决的问题与关键边界…") },
                    minLines = 5,
                    maxLines = 10,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("feynman_explanation_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "已输入 ${labState.userExplanation.trim().length} 字",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FilledTonalButton(
                        onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(
                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                )
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "用大白话口述你对这个概念的理解…")
                            }
                            try {
                                speechLauncher.launch(intent)
                            } catch (_: ActivityNotFoundException) {
                                onShowMessage("当前设备未安装系统语音识别服务，请使用文字或输入法语音键输入")
                            }
                        },
                        enabled = !labState.isEvaluating,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("feynman_voice_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Mic,
                            contentDescription = "语音口述复述",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("语音口述复述")
                    }
                }
            }
        }

        if (labState.errorMessage != null) {
            item {
                ErrorRecoveryCard(message = labState.errorMessage, onRetry = onEvaluate)
            }
        }

        item {
            Button(
                onClick = onEvaluate,
                enabled = !labState.isEvaluating && labState.conceptTitle.isNotBlank() && labState.userExplanation.trim().length >= 15,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("feynman_submit_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                if (labState.isEvaluating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("AI 导师正在批改你的复述…")
                } else {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("提交费曼复述并获取批改")
                }
            }
        }

        // Latest evaluation scorecard
        labState.latestResult?.let { result ->
            item {
                PaperCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            MasteryProgressRing(
                                progress = result.score / 100f,
                                centerLabel = "${result.score}",
                                centerSubLabel = "理解分",
                                ringSize = 76.dp,
                                activeColor = if (result.score >= 80) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = if (result.score >= 85) "融会贯通！" else if (result.score >= 65) "抓住了主干，可再打磨细节" else "发现关键盲区，再试一次",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "已自动保存到你的云端费曼成长档案",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (result.strengths.isNotEmpty()) {
                            Text(
                                text = "讲得好的亮点",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            result.strengths.forEach { s ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(
                                        Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(16.dp).padding(top = 2.dp)
                                    )
                                    Text(text = s, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }

                        if (result.gaps.isNotEmpty()) {
                            Text(
                                text = "逻辑漏洞与待补充前提",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            result.gaps.forEach { g ->
                                Text(
                                    text = "• $g",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        HorizontalDivider(color = LocalMoWuColors.current.hairlineBorder)
                        Text(
                            text = "示范级精炼重构",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = result.refinedModelAnswer,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Past Feynman attempts history
        if (history.isNotEmpty()) {
            item {
                ScholarlySectionHeader(
                    indexLabel = "档案",
                    title = "历史费曼复述记录 (${history.size})"
                )
            }
            items(history.take(10), key = { it.id }) { attempt ->
                PaperCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = attempt.conceptTitle,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            VermilionSealBadge(
                                text = "${attempt.score} 分",
                                color = if (attempt.score >= 80L) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = attempt.userExplanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3
                        )
                    }
                }
            }
        }
    }
}
