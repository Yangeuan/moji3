package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.DailyStudyLog
import com.example.data.model.FeynmanAttempt
import com.example.data.model.Flashcard
import com.example.data.model.MisconceptionItem
import com.example.data.model.QuizQuestion
import com.example.data.model.StudySession
import com.example.data.model.UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.ui.components.EmptyStudyState
import com.example.ui.components.ErrorRecoveryCard
import com.example.ui.components.LearningProgressDashboardCard
import com.example.ui.components.MasteryProgressRing
import com.example.ui.components.PaperCard
import com.example.ui.components.ScholarlySectionHeader
import com.example.ui.components.SourcePill
import com.example.ui.components.VermilionSealBadge
import com.example.viewmodel.ImportChannel

@Composable
fun StudioHomeScreen(
    sessionsState: UiState<List<StudySession>>,
    flashcardsState: UiState<List<Flashcard>>,
    quizzesState: UiState<List<QuizQuestion>>,
    misconceptionsState: UiState<List<MisconceptionItem>>,
    feynmanState: UiState<List<FeynmanAttempt>>,
    dailyLogs: List<DailyStudyLog>,
    dailyGoalCards: Int,
    onOpenImport: () -> Unit,
    onOpenImportChannel: (ImportChannel) -> Unit = { onOpenImport() },
    onStartFlashcardReview: () -> Unit,
    onStartQuizPractice: () -> Unit,
    onOpenFeynmanLab: () -> Unit,
    onOpenSession: (String) -> Unit,
    onToggleMisconception: (MisconceptionItem) -> Unit,
    onOpenLibrary: () -> Unit
) {
    val sessions = (sessionsState as? UiState.Success)?.data.orEmpty()
    val flashcards = (flashcardsState as? UiState.Success)?.data.orEmpty()
    val quizzes = (quizzesState as? UiState.Success)?.data.orEmpty()
    val misconceptions = (misconceptionsState as? UiState.Success)?.data.orEmpty()
    val feynmanAttempts = (feynmanState as? UiState.Success)?.data.orEmpty()

    val now = remember(flashcards) { System.currentTimeMillis() }
    val dueCards = remember(flashcards, now) { flashcards.filter { it.nextReviewAtMillis <= now } }
    val masteredCards = remember(flashcards) { flashcards.count { it.repetitions >= 2L } }
    val unresolvedMisconceptions = remember(misconceptions) { misconceptions.filter { !it.resolved } }
    val masteryRatio = if (flashcards.isEmpty()) 0f else masteredCards.toFloat() / flashcards.size.toFloat()
    val todayKey = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val todayReviewed = remember(dailyLogs, todayKey) {
        dailyLogs.firstOrNull { it.dateKey == todayKey || it.id == todayKey }?.reviewCount?.toInt() ?: 0
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Editorial Masthead
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VermilionSealBadge(text = "研习台")
                        Text(
                            text = "墨悟",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "把与 GPT / DeepSeek 的对话，转化为长久真知",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FilledTonalButton(
                    onClick = onOpenImport,
                    modifier = Modifier.testTag("studio_import_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "导入对话", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("导入")
                }
            }
        }

        // Error surfacing if any Firestore listener failed
        val firstError = listOf(sessionsState, flashcardsState, quizzesState, misconceptionsState)
            .filterIsInstance<UiState.Error>()
            .firstOrNull()
        if (firstError != null) {
            item {
                ErrorRecoveryCard(message = firstError.message)
            }
        }

        // Hero Daily Review Card
        item {
            PaperCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = com.example.ui.theme.MoWuTheme.colors.cardElevated,
                elevationLevel = com.example.ui.theme.PaperElevationLevel.Raised
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    MasteryProgressRing(
                        progress = masteryRatio,
                        centerLabel = "${dueCards.size}",
                        centerSubLabel = "待复习"
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (dueCards.isNotEmpty()) {
                                "今日有 ${dueCards.size} 张知识卡到期"
                            } else if (flashcards.isNotEmpty()) {
                                "今日间隔复习已清零"
                            } else {
                                "开启你的第一篇对话研习"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (flashcards.isNotEmpty()) {
                                "今日目标 $todayReviewed / $dailyGoalCards 张 · 已熟练 $masteredCards / ${flashcards.size} 张 · 共 ${sessions.size} 篇"
                            } else {
                                "粘贴、截图、分享或导入 ChatGPT / DeepSeek 聊天记录，一键提炼笔记与复习卡片。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (flashcards.isNotEmpty() && dailyGoalCards > 0) {
                            val goalProgress = (todayReviewed.toFloat() / dailyGoalCards.toFloat()).coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = { goalProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = MaterialTheme.colorScheme.secondary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = if (flashcards.isNotEmpty()) onStartFlashcardReview else onOpenImport,
                            modifier = Modifier.testTag("hero_primary_cta"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(
                                imageVector = if (flashcards.isNotEmpty()) Icons.Outlined.PlayArrow else Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (flashcards.isNotEmpty()) "开始今日复习" else "导入对话开始学习")
                        }
                    }
                }
            }
        }

        // Fast 1-Tap Import Channel Strip (Paste / Link / Screenshot / File)
        item {
            QuickImportChannelRow(onSelectChannel = onOpenImportChannel)
        }

        // Quick Active-Learning Actions Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                QuickPracticeTile(
                    icon = Icons.Outlined.Quiz,
                    title = "随堂测验",
                    subtitle = "${quizzes.size} 道题",
                    onClick = onStartQuizPractice,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_quiz_tile")
                )
                QuickPracticeTile(
                    icon = Icons.Outlined.Psychology,
                    title = "费曼复述",
                    subtitle = "${feynmanAttempts.size} 次检验",
                    onClick = onOpenFeynmanLab,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_feynman_tile")
                )
            }
        }

        // Compose Canvas Scholarly Learning Progress Dashboard
        item {
            LearningProgressDashboardCard(
                sessions = sessions,
                flashcards = flashcards,
                feynmanAttempts = feynmanAttempts,
                dailyLogs = dailyLogs,
                onOpenLibrary = onOpenLibrary,
                onStartFlashcardReview = onStartFlashcardReview,
                onOpenFeynmanLab = onOpenFeynmanLab
            )
        }

        // Unresolved Misconception Spotlight
        if (unresolvedMisconceptions.isNotEmpty()) {
            item {
                ScholarlySectionHeader(
                    indexLabel = "01",
                    title = "思维盲区与误区纠偏"
                )
            }
            val topTrap = unresolvedMisconceptions.first()
            item {
                PaperCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.32f),
                    borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Lightbulb,
                                contentDescription = "误区提示",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "来自《${topTrap.sessionTitle}》",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "误区：${topTrap.trapSummary}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "纠偏：${topTrap.correction}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = { onOpenSession(topTrap.sessionId) }) {
                                Text("回看原篇")
                            }
                            OutlinedButton(
                                onClick = { onToggleMisconception(topTrap) },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("已攻克")
                            }
                        }
                    }
                }
            }
        }

        // Recent Distilled Study Sessions
        item {
            ScholarlySectionHeader(
                indexLabel = if (unresolvedMisconceptions.isNotEmpty()) "02" else "01",
                title = "最近研习篇章",
                trailing = if (sessions.isNotEmpty()) {
                    {
                        TextButton(onClick = onOpenLibrary) {
                            Text("全部文库")
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                } else null
            )
        }

        if (sessionsState is UiState.Loading) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp)
                }
            }
        } else if (sessions.isEmpty()) {
            item {
                EmptyStudyState(
                    title = "书案尚空，静待第一卷对话",
                    subtitle = "把你在 ChatGPT 或 DeepSeek 中的精彩讨论粘贴或分享到这里，墨悟将为你沉淀结构笔记、思维脉络与间隔复习卡。",
                    actionLabel = "立即导入对话",
                    onAction = onOpenImport
                )
            }
        } else {
            items(sessions.take(5), key = { it.id }) { session ->
                SessionPreviewCard(
                    session = session,
                    onClick = { onOpenSession(session.id) }
                )
            }
        }
    }
}

