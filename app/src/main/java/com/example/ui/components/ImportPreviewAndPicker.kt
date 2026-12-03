package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ParsedConversation
import com.example.ui.theme.LocalMoWuColors
import com.example.viewmodel.AnalysisStage
import com.example.viewmodel.ExtractedLearningPackage

/**
 * 3-step visual progress stepper shown while fetching a link or running AI distillation,
 * with a prominent one-tap cancel action so the user is never stuck waiting.
 */
@Composable
fun ImportPipelineStepperCard(
    isFetchingUrl: Boolean,
    stage: AnalysisStage,
    batchCurrent: Int,
    batchTotal: Int,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeStep = when {
        isFetchingUrl || stage == AnalysisStage.PARSING -> 0
        stage == AnalysisStage.EXTRACTING -> 1
        else -> 2
    }
    val steps = listOf("解析清洗", "AI 深度提炼", "核对入库")
    val progress = when {
        isFetchingUrl -> 0.22f
        batchTotal > 1 -> (batchCurrent.coerceAtLeast(1) / batchTotal.toFloat()).coerceIn(0.15f, 1f)
        activeStep == 0 -> 0.28f
        activeStep == 1 -> 0.65f
        else -> 0.92f
    }

    PaperCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("import_pipeline_stepper"),
        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f),
        borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.42f)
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
                steps.forEachIndexed { idx, label ->
                    val completed = idx < activeStep
                    val current = idx == activeStep
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        completed -> MaterialTheme.colorScheme.secondary
                                        current -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (completed) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondary,
                                    modifier = Modifier.size(13.dp)
                                )
                            } else {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (current) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (current || completed) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            fontWeight = if (current) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = when {
                        isFetchingUrl -> "正在抓取分享链接中的对话正文并识别平台…"
                        batchTotal > 1 -> "正在批量分析第 $batchCurrent / $batchTotal 篇对话…"
                        else -> stage.label
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
            }

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = MaterialTheme.colorScheme.secondary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("cancel_analysis_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Cancel,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("取消分析")
                }
            }
        }
    }
}

/**
 * Interactive, editable pre-save preview panel allowing learners to refine title/topic,
 * inspect note outline & concepts, select/deselect flashcards in bulk, and confirm saving.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalysisPreviewPanel(
    pkg: ExtractedLearningPackage,
    existingSessionTitles: List<String>,
    onUpdateMetadata: (title: String, topic: String) -> Unit,
    onToggleCard: (Int) -> Unit,
    onSelectAllCards: (Boolean) -> Unit,
    onDiscard: () -> Unit
) {
    val result = pkg.result
    var editingMeta by remember(result.title, result.topic) { mutableStateOf(false) }
    var showOutline by remember { mutableStateOf(false) }

    val duplicateMatch = remember(result.title, existingSessionTitles) {
        val normalized = result.title.trim().lowercase()
        if (normalized.length < 4) null
        else existingSessionTitles.firstOrNull { existing ->
            val e = existing.trim().lowercase()
            e == normalized || (e.length >= 6 && (e.contains(normalized) || normalized.contains(e)))
        }
    }

    PaperCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("analysis_engine_preview_panel"),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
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
                    VermilionSealBadge(text = "核对预览")
                    Text(
                        text = result.topic.ifBlank { "综合研习" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { editingMeta = !editingMeta },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.testTag("preview_edit_meta_button")
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (editingMeta) "完成修改" else "微调标题")
                    }
                    TextButton(
                        onClick = onDiscard,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("重选原文")
                    }
                }
            }

            if (duplicateMatch != null) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "文库已有相近笔记《${duplicateMatch.take(20)}》，可点「微调标题」区分或直接作为新篇存入。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            if (editingMeta) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = result.title,
                        onValueChange = { onUpdateMetadata(it, result.topic) },
                        label = { Text("研习笔记标题") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("preview_title_input")
                    )
                    OutlinedTextField(
                        value = result.topic,
                        onValueChange = { onUpdateMetadata(result.title, it) },
                        label = { Text("所属知识专题") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("preview_topic_input")
                    )
                }
            } else {
                Text(
                    text = result.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = result.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Quick stats pill row
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PreviewCountChip("笔记 ${result.noteSections.size} 节")
                PreviewCountChip("概念 ${result.keyConcepts.size} 个")
                PreviewCountChip("卡片 ${pkg.selectedCardIndices.size}/${result.flashcards.size} 张")
                PreviewCountChip("测验 ${result.quizQuestions.size} 题")
                PreviewCountChip("费曼 ${result.feynmanRubrics.size} 套")
            }

            // Collapsible Structured Note Outline
            if (result.noteSections.isNotEmpty()) {
                PaperCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { showOutline = !showOutline }
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "结构化笔记大纲（共 ${result.noteSections.size} 节）",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Icon(
                                imageVector = if (showOutline) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = "展开或收起大纲",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        AnimatedVisibility(visible = showOutline) {
                            Column(
                                modifier = Modifier.padding(top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                HorizontalDivider(color = LocalMoWuColors.current.hairlineBorder)
                                result.noteSections.forEachIndexed { idx, sec ->
                                    Text(
                                        text = "0${idx + 1}. ${sec.heading}" +
                                            if (sec.keyTakeaway.isNotBlank()) " — ${sec.keyTakeaway}" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 1. Key Concepts
            if (result.keyConcepts.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "一、关键概念词典（${result.keyConcepts.size} 个）",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    result.keyConcepts.forEach { concept ->
                        PaperCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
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
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Text(
                                    text = concept.definition,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
            }

            // 2. Selectable Flashcards with Bulk Select/Clear
            if (result.flashcards.isNotEmpty()) {
                val allSelected = pkg.selectedCardIndices.size == result.flashcards.size
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "二、待复习知识卡片（已选 ${pkg.selectedCardIndices.size}/${result.flashcards.size}）",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        TextButton(
                            onClick = { onSelectAllCards(!allSelected) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.testTag("preview_toggle_all_cards")
                        ) {
                            Text(if (allSelected) "全部取消" else "一键全选")
                        }
                    }
                    result.flashcards.forEachIndexed { idx, card ->
                        val checked = idx in pkg.selectedCardIndices
                        PaperCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onToggleCard(idx) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { onToggleCard(idx) }
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "问：${card.front}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "答：${card.back}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Feynman Check Rubrics
            if (result.feynmanRubrics.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "三、费曼复述检查标准（${result.feynmanRubrics.size} 套）",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    result.feynmanRubrics.forEach { rubric ->
                        PaperCard(
                            modifier = Modifier.fillMaxWidth(),
                            borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "检验概念：${rubric.conceptName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                rubric.mustCoverPoints.forEach { pt ->
                                    Text(
                                        text = "• 必讲要点：$pt",
                                        style = MaterialTheme.typography.bodySmall,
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
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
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
private fun PreviewCountChip(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Upgraded JSON Multi-Conversation Search, Sort & Batch Select Dialog.
 */
