package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DailyStudyLog
import com.example.data.model.FeynmanAttempt
import com.example.data.model.Flashcard
import com.example.data.model.StudySession
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MoWuTheme
import com.example.ui.theme.PaperElevationLevel
import com.example.ui.theme.ScholarlySerifFontFamily
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class DailyTrendPoint(
    val shortLabel: String,
    val reviewCount: Int,
    val feynmanCount: Int,
    val totalActivity: Int
)

data class LearningDashboardMetrics(
    val masteredConceptsCount: Int,
    val totalConceptsCount: Int,
    val conceptMasteryRatio: Float,
    val dueFlashcardsCount: Int,
    val totalFlashcardsCount: Int,
    val masteredFlashcardsCount: Int,
    val cardClearanceRatio: Float,
    val feynmanCompletedCount: Int,
    val feynmanTargetCount: Int,
    val feynmanPassedCount: Int,
    val feynmanAverageScore: Int,
    val feynmanCompletionRatio: Float,
    val overallMasteryPercent: Int,
    val last7DaysTrend: List<DailyTrendPoint>
)

object LearningDashboardCalculator {

    fun compute(
        sessions: List<StudySession>,
        flashcards: List<Flashcard>,
        feynmanAttempts: List<FeynmanAttempt>,
        dailyLogs: List<DailyStudyLog>,
        nowMillis: Long = System.currentTimeMillis()
    ): LearningDashboardMetrics {
        // 1. Mastered Concepts vs Total Concepts
        val masteredSessionIds = flashcards
            .groupBy { it.sessionId }
            .filterValues { cards -> cards.isNotEmpty() && cards.count { it.repetitions >= 2L } * 2 >= cards.size }
            .keys

        val passedFeynmanTitles = feynmanAttempts
            .filter { it.score >= 75L }
            .map { it.conceptTitle.trim().lowercase() }
            .toSet()

        val extractedConceptKeys = mutableSetOf<Pair<String, String>>() // (sessionId, normalizedName)
        sessions.forEach { session ->
            if (session.keyConcepts.isNotEmpty()) {
                session.keyConcepts.forEach { kc ->
                    val name = kc.name.trim().lowercase()
                    if (name.isNotBlank()) extractedConceptKeys.add(session.id to name)
                }
            } else if (session.mindNodes.isNotEmpty()) {
                session.mindNodes.filter { it.level >= 1L }.forEach { mn ->
                    val name = mn.title.trim().lowercase()
                    if (name.isNotBlank()) extractedConceptKeys.add(session.id to name)
                }
            } else if (session.title.isNotBlank()) {
                extractedConceptKeys.add(session.id to session.title.trim().lowercase())
            }
        }

        val totalConcepts: Int
        val masteredConcepts: Int
        if (extractedConceptKeys.isNotEmpty()) {
            totalConcepts = extractedConceptKeys.size
            masteredConcepts = extractedConceptKeys.count { (sid, conceptName) ->
                val passedByFeynman = passedFeynmanTitles.any {
                    it == conceptName || it.contains(conceptName) || conceptName.contains(it)
                }
                val masteredByCard = flashcards.any { card ->
                    card.sessionId == sid && card.repetitions >= 2L &&
                        (card.front.lowercase().contains(conceptName) ||
                            card.back.lowercase().contains(conceptName))
                }
                passedByFeynman || masteredByCard || sid in masteredSessionIds
            }
        } else {
            totalConcepts = flashcards.size
            masteredConcepts = flashcards.count { it.repetitions >= 2L }
        }
        val conceptRatio = if (totalConcepts == 0) 0f else (masteredConcepts.toFloat() / totalConcepts).coerceIn(0f, 1f)

        // 2. Due Flashcards & Clearance Ratio
        val totalCards = flashcards.size
        val dueCards = flashcards.count { it.nextReviewAtMillis <= nowMillis }
        val masteredCards = flashcards.count { it.repetitions >= 2L }
        val cardClearanceRatio = when {
            totalCards == 0 -> 0f
            else -> ((totalCards - dueCards).toFloat() / totalCards.toFloat()).coerceIn(0f, 1f)
        }

        // 3. Feynman Completion Progress
        val rubricTargets = sessions.flatMap { s ->
            if (s.feynmanRubrics.isNotEmpty()) {
                s.feynmanRubrics.map { "${s.id}|${it.conceptName.trim().lowercase()}" }
            } else {
                listOf("${s.id}|${s.title.trim().lowercase()}")
            }
        }.toSet()

        val distinctAttemptedConcepts = feynmanAttempts
            .map { "${it.sessionId}|${it.conceptTitle.trim().lowercase()}" }
            .toSet()

        val feynmanTargetCount = maxOf(rubricTargets.size, distinctAttemptedConcepts.size)
        val feynmanCompletedCount = distinctAttemptedConcepts.size.coerceAtMost(feynmanTargetCount.coerceAtLeast(1))
        val feynmanPassedCount = feynmanAttempts.count { it.score >= 75L }
        val feynmanAvg = if (feynmanAttempts.isEmpty()) 0 else {
            feynmanAttempts.map { it.score.toInt() }.average().roundToInt()
        }
        val feynmanRatio = if (feynmanTargetCount == 0) {
            0f
        } else {
            (distinctAttemptedConcepts.size.toFloat() / feynmanTargetCount.toFloat()).coerceIn(0f, 1f)
        }

        // Overall composite score
        val overallPercent = if (totalConcepts == 0 && totalCards == 0 && feynmanAttempts.isEmpty()) {
            0
        } else {
            ((conceptRatio * 0.42f + cardClearanceRatio * 0.30f + feynmanRatio * 0.28f) * 100f)
                .roundToInt()
                .coerceIn(0, 100)
        }

        // 4. Last 7 days ink-study trend
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayFmt = SimpleDateFormat("E", Locale.CHINA)
        val logMap = dailyLogs.associateBy { it.dateKey.ifBlank { it.id } }
        val cal = Calendar.getInstance()
        val trend = (6 downTo 0).map { offset ->
            val dayCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -offset) }
            val date = Date(dayCal.timeInMillis)
            val key = fmt.format(date)
            val log = logMap[key]
            val reviews = log?.reviewCount?.toInt() ?: 0
            val feynmans = log?.feynmanCount?.toInt() ?: 0
            val total = maxOf(log?.activityCount?.toInt() ?: 0, reviews + feynmans)
            val label = if (offset == 0) {
                "今日"
            } else {
                dayFmt.format(date).replace("周", "").replace("星期", "").take(2)
            }
            DailyTrendPoint(
                shortLabel = label,
                reviewCount = reviews,
                feynmanCount = feynmans,
                totalActivity = total
            )
        }

        return LearningDashboardMetrics(
            masteredConceptsCount = masteredConcepts,
            totalConceptsCount = totalConcepts,
            conceptMasteryRatio = conceptRatio,
            dueFlashcardsCount = dueCards,
            totalFlashcardsCount = totalCards,
            masteredFlashcardsCount = masteredCards,
            cardClearanceRatio = cardClearanceRatio,
            feynmanCompletedCount = feynmanCompletedCount,
            feynmanTargetCount = feynmanTargetCount,
            feynmanPassedCount = feynmanPassedCount,
            feynmanAverageScore = feynmanAvg,
            feynmanCompletionRatio = feynmanRatio,
            overallMasteryPercent = overallPercent,
            last7DaysTrend = trend
        )
    }
}