@Composable
private fun QuickPracticeTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    PaperCard(
        modifier = modifier,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(24.dp)
            )
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun SessionPreviewCard(
    session: StudySession,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    PaperCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("session_card_${session.id}"),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                    SourcePill(source = session.sourceEnum)
                    Text(
                        text = session.topic,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "${session.cardCount} 卡 · ${session.quizCount} 题",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Medium
                )
            }
            Text(
                text = session.title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = session.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuickImportChannelRow(
    onSelectChannel: (ImportChannel) -> Unit
) {
    val entries: List<Triple<ImportChannel, ImageVector, String>> = listOf(
        Triple(ImportChannel.PASTE, Icons.Outlined.ContentPaste, "贴对话"),
        Triple(ImportChannel.LINK, Icons.Outlined.Link, "抓链接"),
        Triple(ImportChannel.SCREENSHOT, Icons.Outlined.Image, "识截图"),
        Triple(ImportChannel.FILE, Icons.Outlined.UploadFile, "导文件")
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        entries.forEach { (channel, icon, label) ->
            Surface(
                onClick = { onSelectChannel(channel) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("studio_quick_import_${channel.name.lowercase()}"),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = androidx.compose.foundation.BorderStroke(
                    width = 1.dp,
                    color = com.example.ui.theme.LocalMoWuColors.current.hairlineBorder
                )
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 11.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

