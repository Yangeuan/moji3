package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.rememberStudyTtsSpeaker
import com.example.data.model.FeynmanCheckCriterion
import com.example.data.model.Flashcard
import com.example.data.model.MindNode
import com.example.data.model.MisconceptionItem
import com.example.data.model.NoteSection
import com.example.data.model.StudySession
import com.example.domain.ExportFormatter
import com.example.ui.components.EmptyStudyState
import com.example.ui.components.InteractiveMindMapCanvas
import com.example.ui.components.PaperCard
import com.example.ui.components.SourcePill
import com.example.ui.components.VermilionSealBadge
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalMoWuColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SessionDetailScreen(
    session: StudySession?,
    flashcards: List<Flashcard>,
    misconceptions: List<MisconceptionItem>,
    onBack: () -> Unit,
    onDeleteSession: (StudySession) -> Unit,
    onUpdateNoteSection: (StudySession, Int, NoteSection) -> Unit,
    onAddFlashcard: (StudySession, String, String, String) -> Unit,
    onEditFlashcard: (String, String, String, String) -> Unit,
    onDeleteFlashcard: (String) -> Unit,
    onToggleMisconception: (MisconceptionItem) -> Unit,
    onEditMisconception: (String, String, String, String) -> Unit,
    onPracticeSessionCards: (String) -> Unit,
    onLaunchFeynman: (sessionId: String, conceptTitle: String, context: String) -> Unit,
    onLaunchFeynmanWithRubric: (StudySession, FeynmanCheckCriterion) -> Unit,
    onOpenSocraticCoach: (StudySession, String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val ttsSpeaker = rememberStudyTtsSpeaker()
    var selectedTab by remember { mutableIntStateOf(0) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showExportMenu by remember { mutableStateOf(false) }
    var editingCard by remember { mutableStateOf<Flashcard?>(null) }
    var showAddCardDialog by remember { mutableStateOf(false) }
    var editingNotePair by remember { mutableStateOf<Pair<Int, NoteSection>?>(null) }
    var editingMisconception by remember { mutableStateOf<MisconceptionItem?>(null) }

    // SAF zero-permission Markdown export
    val exportMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        if (uri != null && session != null) {
            try {
                val md = ExportFormatter.formatSessionAsMarkdown(session, flashcards, misconceptions)
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(md.toByteArray(Charsets.UTF_8))
                }
                onShowMessage("已导出 Obsidian / Notion 兼容 Markdown 笔记")
            } catch (e: Exception) {
                onShowMessage("导出 Markdown 失败：${e.localizedMessage ?: "未知错误"}")
            }
        }
    }

    // SAF zero-permission Anki CSV export
    val exportAnkiLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            try {
                val csv = ExportFormatter.formatFlashcardsAsAnkiCsv(flashcards)
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    // UTF-8 BOM ensures Excel / Anki Chinese rendering is clean
                    out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                    out.write(csv.toByteArray(Charsets.UTF_8))
                }
                onShowMessage("已导出 ${flashcards.size} 张 Anki 卡片 (CSV)")
            } catch (e: Exception) {
                onShowMessage("导出 Anki CSV 失败：${e.localizedMessage ?: "未知错误"}")
            }
        }
    }

    if (session == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("研习详情") },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                        }
                    }
                )
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                EmptyStudyState(
                    title = "未找到该研习记录",
                    subtitle = "可能已被删除或尚未完成同步。",
                    actionLabel = "返回文库",
                    onAction = onBack
                )
            }
        }
        return
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除本篇研习记录？") },
            text = { Text("将同时删除《${session.title}》关联的所有知识卡片、测验题与误区记录，此操作不可撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteSession(session)
                        onBack()
                    }
                ) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    editingNotePair?.let { (idx, sec) ->
        NoteSectionEditorDialog(
            initialSection = sec,
            onDismiss = { editingNotePair = null },
            onSave = { updated ->
                editingNotePair = null
                onUpdateNoteSection(session, idx, updated)
            }
        )
    }

    editingMisconception?.let { item ->
        MisconceptionEditorDialog(
            initialItem = item,
            onDismiss = { editingMisconception = null },
            onSave = { trap, corr, next ->
                editingMisconception = null
                onEditMisconception(item.id, trap, corr, next)
            }
        )
    }

    if (showAddCardDialog) {
        FlashcardEditorDialog(
            title = "新增知识卡片",
            initialFront = "",
            initialBack = "",
            initialHint = "",
            onDismiss = { showAddCardDialog = false },
            onSave = { front, back, hint ->
                showAddCardDialog = false
                onAddFlashcard(session, front, back, hint)
            }
        )
    }

    editingCard?.let { card ->
        FlashcardEditorDialog(
            title = "编辑知识卡片",
            initialFront = card.front,
            initialBack = card.back,
            initialHint = card.hint,
            onDismiss = { editingCard = null },
            onSave = { front, back, hint ->
                editingCard = null
                onEditFlashcard(card.id, front, back, hint)
            }
        )
    }

    val tabs = listOf(
        stringResource(R.string.tab_notes),
        stringResource(R.string.tab_mindmap),
        "${stringResource(R.string.tab_cards)} (${flashcards.size})",
        "${stringResource(R.string.tab_misconceptions)} (${misconceptions.size})"
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = session.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    val ttsTag = "session_${session.id}"
                    val isReadingThis = ttsSpeaker.isSpeaking && ttsSpeaker.activeTag == ttsTag
                    IconButton(
                        onClick = {
                            val script = buildString {
                                append(session.title).append("。")
                                if (session.summary.isNotBlank()) {
                                    append("核心摘要：").append(session.summary).append("。")
                                }
                                if (session.keyConcepts.isNotEmpty()) {
                                    append("关键概念：")
                                    session.keyConcepts.take(6).forEach { c ->
                                        append(c.name).append("，").append(c.definition).append("。")
                                    }
                                }
                                session.noteSections.take(8).forEachIndexed { idx, sec ->
                                    append("第").append(idx + 1).append("节，").append(sec.heading).append("。")
                                    append(sec.content).append("。")
                                    if (sec.keyTakeaway.isNotBlank()) {
                                        append("要点：").append(sec.keyTakeaway).append("。")
                                    }
                                }
                            }
                            val ok = ttsSpeaker.toggleSpeak(script, ttsTag)
                            if (!ok) {
                                onShowMessage("本机语音朗读引擎尚未就绪，请稍后再试或检查系统文字转语音设置")
                            }
                        },
                        modifier = Modifier.testTag("detail_tts_button")
                    ) {
                        Icon(
                            imageVector = if (isReadingThis) Icons.Outlined.StopCircle else Icons.Outlined.VolumeUp,
                            contentDescription = if (isReadingThis) "停止朗读笔记" else "离线语音朗读笔记",
                            tint = if (isReadingThis) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { showExportMenu = true },
                            modifier = Modifier.testTag("detail_export_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.IosShare,
                                contentDescription = "导出与分享"
                            )
                        }
                        DropdownMenu(
                            expanded = showExportMenu,
                            onDismissRequest = { showExportMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("分享 Markdown 笔记") },
                                leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                                onClick = {
                                    showExportMenu = false
                                    val md = ExportFormatter.formatSessionAsMarkdown(session, flashcards, misconceptions)
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, session.title)
                                        putExtra(Intent.EXTRA_TEXT, md)
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "分享研习笔记"))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("导出为 Markdown 文件 (.md)") },
                                leadingIcon = { Icon(Icons.Outlined.Description, contentDescription = null) },
                                onClick = {
                                    showExportMenu = false
                                    val safeName = session.title.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(36)
                                    exportMarkdownLauncher.launch("${safeName.ifBlank { "mowu_note" }}.md")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("导出 Anki 卡片 (.csv)") },
                                leadingIcon = { Icon(Icons.Outlined.TableChart, contentDescription = null) },
                                enabled = flashcards.isNotEmpty(),
                                onClick = {
                                    showExportMenu = false
                                    val safeName = session.title.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(30)
                                    exportAnkiLauncher.launch("${safeName.ifBlank { "mowu_cards" }}_anki.csv")
                                }
                            )
                        }
                    }
                    IconButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.testTag("detail_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = stringResource(R.string.action_delete)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Compact metadata header + Socratic Coach + Feynman quick actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SourcePill(source = session.sourceEnum)
                VermilionSealBadge(text = session.topic, color = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { onOpenSocraticCoach(session, "") },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("detail_socratic_cta")
                ) {
                    Icon(Icons.Outlined.Forum, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("追问对练")
                }
                TextButton(
                    onClick = {
                        onLaunchFeynman(session.id, session.title, session.summary)
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("detail_feynman_cta")
                ) {
                    Icon(Icons.Outlined.Psychology, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("费曼")
                }
            }

            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.background,
                edgePadding = 16.dp
            ) {
                tabs.forEachIndexed { index, label ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(label) },
                        modifier = Modifier.testTag("detail_tab_$index")
                    )
                }
            }

            when (selectedTab) {
                0 -> StructuredNotesTab(
                    session = session,
                    onEditSection = { idx, sec -> editingNotePair = idx to sec },
                    onLaunchFeynmanWithRubric = { rubric -> onLaunchFeynmanWithRubric(session, rubric) }
                )
                1 -> MindOutlineTab(
                    session = session,
                    onLaunchFeynman = onLaunchFeynman
                )
                2 -> SessionFlashcardsTab(
                    session = session,
                    flashcards = flashcards,
                    onPracticeNow = { onPracticeSessionCards(session.id) },
                    onAddClick = { showAddCardDialog = true },
                    onEditClick = { editingCard = it },
                    onDeleteClick = { onDeleteFlashcard(it.id) }
                )
                3 -> MisconceptionsTab(
                    session = session,
                    misconceptions = misconceptions,
                    onToggleResolved = onToggleMisconception,
                    onEditMisconception = { editingMisconception = it },
                    onLaunchFeynman = onLaunchFeynman,
                    onOpenSocraticCoach = { prompt -> onOpenSocraticCoach(session, prompt) }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StructuredNotesTab(
    session: StudySession,
    onEditSection: (Int, NoteSection) -> Unit,
    onLaunchFeynmanWithRubric: (FeynmanCheckCriterion) -> Unit
) {
    var showRawExcerpt by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Executive Summary Card
        item {
            PaperCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "核心洞见摘要",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = session.summary,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (session.tags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            session.tags.forEach { tag ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "# $tag",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Extracted Key Concepts Section
        if (session.keyConcepts.isNotEmpty()) {
            item {
                Text(
                    text = "关键概念词典（${session.keyConcepts.size}）",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            items(session.keyConcepts) { concept ->
                PaperCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            VermilionSealBadge(
                                text = concept.importance,
                                color = if (concept.importance == "核心") {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.secondary
                                }
                            )
                            Text(
                                text = concept.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = concept.definition,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (concept.analogy.isNotBlank()) {
                            Text(
                                text = "直觉类比：${concept.analogy}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }
        }

        // Extracted Feynman Check Standards Section
        if (session.feynmanRubrics.isNotEmpty()) {
            item {
                Text(
                    text = "费曼复述检查标准（${session.feynmanRubrics.size}）",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            items(session.feynmanRubrics) { rubric ->
                PaperCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.25f),
                    borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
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
                            Text(
                                text = rubric.conceptName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            VermilionSealBadge(
                                text = "检查标准",
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        rubric.mustCoverPoints.forEach { pt ->
                            Text(
                                text = "✓ 必讲要点：$pt",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (rubric.jargonAvoidanceHint.isNotBlank()) {
                            Text(
                                text = "术语避坑：${rubric.jargonAvoidanceHint}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                        Text(
                            text = "通过标准：${rubric.passingChecklist}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                        FilledTonalButton(
                            onClick = { onLaunchFeynmanWithRubric(rubric) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("launch_feynman_rubric_${rubric.conceptName.take(12)}")
                        ) {
                            Icon(Icons.Outlined.Psychology, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("对照此标准开始费曼复述")
                        }
                    }
                }
            }
        }

        // Numbered Structured Sections with Personal Marginalia Annotations
        itemsIndexed(session.noteSections) { idx, section ->
            PaperCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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
                            Text(
                                text = "0${idx + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = section.heading,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(
                            onClick = { onEditSection(idx, section) },
                            modifier = Modifier.testTag("edit_note_section_$idx")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.EditNote,
                                contentDescription = "编辑笔记或添加批注",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Text(
                        text = section.content,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (section.keyTakeaway.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "要点：${section.keyTakeaway}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    if (section.userAnnotation.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                                .clickable { onEditSection(idx, section) }
                                .padding(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "我的朱批 · 个人心得",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = section.userAnnotation,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                    if (section.codeOrFormula.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(LocalMoWuColors.current.codeSurface)
                                .padding(12.dp)
                        ) {
                            Text(
                                text = section.codeOrFormula,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // Collapsible original excerpt
        if (session.rawExcerpt.isNotBlank()) {
            item {
                PaperCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    onClick = { showRawExcerpt = !showRawExcerpt }
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "原始对话摘录",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Icon(
                                imageVector = if (showRawExcerpt) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = "展开或收起原文"
                            )
                        }
                        AnimatedVisibility(visible = showRawExcerpt) {
                            Column {
                                Spacer(Modifier.height(10.dp))
                                HorizontalDivider(color = LocalMoWuColors.current.hairlineBorder)
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = session.rawExcerpt.take(2500),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MindOutlineTab(
    session: StudySession,
    onLaunchFeynman: (String, String, String) -> Unit
) {
    val nodes = session.mindNodes
    val hasVisualizableContent = nodes.isNotEmpty() || session.noteSections.isNotEmpty() || session.keyConcepts.isNotEmpty()
    if (!hasVisualizableContent) {
        Box(modifier = Modifier.padding(20.dp)) {
            EmptyStudyState(
                title = "暂无思维脉络节点",
                subtitle = "该篇研习记录尚未生成树状概念节点或结构化笔记。"
            )
        }
        return
    }

    var useCanvasView by remember { mutableStateOf(true) }

    Column(modifier = Modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
        ) {
            SegmentedButton(
                selected = useCanvasView,
                onClick = { useCanvasView = true },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                modifier = Modifier.testTag("mindmap_mode_canvas")
            ) {
                Text("交互思维导图")
            }
            SegmentedButton(
                selected = !useCanvasView,
                onClick = { useCanvasView = false },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                modifier = Modifier.testTag("mindmap_mode_outline")
            ) {
                Text("树状脉络大纲")
            }
        }

        if (useCanvasView) {
            InteractiveMindMapCanvas(
                session = session,
                onLaunchFeynman = onLaunchFeynman,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        } else if (nodes.isEmpty()) {
            Box(modifier = Modifier.padding(20.dp)) {
                EmptyStudyState(
                    title = "暂无层级大纲节点",
                    subtitle = "已自动基于你的笔记章节与关键概念生成交互式思维导图，可切换回「交互思维导图」查看。"
                )
            }
        } else {
            val expandedMap = remember(nodes) {
                mutableStateMapOf<String, Boolean>().apply {
                    nodes.forEach { put(it.nodeId, true) }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(nodes, key = { "${it.nodeId}_${it.title}" }) { node ->
                    val indentDp = (node.level.coerceIn(0L, 3L).toInt() * 18).dp
                    val isExpanded = expandedMap[node.nodeId] ?: true
                    val accentColor = when (node.level) {
                        0L -> MaterialTheme.colorScheme.primary
                        1L -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.tertiary
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = indentDp),
                        verticalAlignment = Alignment.Top
                    ) {
                if (node.level > 0L) {
                    Box(
                        modifier = Modifier
                            .padding(top = 18.dp, end = 8.dp)
                            .width(12.dp)
                            .height(2.dp)
                            .background(accentColor.copy(alpha = 0.55f))
                    )
                }
                PaperCard(
                    modifier = Modifier.weight(1f),
                    containerColor = if (node.level == 0L) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    } else {
                        LocalMoWuColors.current.cardElevated
                    },
                    borderColor = accentColor.copy(alpha = 0.35f),
                    onClick = { expandedMap[node.nodeId] = !isExpanded }
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = node.title,
                                style = if (node.level == 0L) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = "切换展开",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        AnimatedVisibility(visible = isExpanded && node.detail.isNotBlank()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = node.detail,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "用此概念做费曼复述 →",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable {
                                        onLaunchFeynman(
                                            session.id,
                                            node.title,
                                            "${node.detail}\n${session.summary}"
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
            }
        }
    }
}

@Composable
private fun SessionFlashcardsTab(
    session: StudySession,
    flashcards: List<Flashcard>,
    onPracticeNow: () -> Unit,
    onAddClick: () -> Unit,
    onEditClick: (Flashcard) -> Unit,
    onDeleteClick: (Flashcard) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onPracticeNow,
                    enabled = flashcards.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("session_review_cards_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("复习本篇卡片")
                }
                OutlinedButton(
                    onClick = onAddClick,
                    modifier = Modifier.testTag("session_add_card_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("新增")
                }
            }
        }

        if (flashcards.isEmpty()) {
            item {
                EmptyStudyState(
                    title = "本篇还没有知识卡片",
                    subtitle = "点击上方「新增」手动添加一张核心问答卡片。",
                    actionLabel = "添加第一张卡片",
                    onAction = onAddClick
                )
            }
        } else {
            items(flashcards, key = { it.id }) { card ->
                val isDue = card.nextReviewAtMillis <= System.currentTimeMillis()
                PaperCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            VermilionSealBadge(
                                text = if (isDue) "待复习" else "${card.intervalDays} 天周期",
                                color = if (isDue) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                            )
                            Row {
                                IconButton(onClick = { onEditClick(card) }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "编辑卡片", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onDeleteClick(card) }) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "删除卡片", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        Text(
                            text = "问：${card.front}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        HorizontalDivider(color = LocalMoWuColors.current.hairlineBorder)
                        Text(
                            text = "答：${card.back}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (card.hint.isNotBlank()) {
                            Text(
                                text = "助记线索：${card.hint}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MisconceptionsTab(
    session: StudySession,
    misconceptions: List<MisconceptionItem>,
    onToggleResolved: (MisconceptionItem) -> Unit,
    onEditMisconception: (MisconceptionItem) -> Unit,
    onLaunchFeynman: (String, String, String) -> Unit,
    onOpenSocraticCoach: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (session.followUpTrail.isNotBlank()) {
            item {
                PaperCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "追问演进轨迹",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = session.followUpTrail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        if (misconceptions.isEmpty()) {
            item {
                EmptyStudyState(
                    title = "未发现明显认知误区",
                    subtitle = "这次对话的概念脉络清晰，可以通过苏格拉底追问对练进一步深挖边界。",
                    actionLabel = "发起苏格拉底追问对练",
                    onAction = { onOpenSocraticCoach("") }
                )
            }
        } else {
            items(misconceptions, key = { it.id }) { item ->
                PaperCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = if (item.resolved) {
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)
                    }
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            VermilionSealBadge(
                                text = if (item.resolved) "已攻克" else "待纠偏",
                                color = if (item.resolved) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { onEditMisconception(item) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = "编辑误区记录",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                TextButton(onClick = { onToggleResolved(item) }) {
                                    Icon(
                                        imageVector = if (item.resolved) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle,
                                        contentDescription = "切换攻克状态",
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (item.resolved) "标为待巩固" else "标记已攻克")
                                }
                            }
                        }
                        Text(
                            text = "原追问：${item.userQuestion}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "易陷入误区：${item.trapSummary}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "精准纠偏：${item.correction}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (item.nextInquiry.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f))
                                    .clickable { onOpenSocraticCoach(item.nextInquiry) }
                                    .padding(12.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "推荐延伸追问：「${item.nextInquiry}」",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "轻触直接发起苏格拉底追问对练 →",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    onLaunchFeynman(
                                        session.id,
                                        item.trapSummary.take(40),
                                        "误区：${item.trapSummary}\n纠偏：${item.correction}"
                                    )
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Outlined.Psychology, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("费曼复述", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    val starter = item.nextInquiry.ifBlank { "关于「${item.trapSummary}」，请通过反问帮我检验是否真懂了" }
                                    onOpenSocraticCoach(starter)
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Outlined.Forum, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("追问对练", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteSectionEditorDialog(
    initialSection: NoteSection,
    onDismiss: () -> Unit,
    onSave: (NoteSection) -> Unit
) {
    var heading by remember { mutableStateOf(initialSection.heading) }
    var content by remember { mutableStateOf(initialSection.content) }
    var keyTakeaway by remember { mutableStateOf(initialSection.keyTakeaway) }
    var userAnnotation by remember { mutableStateOf(initialSection.userAnnotation) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑笔记与个人批注") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = heading,
                    onValueChange = { heading = it },
                    label = { Text("章节标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("笔记正文") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = keyTakeaway,
                    onValueChange = { keyTakeaway = it },
                    label = { Text("核心要点") },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = userAnnotation,
                    onValueChange = { userAnnotation = it },
                    label = { Text("我的朱批 / 个人心得（选填）") },
                    placeholder = { Text("写下你的联想、实际应用案例或易错提醒…") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("note_annotation_input")
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        initialSection.copy(
                            heading = heading.trim(),
                            content = content.trim(),
                            keyTakeaway = keyTakeaway.trim(),
                            userAnnotation = userAnnotation.trim()
                        )
                    )
                },
                enabled = heading.isNotBlank() && content.isNotBlank()
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun MisconceptionEditorDialog(
    initialItem: MisconceptionItem,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var trap by remember { mutableStateOf(initialItem.trapSummary) }
    var correction by remember { mutableStateOf(initialItem.correction) }
    var nextInquiry by remember { mutableStateOf(initialItem.nextInquiry) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑误区与纠偏") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = trap,
                    onValueChange = { trap = it },
                    label = { Text("易陷入误区") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = correction,
                    onValueChange = { correction = it },
                    label = { Text("精准纠偏") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = nextInquiry,
                    onValueChange = { nextInquiry = it },
                    label = { Text("延伸追问方向") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(trap, correction, nextInquiry) },
                enabled = trap.isNotBlank() && correction.isNotBlank()
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun FlashcardEditorDialog(
    title: String,
    initialFront: String,
    initialBack: String,
    initialHint: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var front by remember { mutableStateOf(initialFront) }
    var back by remember { mutableStateOf(initialBack) }
    var hint by remember { mutableStateOf(initialHint) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = front,
                    onValueChange = { front = it },
                    label = { Text("正面问题") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = back,
                    onValueChange = { back = it },
                    label = { Text("背面精炼答案") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = hint,
                    onValueChange = { hint = it },
                    label = { Text("助记线索（选填）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(front, back, hint) },
                enabled = front.isNotBlank() && back.isNotBlank()
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