private enum class DashboardChartTab(val label: String) {
    OVERVIEW("三环刻度"),
    TREND("近7日墨迹")
}

/**
 * Warm scholarly paper learning progress dashboard built natively with Jetpack Compose Canvas.
 * Displays mastered concepts count, total due flashcards, and Feynman teach-back completion
 * progress using soft parchment hues (Pine Ink Green, Vermilion Seal, Ochre Amber).
 */
@Composable
fun LearningProgressDashboardCard(
    sessions: List<StudySession>,
    flashcards: List<Flashcard>,
    feynmanAttempts: List<FeynmanAttempt>,
    dailyLogs: List<DailyStudyLog>,
    modifier: Modifier = Modifier,
    onOpenLibrary: (() -> Unit)? = null,
    onStartFlashcardReview: (() -> Unit)? = null,
    onOpenFeynmanLab: (() -> Unit)? = null
) {
    val metrics = remember(sessions, flashcards, feynmanAttempts, dailyLogs) {
        LearningDashboardCalculator.compute(
            sessions = sessions,
            flashcards = flashcards,
            feynmanAttempts = feynmanAttempts,
            dailyLogs = dailyLogs
        )
    }

    var activeTab by remember { mutableStateOf(DashboardChartTab.OVERVIEW) }

    val animConceptRatio by animateFloatAsState(
        targetValue = metrics.conceptMasteryRatio,
        animationSpec = tween(durationMillis = 820, easing = FastOutSlowInEasing),
        label = "concept_ring"
    )
    val animCardRatio by animateFloatAsState(
        targetValue = metrics.cardClearanceRatio,
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
        label = "card_ring"
    )
    val animFeynmanRatio by animateFloatAsState(
        targetValue = metrics.feynmanCompletionRatio,
        animationSpec = tween(durationMillis = 980, easing = FastOutSlowInEasing),
        label = "feynman_ring"
    )

    val extColors = MoWuTheme.colors
    val colorScheme = MaterialTheme.colorScheme

    // Soft scholarly pigment palette for the three dashboard metrics
    val conceptPigment = colorScheme.secondary      // 松烟青 — 已掌握概念
    val dueCardPigment = colorScheme.primary        // 朱砂红 — 待复习卡片
    val feynmanPigment = colorScheme.tertiary       // 赭石金 — 费曼复述进度

    PaperCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("learning_progress_dashboard"),
        containerColor = extColors.cardElevated,
        elevationLevel = PaperElevationLevel.Raised,
        cornerRadius = 18.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header + Mode Switch Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VermilionSealBadge(text = "研习仪盘")
                        Text(
                            text = "学习进度总览",
                            style = MoWuTheme.editorialTypography.chapterHeading,
                            color = colorScheme.onSurface
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "概念掌握 · 间隔复习 · 费曼内化三维度实时追踪",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DashboardChartTab.entries.forEach { tab ->
                        FilterChip(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            label = {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier = Modifier.testTag("dashboard_tab_${tab.name.lowercase()}")
                        )
                    }
                }
            }

            // Responsive Concentric Dial + Metric Legend Tiles
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val isCompact = maxWidth < 340.dp
                if (isCompact) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        ConcentricScholarlyGauge(
                            conceptProgress = animConceptRatio,
                            cardProgress = animCardRatio,
                            feynmanProgress = animFeynmanRatio,
                            overallPercent = metrics.overallMasteryPercent,
                            conceptColor = conceptPigment,
                            cardColor = dueCardPigment,
                            feynmanColor = feynmanPigment,
                            trackColor = extColors.hairlineBorder.copy(alpha = 0.65f),
                            dialSurfaceColor = colorScheme.surfaceContainerLow,
                            modifier = Modifier.size(146.dp)
                        )
                        DashboardMetricsColumn(
                            metrics = metrics,
                            conceptColor = conceptPigment,
                            cardColor = dueCardPigment,
                            feynmanColor = feynmanPigment,
                            onOpenLibrary = onOpenLibrary,
                            onStartFlashcardReview = onStartFlashcardReview,
                            onOpenFeynmanLab = onOpenFeynmanLab
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        ConcentricScholarlyGauge(
                            conceptProgress = animConceptRatio,
                            cardProgress = animCardRatio,
                            feynmanProgress = animFeynmanRatio,
                            overallPercent = metrics.overallMasteryPercent,
                            conceptColor = conceptPigment,
                            cardColor = dueCardPigment,
                            feynmanColor = feynmanPigment,
                            trackColor = extColors.hairlineBorder.copy(alpha = 0.65f),
                            dialSurfaceColor = colorScheme.surfaceContainerLow,
                            modifier = Modifier.size(142.dp)
                        )
                        DashboardMetricsColumn(
                            metrics = metrics,
                            conceptColor = conceptPigment,
                            cardColor = dueCardPigment,
                            feynmanColor = feynmanPigment,
                            onOpenLibrary = onOpenLibrary,
                            onStartFlashcardReview = onStartFlashcardReview,
                            onOpenFeynmanLab = onOpenFeynmanLab,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            HorizontalDivider(color = extColors.hairlineBorder.copy(alpha = 0.75f), thickness = 0.8.dp)

            // Secondary Compose Canvas Visualization: Tri-Metric Ink Bars OR 7-Day Study Curve
            if (activeTab == DashboardChartTab.OVERVIEW) {
                ScholarlyInkProgressBarsCanvas(
                    conceptRatio = animConceptRatio,
                    cardRatio = animCardRatio,
                    feynmanRatio = animFeynmanRatio,
                    conceptSummary = "${metrics.masteredConceptsCount}/${metrics.totalConceptsCount} 概念",
                    cardSummary = "待复习 ${metrics.dueFlashcardsCount} / 共 ${metrics.totalFlashcardsCount} 张",
                    feynmanSummary = "${(metrics.feynmanCompletionRatio * 100).roundToInt()}% (${metrics.feynmanCompletedCount}/${metrics.feynmanTargetCount})",
                    conceptColor = conceptPigment,
                    cardColor = dueCardPigment,
                    feynmanColor = feynmanPigment,
                    trackColor = colorScheme.surfaceContainer,
                    textColor = colorScheme.onSurface,
                    subTextColor = colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(126.dp)
                        .testTag("dashboard_ink_bars_canvas")
                )
            } else {
                SevenDayInkTrendCanvas(
                    points = metrics.last7DaysTrend,
                    lineColor = conceptPigment,
                    barColor = feynmanPigment,
                    gridColor = extColors.hairlineBorder.copy(alpha = 0.7f),
                    labelColor = colorScheme.onSurfaceVariant,
                    cardSurface = extColors.cardElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .testTag("dashboard_trend_canvas")
                )
            }
        }
    }
}