@Composable
fun MultiConversationPickerDialog(
    candidates: List<ParsedConversation>,
    onDismiss: () -> Unit,
    onPickSingle: (ParsedConversation) -> Unit,
    onBatchImport: (List<ParsedConversation>) -> Unit
) {
    var filterQuery by remember { mutableStateOf("") }
    var sortByTurns by remember { mutableStateOf(false) }
    val selectedIndices = remember(candidates) { mutableStateListOf<Int>() }

    val filteredWithIndices = remember(candidates, filterQuery, sortByTurns) {
        val q = filterQuery.trim().lowercase()
        val matched = candidates.mapIndexedNotNull { idx, item ->
            if (q.isEmpty() || item.title.lowercase().contains(q) || item.transcript.lowercase().contains(q)) {
                idx to item
            } else null
        }
        if (sortByTurns) matched.sortedByDescending { it.second.turnCount } else matched
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("识别到 ${candidates.size} 条对话")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    placeholder = { Text("按标题或内容关键词筛选…") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("candidate_search_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = sortByTurns,
                        onClick = { sortByTurns = !sortByTurns },
                        label = { Text(if (sortByTurns) "已按深度排序" else "按轮次排序") }
                    )
                    TextButton(
                        onClick = {
                            if (selectedIndices.isNotEmpty()) {
                                selectedIndices.clear()
                            } else {
                                filteredWithIndices.take(5).forEach { (idx, _) ->
                                    if (idx !in selectedIndices) selectedIndices.add(idx)
                                }
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text(if (selectedIndices.isNotEmpty()) "清空已选" else "选前 5 篇")
                    }
                }
                Text(
                    text = "轻触单篇直接载入编辑，或勾选最多 5 篇批量提炼（已选 ${selectedIndices.size}/5）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(
                    modifier = Modifier.height(280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredWithIndices, key = { it.first }) { (origIdx, item) ->
                        val isChecked = origIdx in selectedIndices
                        PaperCard(
                            onClick = { onPickSingle(item) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        if (checked) {
                                            if (selectedIndices.size < 5 && origIdx !in selectedIndices) {
                                                selectedIndices.add(origIdx)
                                            }
                                        } else {
                                            selectedIndices.remove(origIdx)
                                        }
                                    }
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        SourcePill(source = item.source)
                                        Text(
                                            text = "约 ${item.turnCount} 轮 · ${item.transcript.length} 字",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosen = selectedIndices.mapNotNull { candidates.getOrNull(it) }
                    onBatchImport(chosen)
                },
                enabled = selectedIndices.isNotEmpty(),
                modifier = Modifier.testTag("batch_import_confirm_button")
            ) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    if (selectedIndices.size <= 1) "载入已选" else "批量提炼 (${selectedIndices.size} 篇)"
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
