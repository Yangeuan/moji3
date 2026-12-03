package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import com.example.R
import com.example.data.ai.AiEngineConfigState
import com.example.data.ai.AiProviderProfile
import com.example.data.firebase.onGoogleSignInClicked
import com.example.data.model.ConversationSource
import com.example.data.model.DailyStudyLog
import com.example.data.model.DistillationTemplate
import com.example.data.model.FeynmanAttempt
import com.example.data.model.Flashcard
import com.example.data.model.MisconceptionItem
import com.example.data.model.QuizQuestion
import com.example.data.model.QuizStatus
import com.example.data.model.StudySession
import com.example.data.preferences.UserPreferences
import com.example.domain.ExportFormatter
import com.example.domain.StudyBackupManager
import com.example.domain.StudyLibrarySnapshot
import com.example.ui.components.AiEngineSwitcherPanel
import com.example.ui.components.LearningProgressDashboardCard
import com.example.ui.components.PaperCard
import com.example.ui.components.ScholarlySectionHeader
import com.example.ui.components.VermilionSealBadge
import com.example.ui.theme.LocalMoWuColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    currentUserId: String,
    displayName: String,
    email: String,
    isLocalMode: Boolean,
    isSignedInToGoogle: Boolean,
    aiConfig: AiEngineConfigState,
    sessions: List<StudySession>,
    flashcards: List<Flashcard>,
    quizzes: List<QuizQuestion>,
    misconceptions: List<MisconceptionItem>,
    feynmanAttempts: List<FeynmanAttempt>,
    dailyLogs: List<DailyStudyLog>,
    preferences: UserPreferences,
    onToggleDarkTheme: (Boolean) -> Unit,
    onSwitchToLocalMode: () -> Unit,
    onSwitchToCloudMode: () -> Unit,
    onSelectAiProfileId: (String?) -> Unit,
    onUpsertAiProfile: (AiProviderProfile) -> Unit,
    onImportAiProfiles: (List<AiProviderProfile>) -> Unit,
    onSelectAiModel: (String, String, List<String>?) -> Unit,
    onUpdateAiFastRouting: (String?, String) -> Unit,
    onDeleteAiProfile: (String) -> Unit,
    onSelectDefaultSource: (ConversationSource) -> Unit,
    onSelectDefaultTemplate: (DistillationTemplate) -> Unit,
    onSelectDailyGoal: (Int) -> Unit,
    onToggleReminder: (Boolean, Int) -> Unit,
    onSendTestReminder: () -> Unit,
    onShowMessage: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var isSwitchingCloud by remember { mutableStateOf(false) }
    var isMigratingOrRestoring by remember { mutableStateOf(false) }

    // API 33+ runtime POST_NOTIFICATIONS launcher (Google Play policy compliant)
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onToggleReminder(true, preferences.reminderHour)
            onShowMessage("已开启每日 ${preferences.reminderHour}:00 复习提醒")
        } else {
            onShowMessage("未授予通知权限，无法发送每日复习提醒")
        }
    }

    // SAF zero-permission global Anki CSV export
    val exportAllAnkiLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            try {
                val csv = ExportFormatter.formatFlashcardsAsAnkiCsv(flashcards)
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                    out.write(csv.toByteArray(Charsets.UTF_8))
                }
                onShowMessage("已导出全库 ${flashcards.size} 张 Anki 卡片 (CSV)")
            } catch (e: Exception) {
                onShowMessage("导出失败：${e.localizedMessage ?: "未知错误"}")
            }
        }
    }

    // SAF zero-permission full-library JSON backup (excludes all API keys & tokens)
    val exportBackupJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val json = withContext(Dispatchers.IO) {
                        val snapshot = StudyLibrarySnapshot(
                            sessions = sessions,
                            flashcards = flashcards,
                            quizzes = quizzes,
                            misconceptions = misconceptions,
                            feynmanAttempts = feynmanAttempts,
                            dailyLogs = dailyLogs
                        )
                        StudyBackupManager.encodeBackupJson(snapshot)
                    }
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        }
                    }
                    onShowMessage("已安全备份 ${sessions.size} 篇笔记与 ${flashcards.size} 张卡片（不含任何 API 密钥）")
                } catch (e: Exception) {
                    onShowMessage("备份失败：${e.localizedMessage ?: "未知错误"}")
                }
            }
        }
    }

    // SAF zero-permission full-library JSON restore
    val importBackupJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            isMigratingOrRestoring = true
            scope.launch {
                val raw = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    }.getOrNull()
                }
                if (raw.isNullOrBlank()) {
                    isMigratingOrRestoring = false
                    onShowMessage("无法读取所选备份文件")
                    return@launch
                }
                val decoded = StudyBackupManager.decodeBackupJson(raw)
                decoded.onFailure { err ->
                    isMigratingOrRestoring = false
                    onShowMessage(err.localizedMessage ?: "备份文件解析失败")
                }.onSuccess { snapshot ->
                    val res = if (isLocalMode) {
                        StudyBackupManager.restoreIntoLocal(context, currentUserId, snapshot)
                    } else {
                        StudyBackupManager.restoreIntoCloud(context, currentUserId, sessions, snapshot)
                    }
                    isMigratingOrRestoring = false
                    res.onSuccess { summary ->
                        val skippedNote = if (summary.skippedDuplicateSessions > 0) {
                            "，自动跳过 ${summary.skippedDuplicateSessions} 篇重复笔记"
                        } else ""
                        onShowMessage("恢复成功：新增 ${summary.importedSessions} 篇笔记、${summary.importedCards} 张卡片、${summary.importedFeynman} 次费曼记录$skippedNote")
                    }.onFailure { err ->
                        onShowMessage("恢复失败：${err.localizedMessage ?: "未知错误"}")
                    }
                }
            }
        }
    }

    val masteredCards = remember(flashcards) { flashcards.count { it.repetitions >= 2L } }
    val answeredQuizzes = remember(quizzes) { quizzes.filter { it.statusEnum != QuizStatus.UNANSWERED } }
    val quizAccuracy = remember(answeredQuizzes) {
        if (answeredQuizzes.isEmpty()) 0 else {
            (answeredQuizzes.count { it.statusEnum == QuizStatus.CORRECT } * 100) / answeredQuizzes.size
        }
    }
    val resolvedTraps = remember(misconceptions) { misconceptions.count { it.resolved } }
    val avgFeynman = remember(feynmanAttempts) {
        if (feynmanAttempts.isEmpty()) 0 else {
            (feynmanAttempts.sumOf { it.score } / feynmanAttempts.size).toInt()
        }
    }

    // Build 30-day activity map merging dailyLogs + fallback timestamps from sessions/feynman
    val heatmapData = remember(dailyLogs, sessions, feynmanAttempts) {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val countsByDay = mutableMapOf<String, Int>()
        dailyLogs.forEach { log ->
            val key = log.dateKey.ifBlank { log.id }
            if (key.isNotBlank()) {
                countsByDay[key] = (countsByDay[key] ?: 0) + log.activityCount.toInt()
            }
        }
        sessions.forEach { s ->
            s.createdAt?.toDate()?.let { d ->
                val k = fmt.format(d)
                if ((countsByDay[k] ?: 0) == 0) countsByDay[k] = 1
            }
        }
        feynmanAttempts.forEach { f ->
            f.createdAt?.toDate()?.let { d ->
                val k = fmt.format(d)
                if ((countsByDay[k] ?: 0) == 0) countsByDay[k] = 1
            }
        }

        val cal = Calendar.getInstance()
        val last30 = mutableListOf<Pair<String, Int>>()
        for (offset in 29 downTo 0) {
            val c = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -offset) }
            val key = fmt.format(Date(c.timeInMillis))
            last30.add(key to (countsByDay[key] ?: 0))
        }
        // Compute current streak
        var streak = 0
        for (i in last30.lastIndex downTo 0) {
            if (last30[i].second > 0) streak++ else if (i < last30.lastIndex) break
        }
        last30 to streak
    }

    // Per-topic mastery breakdown
    val topicMasteryList = remember(flashcards) {
        flashcards
            .groupBy { it.topic.ifBlank { "综合研习" } }
            .map { (topic, cards) ->
                val mastered = cards.count { it.repetitions >= 2L }
                Triple(topic, mastered, cards.size)
            }
            .sortedByDescending { it.third }
            .take(6)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VermilionSealBadge(text = "档案")
                Text(
                    text = "研习印记",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        // Account & Storage Mode Card (Local Room <-> Google Cloud Sync)
        item {
            PaperCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = if (isLocalMode) Icons.Outlined.PhoneAndroid else Icons.Outlined.Person,
                            contentDescription = "用户状态",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = displayName.ifBlank { "墨悟研习者" },
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                VermilionSealBadge(
                                    text = if (isLocalMode) "免登录本地版" else "云端同步版",
                                    color = if (isLocalMode) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                                )
                            }
                            Text(
                                text = email.ifBlank {
                                    if (isLocalMode) "本机 Room 数据库 · 无需账号" else "已通过 Google 账号登录"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    HorizontalDivider(color = LocalMoWuColors.current.hairlineBorder)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isLocalMode) Icons.Outlined.PhoneAndroid else Icons.Outlined.CloudDone,
                            contentDescription = "存储模式状态",
                            tint = if (isLocalMode) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isLocalMode) {
                                "当前为免登录本地版：笔记、卡片与进度均存于本机 Room 数据库，AI 对话提炼与费曼评估仍可正常使用。"
                            } else {
                                "Firebase Firestore 云端实时同步已开启，支持跨设备恢复；也可随时切换为免登录本地版。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isLocalMode) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                        )
                    }

                    if (isLocalMode) {
                        Button(
                            onClick = {
                                if (isSignedInToGoogle) {
                                    onSwitchToCloudMode()
                                } else {
                                    isSwitchingCloud = true
                                    onGoogleSignInClicked(
                                        context = context,
                                        credentialManager = credentialManager,
                                        onAuthSuccess = {
                                            isSwitchingCloud = false
                                            onSwitchToCloudMode()
                                        },
                                        onAuthError = { msg ->
                                            isSwitchingCloud = false
                                            onShowMessage(msg)
                                        },
                                        scope = scope,
                                        onAuthCancelled = {
                                            isSwitchingCloud = false
                                        }
                                    )
                                }
                            },
                            enabled = !isSwitchingCloud,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("switch_to_cloud_mode_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            if (isSwitchingCloud) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("正在连接 Google 云端…")
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.CloudSync,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (isSignedInToGoogle) "切回 Google 云端同步版" else "登录 Google 切换为云端同步版"
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (isSignedInToGoogle) {
                                Button(
                                    onClick = {
                                        isMigratingOrRestoring = true
                                        scope.launch {
                                            val res = StudyBackupManager.migrateLocalRoomToCloud(
                                                context = context,
                                                cloudUserId = currentUserId,
                                                existingCloudSessions = sessions
                                            )
                                            isMigratingOrRestoring = false
                                            res.onSuccess { summary ->
                                                val skippedText = if (summary.skippedDuplicateSessions > 0) {
                                                    "（跳过 ${summary.skippedDuplicateSessions} 篇重复）"
                                                } else ""
                                                onShowMessage("本机合并同步完成：上传 ${summary.importedSessions} 篇笔记、${summary.importedCards} 张卡片$skippedText")
                                            }.onFailure { err ->
                                                onShowMessage(err.localizedMessage ?: "迁移失败")
                                            }
                                        }
                                    },
                                    enabled = !isMigratingOrRestoring,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("migrate_local_to_cloud_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    if (isMigratingOrRestoring) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("正在合并迁移本机学习记录…")
                                    } else {
                                        Icon(
                                            imageVector = Icons.Outlined.CloudUpload,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("将本机离线记录一键合并到云端")
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = onSwitchToLocalMode,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("switch_to_local_mode_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PhoneAndroid,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("切换为免登录本地版（本机离线存储）")
                            }
                        }
                    }
                }
            }
        }

        // Compose Canvas Scholarly Learning Progress Dashboard
        item {
            LearningProgressDashboardCard(
                sessions = sessions,
                flashcards = flashcards,
                feynmanAttempts = feynmanAttempts,
                dailyLogs = dailyLogs
            )
        }

        // 30-Day Ink Study Heatmap
        item {
            ScholarlySectionHeader(
                indexLabel = "01",
                title = "近 30 日研习热力图"
            )
        }
        item {
            val (days, streak) = heatmapData
            val activeDays = days.count { it.second > 0 }
            PaperCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("study_heatmap_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "累计活跃 $activeDays 天 · 连续研习 $streak 天",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("浅", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            listOf(0.12f, 0.35f, 0.65f, 1f).forEach { alpha ->
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(
                                            if (alpha <= 0.15f) MaterialTheme.colorScheme.surfaceContainerHigh
                                            else MaterialTheme.colorScheme.secondary.copy(alpha = alpha)
                                        )
                                )
                            }
                            Text("深", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    // 3 rows x 10 columns clean grid
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        days.chunked(10).forEach { rowDays ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rowDays.forEach { (_, count) ->
                                    val cellColor = when {
                                        count <= 0 -> MaterialTheme.colorScheme.surfaceContainerHigh
                                        count <= 2 -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
                                        count <= 5 -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.68f)
                                        else -> MaterialTheme.colorScheme.secondary
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(cellColor)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Core Learning Stats
        item {
            ScholarlySectionHeader(indexLabel = "02", title = "学习沉淀统计")
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricBox(
                        value = "${sessions.size}",
                        label = "研习对话篇数",
                        modifier = Modifier.weight(1f)
                    )
                    MetricBox(
                        value = "$masteredCards / ${flashcards.size}",
                        label = "已熟练知识卡",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricBox(
                        value = if (answeredQuizzes.isEmpty()) "—" else "$quizAccuracy%",
                        label = "随堂测验正确率",
                        modifier = Modifier.weight(1f)
                    )
                    MetricBox(
                        value = "$resolvedTraps / ${misconceptions.size}",
                        label = "已攻克误区数",
                        modifier = Modifier.weight(1f)
                    )
                }
                MetricBox(
                    value = if (feynmanAttempts.isEmpty()) "尚未复述" else "$avgFeynman 分（共 ${feynmanAttempts.size} 次）",
                    label = "费曼复述平均理解分",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Topic Mastery Breakdown
        if (topicMasteryList.isNotEmpty()) {
            item {
                ScholarlySectionHeader(indexLabel = "03", title = "分主题掌握度分布")
            }
            item {
                PaperCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        topicMasteryList.forEach { (topic, mastered, total) ->
                            val ratio = if (total == 0) 0f else mastered.toFloat() / total.toFloat()
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = topic,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "$mastered / $total 卡 (${(ratio * 100).toInt()}%)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = MaterialTheme.colorScheme.secondary,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                            }
                        }
                    }
                }
            }
        }

        // CC-Switch Style AI Engine & Custom API Manager
        item {
            ScholarlySectionHeader(
                indexLabel = if (topicMasteryList.isNotEmpty()) "04" else "03",
                title = "结构化 AI 引擎与自定义 API"
            )
        }

        item {
            AiEngineSwitcherPanel(
                config = aiConfig,
                onSelectProfileId = onSelectAiProfileId,
                onUpsertProfile = onUpsertAiProfile,
                onImportProfiles = onImportAiProfiles,
                onSelectModel = onSelectAiModel,
                onUpdateFastRouting = onUpdateAiFastRouting,
                onDeleteProfile = onDeleteAiProfile,
                onShowMessage = onShowMessage
            )
        }

        // Persistent Preferences & Daily Review Reminder
        item {
            ScholarlySectionHeader(
                indexLabel = if (topicMasteryList.isNotEmpty()) "05" else "04",
                title = "研习偏好与复习提醒"
            )
        }

        item {
            PaperCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Dark Theme Switch
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DarkMode,
                                contentDescription = "夜间阅读模式",
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = "松烟深色模式",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (preferences.isDarkTheme) "当前：夜间松烟护眼纸感" else "当前：日间温润宣纸质感",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = preferences.isDarkTheme,
                            onCheckedChange = onToggleDarkTheme,
                            modifier = Modifier.testTag("dark_theme_switch")
                        )
                    }

                    com.example.ui.components.WarmPaperThemeSpecimenCard(
                        isDarkTheme = preferences.isDarkTheme
                    )

                    HorizontalDivider(color = LocalMoWuColors.current.hairlineBorder)

                    // Daily Review Reminder Toggle + Hour Selector
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.NotificationsActive,
                                contentDescription = "每日复习提醒",
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Column {
                                Text(
                                    text = "每日间隔复习提醒",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (preferences.reminderEnabled) {
                                        "已设定每天 ${preferences.reminderHour}:00 温和提醒"
                                    } else {
                                        "按遗忘曲线定时提醒，防止笔记吃灰"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = preferences.reminderEnabled,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.POST_NOTIFICATIONS
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            onToggleReminder(true, preferences.reminderHour)
                                        } else {
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    } else {
                                        onToggleReminder(true, preferences.reminderHour)
                                    }
                                } else {
                                    onToggleReminder(false, preferences.reminderHour)
                                }
                            },
                            modifier = Modifier.testTag("daily_reminder_switch")
                        )
                    }

                    if (preferences.reminderEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(8, 12, 20, 21, 22).forEach { hour ->
                                    FilterChip(
                                        selected = preferences.reminderHour == hour,
                                        onClick = { onToggleReminder(true, hour) },
                                        label = { Text("${hour.toString().padStart(2, '0')}:00") }
                                    )
                                }
                            }
                            TextButton(
                                onClick = onSendTestReminder,
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text("立即发送一条测试提醒")
                            }
                        }
                    }

                    HorizontalDivider(color = LocalMoWuColors.current.hairlineBorder)

                    // Daily Review Goal
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "每日卡片复习目标（${preferences.dailyGoalCards} 张/天）",
                            style = MaterialTheme.typography.titleSmall
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(5, 10, 15, 20).forEach { goal ->
                                FilterChip(
                                    selected = preferences.dailyGoalCards == goal,
                                    onClick = { onSelectDailyGoal(goal) },
                                    label = { Text("$goal 张") }
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = LocalMoWuColors.current.hairlineBorder)

                    // Default Conversation Source
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "默认导入对话来源",
                            style = MaterialTheme.typography.titleSmall
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ConversationSource.entries.forEach { src ->
                                FilterChip(
                                    selected = preferences.defaultSource == src,
                                    onClick = { onSelectDefaultSource(src) },
                                    label = { Text(src.label) }
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = LocalMoWuColors.current.hairlineBorder)

                    // Default Distillation Prompt Template
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "默认提炼模板（${preferences.defaultTemplate.label}）",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = preferences.defaultTemplate.tagline,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DistillationTemplate.entries.forEach { tpl ->
                                FilterChip(
                                    selected = preferences.defaultTemplate == tpl,
                                    onClick = { onSelectDefaultTemplate(tpl) },
                                    label = { Text(tpl.label) },
                                    modifier = Modifier.testTag("profile_template_${tpl.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }
        }

        // Global Backup, Restore, Export + Sign Out Actions
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val dateStamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
                            exportBackupJsonLauncher.launch("mowu_backup_$dateStamp.json")
                        },
                        enabled = !isMigratingOrRestoring && (sessions.isNotEmpty() || flashcards.isNotEmpty()),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("export_full_backup_json_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Backup,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("备份全库 (.json)")
                    }
                    OutlinedButton(
                        onClick = {
                            importBackupJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                        enabled = !isMigratingOrRestoring,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("import_full_backup_json_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Restore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isMigratingOrRestoring) "恢复中…" else "恢复备份 (.json)")
                    }
                }

                Text(
                    text = "安全提示：全库 JSON 备份仅包含学习笔记、卡片、测验、误区与费曼记录，绝不导出任何 API 密钥或账号令牌。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedButton(
                    onClick = { exportAllAnkiLauncher.launch("mowu_all_flashcards_anki.csv") },
                    enabled = flashcards.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("export_all_anki_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.TableChart,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("导出全库 Anki 知识卡片 (${flashcards.size} 张)")
                }

                if (!isLocalMode) {
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("sign_out_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Logout,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.action_sign_out))
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricBox(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    PaperCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