@Composable
private fun ConcentricScholarlyGauge(
    conceptProgress: Float,
    cardProgress: Float,
    feynmanProgress: Float,
    overallPercent: Int,
    conceptColor: Color,
    cardColor: Color,
    feynmanColor: Color,
    trackColor: Color,
    dialSurfaceColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val minSide = minOf(size.width, size.height)
            val center = Offset(size.width / 2f, size.height / 2f)

            // Subtle cream paper inner medallion
            drawCircle(
                color = dialSurfaceColor.copy(alpha = 0.6f),
                radius = minSide * 0.25f,
                center = center
            )

            // Delicate scholarly clock-dial hairline ticks along outer rim
            val tickOuterR = minSide * 0.49f
            val tickInnerR = minSide * 0.465f
            for (i in 0 until 24) {
                val angleRad = (i * 15.0 - 90.0) * PI / 180.0
                val isMajor = i % 6 == 0
                val startR = if (isMajor) tickInnerR - 2.dp.toPx() else tickInnerR
                val p1 = Offset(
                    center.x + (cos(angleRad) * startR).toFloat(),
                    center.y + (sin(angleRad) * startR).toFloat()
                )
                val p2 = Offset(
                    center.x + (cos(angleRad) * tickOuterR).toFloat(),
                    center.y + (sin(angleRad) * tickOuterR).toFloat()
                )
                drawLine(
                    color = trackColor.copy(alpha = if (isMajor) 0.9f else 0.45f),
                    start = p1,
                    end = p2,
                    strokeWidth = if (isMajor) 1.3.dp.toPx() else 0.8.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            val strokePx = 7.5.dp.toPx()
            val gapPx = 4.5.dp.toPx()

            val radii = listOf(
                minSide * 0.415f,
                minSide * 0.415f - strokePx - gapPx,
                minSide * 0.415f - (strokePx + gapPx) * 2f
            )
            val values = listOf(
                conceptProgress.coerceIn(0f, 1f),
                cardProgress.coerceIn(0f, 1f),
                feynmanProgress.coerceIn(0f, 1f)
            )
            val colors = listOf(conceptColor, cardColor, feynmanColor)

            radii.forEachIndexed { idx, r ->
                if (r > 8f) {
                    val topLeft = Offset(center.x - r, center.y - r)
                    val arcSize = Size(r * 2f, r * 2f)
                    // Track ring
                    drawArc(
                        color = trackColor,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                    // Active progress sweep (render subtle 4-degree dot when 0 so ring identity stays legible)
                    val sweep = (values[idx] * 360f).coerceAtLeast(if (values[idx] > 0f) 10f else 0f)
                    if (sweep > 0f) {
                        drawArc(
                            color = colors[idx],
                            startAngle = -90f,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    }
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$overallPercent%",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = ScholarlySerifFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "综合掌握",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DashboardMetricsColumn(
    metrics: LearningDashboardMetrics,
    conceptColor: Color,
    cardColor: Color,
    feynmanColor: Color,
    onOpenLibrary: (() -> Unit)?,
    onStartFlashcardReview: (() -> Unit)?,
    onOpenFeynmanLab: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DashboardMetricRowItem(
            dotColor = conceptColor,
            label = "已掌握概念",
            value = "${metrics.masteredConceptsCount} / ${metrics.totalConceptsCount}",
            footnote = "共沉淀 ${metrics.totalConceptsCount} 个知识节点",
            onClick = onOpenLibrary,
            testTag = "dashboard_metric_concepts"
        )
        DashboardMetricRowItem(
            dotColor = cardColor,
            label = "待复习卡片",
            value = "${metrics.dueFlashcardsCount} 张",
            footnote = "文库共 ${metrics.totalFlashcardsCount} 张 · 已熟练 ${metrics.masteredFlashcardsCount}",
            onClick = onStartFlashcardReview,
            testTag = "dashboard_metric_due_cards"
        )
        DashboardMetricRowItem(
            dotColor = feynmanColor,
            label = "费曼复述进度",
            value = "${(metrics.feynmanCompletionRatio * 100).roundToInt()}%",
            footnote = if (metrics.feynmanAverageScore > 0) {
                "已完成 ${metrics.feynmanCompletedCount}/${metrics.feynmanTargetCount} · 均分 ${metrics.feynmanAverageScore}"
            } else {
                "已完成 ${metrics.feynmanCompletedCount}/${metrics.feynmanTargetCount} 项检验"
            },
            onClick = onOpenFeynmanLab,
            testTag = "dashboard_metric_feynman"
        )
    }
}

@Composable
private fun DashboardMetricRowItem(
    dotColor: Color,
    label: String,
    value: String,
    footnote: String,
    onClick: (() -> Unit)?,
    testTag: String
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .testTag(testTag),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f),
        border = BorderStroke(0.7.dp, dotColor.copy(alpha = 0.28f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = ScholarlySerifFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = dotColor
                    )
                }
                Text(
                    text = footnote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Custom Compose Canvas horizontal ink-brush progress bars for the three core study indicators.
 */
@Composable
private fun ScholarlyInkProgressBarsCanvas(
    conceptRatio: Float,
    cardRatio: Float,
    feynmanRatio: Float,
    conceptSummary: String,
    cardSummary: String,
    feynmanSummary: String,
    conceptColor: Color,
    cardColor: Color,
    feynmanColor: Color,
    trackColor: Color,
    textColor: Color,
    subTextColor: Color,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = TextStyle(
        fontFamily = ScholarlySerifFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        color = textColor
    )
    val valueStyle = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        color = subTextColor
    )

    val rows = listOf(
        Triple("已掌握概念比例", conceptSummary, conceptRatio to conceptColor),
        Triple("卡片复习清零率", cardSummary, cardRatio to cardColor),
        Triple("费曼复述完成度", feynmanSummary, feynmanRatio to feynmanColor)
    )

    Canvas(modifier = modifier) {
        val rowHeight = size.height / 3f
        val barHeight = 9.dp.toPx()
        val corner = CornerRadius(barHeight / 2f, barHeight / 2f)

        rows.forEachIndexed { idx, (title, summary, pair) ->
            val (ratio, pigment) = pair
            val rowTop = idx * rowHeight

            val titleLayout = textMeasurer.measure(AnnotatedString(title), style = labelStyle)
            val valLayout = textMeasurer.measure(AnnotatedString(summary), style = valueStyle)

            drawText(
                textLayoutResult = titleLayout,
                topLeft = Offset(0f, rowTop + 2.dp.toPx())
            )
            drawText(
                textLayoutResult = valLayout,
                topLeft = Offset(
                    x = (size.width - valLayout.size.width).coerceAtLeast(titleLayout.size.width + 8.dp.toPx()),
                    y = rowTop + 3.dp.toPx()
                )
            )

            val barTop = rowTop + titleLayout.size.height + 7.dp.toPx()
            // Parchment ruler track
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(0f, barTop),
                size = Size(size.width, barHeight),
                cornerRadius = corner
            )
            // Subtle 25/50/75% paper graduation marks
            listOf(0.25f, 0.5f, 0.75f).forEach { mark ->
                val x = size.width * mark
                drawLine(
                    color = subTextColor.copy(alpha = 0.22f),
                    start = Offset(x, barTop),
                    end = Offset(x, barTop + barHeight),
                    strokeWidth = 0.8.dp.toPx()
                )
            }
            // Filled ink pigment bar
            val clamped = ratio.coerceIn(0f, 1f)
            val fillWidth = (size.width * clamped).coerceAtLeast(if (clamped > 0f) barHeight else 0f)
            if (fillWidth > 0f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            pigment.copy(alpha = 0.78f),
                            pigment
                        ),
                        startX = 0f,
                        endX = fillWidth
                    ),
                    topLeft = Offset(0f, barTop),
                    size = Size(fillWidth, barHeight),
                    cornerRadius = corner
                )
            }
        }
    }
}

/**
 * Custom Compose Canvas 7-day ink-wash curve & bar chart using warm scholarly paper ruling lines.
 */
@Composable
private fun SevenDayInkTrendCanvas(
    points: List<DailyTrendPoint>,
    lineColor: Color,
    barColor: Color,
    gridColor: Color,
    labelColor: Color,
    cardSurface: Color,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val axisStyle = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        color = labelColor
    )

    Canvas(modifier = modifier) {
        if (points.isEmpty()) return@Canvas

        val topPad = 14.dp.toPx()
        val bottomLabelH = 22.dp.toPx()
        val leftPad = 14.dp.toPx()
        val rightPad = 14.dp.toPx()
        val chartW = (size.width - leftPad - rightPad).coerceAtLeast(40f)
        val chartH = (size.height - topPad - bottomLabelH).coerceAtLeast(40f)
        val baselineY = topPad + chartH

        // Horizontal parchment ledger dashed baselines
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
        listOf(0f, 0.5f, 1f).forEach { frac ->
            val y = topPad + chartH * frac
            drawLine(
                color = gridColor,
                start = Offset(leftPad, y),
                end = Offset(size.width - rightPad, y),
                strokeWidth = 0.9.dp.toPx(),
                pathEffect = if (frac < 1f) dash else null
            )
        }

        val maxVal = maxOf(4, points.maxOf { it.totalActivity })
        val stepX = if (points.size <= 1) 0f else chartW / (points.size - 1)
        val barWidth = 10.dp.toPx()

        val coords = points.mapIndexed { idx, pt ->
            val x = leftPad + idx * stepX
            val normalized = (pt.totalActivity.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
            val y = baselineY - normalized * chartH
            Offset(x, y)
        }

        // Soft ochre pillars for Feynman practice volume
        points.forEachIndexed { idx, pt ->
            if (pt.feynmanCount > 0) {
                val x = leftPad + idx * stepX
                val barH = ((pt.feynmanCount.toFloat() / maxVal.toFloat()).coerceIn(0.08f, 1f)) * chartH
                drawRoundRect(
                    color = barColor.copy(alpha = 0.28f),
                    topLeft = Offset(x - barWidth / 2f, baselineY - barH),
                    size = Size(barWidth, barH),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
            }
        }

        // Smooth cubic Bezier area wash + pine-ink curve for overall review/activity cadence
        val curvePath = Path().apply {
            moveTo(coords.first().x, coords.first().y)
            for (i in 0 until coords.lastIndex) {
                val p0 = coords[i]
                val p1 = coords[i + 1]
                val midX = (p0.x + p1.x) / 2f
                cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
            }
        }
        val areaPath = Path().apply {
            addPath(curvePath)
            lineTo(coords.last().x, baselineY)
            lineTo(coords.first().x, baselineY)
            close()
        }
        drawPath(
            path = areaPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    lineColor.copy(alpha = 0.22f),
                    lineColor.copy(alpha = 0.02f)
                ),
                startY = topPad,
                endY = baselineY
            )
        )
        drawPath(
            path = curvePath,
            color = lineColor,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
        )

        // Data points & day labels
        coords.forEachIndexed { idx, ptOffset ->
            val pt = points[idx]
            drawCircle(
                color = cardSurface,
                radius = 4.5.dp.toPx(),
                center = ptOffset
            )
            drawCircle(
                color = lineColor,
                radius = 3.dp.toPx(),
                center = ptOffset
            )

            if (pt.totalActivity > 0) {
                val numLayout = textMeasurer.measure(AnnotatedString("${pt.totalActivity}"), style = axisStyle)
                drawText(
                    textLayoutResult = numLayout,
                    topLeft = Offset(
                        x = (ptOffset.x - numLayout.size.width / 2f).coerceIn(0f, size.width - numLayout.size.width),
                        y = (ptOffset.y - numLayout.size.height - 4.dp.toPx()).coerceAtLeast(0f)
                    )
                )
            }

            val dayLayout = textMeasurer.measure(AnnotatedString(pt.shortLabel), style = axisStyle)
            drawText(
                textLayoutResult = dayLayout,
                topLeft = Offset(
                    x = (ptOffset.x - dayLayout.size.width / 2f).coerceIn(0f, size.width - dayLayout.size.width),
                    y = baselineY + 5.dp.toPx()
                )
            )
        }
    }
}
