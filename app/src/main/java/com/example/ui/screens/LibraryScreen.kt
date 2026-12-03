package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ConversationSource
import com.example.data.model.FeynmanAttempt
import com.example.data.model.Flashcard
import com.example.data.model.MisconceptionItem
import com.example.data.model.StudySession
import com.example.data.model.TopicHubSummary
import com.example.data.model.UiState
import com.example.ui.components.CrossSessionKnowledgeGraph
import com.example.ui.components.EmptyStudyState
import com.example.ui.components.ErrorRecoveryCard
import com.example.ui.components.PaperCard
import com.example.ui.components.SourcePill
import com.example.ui.components.VermilionSealBadge
import com.example.ui.theme.LocalMoWuColors

private data class GlobalSearchHit(
    val id: String,
    val badge: String,
    val title: String,
    val snippet: String,
    val sessionId: String?,
    val topic: String?
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    sessionsState: UiState<List<StudySession>>,
    flashcards: List<Flashcard>,
    misconceptions: List<MisconceptionItem>,
    feynmanAttempts: List<FeynmanAttempt> = emptyList(),
    onOpenImport: () -> Unit,
    onOpenSession: (String) -> Unit,
    onPracticeTopicCards: (String) -> Unit
) {
    var viewMode by remember { mutableIntStateOf(0) } // 0 = 篇章, 1 = 专题, 2 = 知识图谱
    var searchQuery by remember { mutableStateOf("") }
    var selectedSource by remember { mutableStateOf<ConversationSource?>(null) }
    var selectedTopic by remember { mutableStateOf<String?>(null) }

    val sessions = (sessionsState as? UiState.Success)?.data.orEmpty()
    val topics = remember(sessions) {
        sessions.map { it.topic }.filter { it.isNotBlank() }.distinct().take(12)
    }

    val trimmedQuery = searchQuery.trim()
    val isGlobalSearching = trimmedQuery.isNotBlank()

    // Full cross-entity search across sessions, notes/annotations, concepts, flashcards, misconceptions, and Feynman logs
    val globalSearchHits = remember(trimmedQuery, sessions, flashcards, misconceptions, feynmanAttempts) {
        if (trimmedQuery.isBlank()) {
            emptyList()
        } else {
            val q = trimmedQuery.lowercase()
            val hits = mutableListOf<GlobalSearchHit>()

            sessions.forEach { s ->
                val matchedNote = s.noteSections.firstOrNull {
                    it.heading.lowercase().contains(q) ||
                        it.content.lowercase().contains(q) ||
                        it.keyTakeaway.lowercase().contains(q) ||
                        it.userAnnotation.lowercase().contains(q)
                }
                val matchedConcept = s.keyConcepts.firstOrNull {
                    it.name.lowercase().contains(q) ||
                        it.definition.lowercase().contains(q) ||
                        it.analogy.lowercase().contains(q)
                }
                val matchedHeader = s.title.lowercase().contains(q) ||
                    s.topic.lowercase().contains(q) ||
                    s.summary.lowercase().contains(q) ||
                    s.tags.any { it.lowercase().contains(q) }

                if (matchedHeader || matchedNote != null || matchedConcept != null) {
                    val snippet = when {
                        matchedConcept != null -> "关键概念「${matchedConcept.name}」：${matchedConcept.definition}"
                        matchedNote != null && matchedNote.userAnnotation.lowercase().contains(q) ->
                            "个人批注（${matchedNote.heading}）：${matchedNote.userAnnotation}"
                        matchedNote != null -> "笔记「${matchedNote.heading}」：${matchedNote.keyTakeaway.ifBlank { matchedNote.content }}"
                        else -> s.summary
                    }
                    hits.add(
                        GlobalSearchHit(
                            id = "s_${s.id}",
                            badge = if (matchedConcept != null) "概念" else "笔记篇章",
                            title = s.title,
                            snippet = snippet,
                            sessionId = s.id,
                            topic = s.topic
                        )
                    )
                }
            }

            flashcards.forEach { c ->
                if (c.front.lowercase().contains(q) ||
                    c.back.lowercase().contains(q) ||
                    c.hint.lowercase().contains(q) ||
                    c.topic.lowercase().contains(q)
                ) {
                    hits.add(
                        GlobalSearchHit(
                            id = "c_${c.id}",
                            badge = "复习卡片",
                            title = c.front,
                            snippet = "答：${c.back}",
                            sessionId = c.sessionId.takeIf { it.isNotBlank() },
                            topic = c.topic.takeIf { it.isNotBlank() }
                        )
                    )
                }
            }

            misconceptions.forEach { m ->
                if (m.userQuestion.lowercase().contains(q) ||
                    m.trapSummary.lowercase().contains(q) ||
                    m.correction.lowercase().contains(q)
                ) {
                    hits.add(
                        GlobalSearchHit(
                            id = "m_${m.id}",
                            badge = "误区纠偏",
                            title = m.trapSummary.ifBlank { m.userQuestion },
                            snippet = "纠偏：${m.correction}",
                            sessionId = m.sessionId.takeIf { it.isNotBlank() },
                            topic = null
                        )
                    )
                }
            }

            feynmanAttempts.forEach { f ->
                if (f.conceptTitle.lowercase().contains(q) ||
                    f.userExplanation.lowercase().contains(q) ||
                    f.refinedModelAnswer.lowercase().contains(q)
                ) {
                    hits.add(
                        GlobalSearchHit(
                            id = "f_${f.id}",
                            badge = "费曼复述 · ${f.score}分",
                            title = f.conceptTitle,
                            snippet = f.userExplanation,
                            sessionId = f.sessionId.takeIf { it.isNotBlank() },
                            topic = null
                        )
                    )
                }
            }

            hits.take(60)
        }
    }

    val filtered = remember(sessions, selectedSource, selectedTopic) {
        sessions.filter { s ->
            val matchSource = selectedSource == null || s.sourceEnum == selectedSource
            val matchTopic = selectedTopic == null || s.topic == selectedTopic
            matchSource && matchTopic
        }
    }

    val topicHubs = remember(filtered, flashcards, misconceptions) {
        filtered
            .groupBy { it.topic.ifBlank { "综合研习" } }
            .map { (topicName, topicSessions) ->
                val sessionIds = topicSessions.map { it.id }.toSet()
                val topicCards = flashcards.filter { it.sessionId in sessionIds || it.topic == topicName }
                val mastered = topicCards.count { it.repetitions >= 2L }
                val unresolvedTraps = misconceptions.count { it.sessionId in sessionIds && !it.resolved }
                val topTags = topicSessions
                    .flatMap { it.tags }
                    .groupingBy { it }
                    .eachCount()
                    .entries
                    .sortedByDescending { it.value }
                    .take(6)
                    .map { it.key }
                TopicHubSummary(
                    topic = topicName,
                    sessions = topicSessions,
                    totalCards = topicCards.size,
                    masteredCards = mastered,
                    unresolvedTraps = unresolvedTraps,
                    topTags = topTags
                )
            }
            .sortedByDescending { it.sessions.size }
    }

    val expandedTopics = remember { mutableStateMapOf<String, Boolean>() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VermilionSealBadge(text = "文库")
                    Text(
                        text = "研习卷宗",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                FilledTonalButton(
                    onClick = onOpenImport,
                    modifier = Modifier.testTag("library_import_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "导入新对话", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("新篇")
                }
            }
        }

        // View mode switcher: List vs Topic Knowledge Hubs vs Interactive Cross-Session Concept Graph
        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val labels = listOf("篇章列表", "专题聚合", "概念图谱")
                labels.forEachIndexed { idx, label ->
                    SegmentedButton(
                        selected = viewMode == idx,
                        onClick = { viewMode = idx },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = labels.size),
                        modifier = Modifier.testTag("library_view_mode_$idx")
                    ) {
                        Text(label, maxLines = 1)
                    }
                }
            }
        }

        // Global Cross-Entity Search Input
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("全库搜索：笔记、批注、概念、卡片、误区、费曼…") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "全局搜索") },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Outlined.Clear, contentDescription = "清空搜索")
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library_search_input")
            )
        }

        // Source & Topic filter chips when not in global search mode
        if (!isGlobalSearching && viewMode != 2) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedSource == null,
                            onClick = { selectedSource = null },
                            label = { Text("全部来源 (${sessions.size})") }
                        )
                    }
                    items(ConversationSource.entries) { src ->
                        FilterChip(
                            selected = selectedSource == src,
                            onClick = { selectedSource = if (selectedSource == src) null else src },
                            label = { Text(src.label) }
                        )
                    }
                }
            }

            if (viewMode == 0 && topics.size > 1) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedTopic == null,
                                onClick = { selectedTopic = null },
                                label = { Text("全部主题") }
                            )
                        }
                        items(topics) { topic ->
                            FilterChip(
                                selected = selectedTopic == topic,
                                onClick = { selectedTopic = if (selectedTopic == topic) null else topic },
                                label = { Text(topic) }
                            )
                        }
                    }
                }
            }
        }

        when (sessionsState) {
            is UiState.Loading -> {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.5.dp)
                    }
                }
            }
            is UiState.Error -> {
                item {
                    ErrorRecoveryCard(message = sessionsState.message)
                }
            }
            is UiState.Success -> {
                if (sessions.isEmpty()) {
                    item {
                        EmptyStudyState(
                            title = "文库还没有收录任何对话",
                            subtitle = "从 ChatGPT 或 DeepSeek 导入一次有价值的探讨，自动沉淀为可检索、可复习的专属知识库。",
                            actionLabel = "导入第一篇对话",
                            onAction = onOpenImport
                        )
                    }
                } else if (isGlobalSearching) {
                    if (globalSearchHits.isEmpty()) {
                        item {
                            EmptyStudyState(
                                title = "全库未命中「$trimmedQuery」",
                                subtitle = "已搜索全部笔记、批注、关键概念、知识卡片、误区与费曼记录。",
                                actionLabel = "清空搜索词",
                                onAction = { searchQuery = "" }
                            )
                        }
                    } else {
                        item {
                            Text(
                                text = "全库跨实体命中 ${globalSearchHits.size} 条结果",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        items(globalSearchHits, key = { it.id }) { hit ->
                            GlobalSearchHitCard(
                                hit = hit,
                                onClick = {
                                    when {
                                        !hit.sessionId.isNullOrBlank() -> onOpenSession(hit.sessionId)
                                        !hit.topic.isNullOrBlank() -> onPracticeTopicCards(hit.topic)
                                    }
                                }
                            )
                        }
                    }
                } else if (viewMode == 2) {
                    item {
                        CrossSessionKnowledgeGraph(
                            sessions = sessions,
                            onOpenSession = onOpenSession
                        )
                    }
                } else if (filtered.isEmpty()) {
                    item {
                        EmptyStudyState(
                            title = "未找到匹配的研习篇章",
                            subtitle = "尝试更换来源或主题筛选条件。",
                            actionLabel = "重置筛选",
                            onAction = {
                                selectedSource = null
                                selectedTopic = null
                            }
                        )
                    }
                } else if (viewMode == 0) {
                    items(filtered, key = { it.id }) { session ->
                        SessionPreviewCard(
                            session = session,
                            onClick = { onOpenSession(session.id) }
                        )
                    }
                } else {
                    items(topicHubs, key = { it.topic }) { hub ->
                        val isExpanded = expandedTopics[hub.topic] ?: (topicHubs.size <= 3)
                        TopicKnowledgeHubCard(
                            hub = hub,
                            isExpanded = isExpanded,
                            onToggleExpand = { expandedTopics[hub.topic] = !isExpanded },
                            onOpenSession = onOpenSession,
                            onPracticeTopic = { onPracticeTopicCards(hub.topic) }
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun GlobalSearchHitCard(
    hit: GlobalSearchHit,
    onClick: () -> Unit
) {
    val badgeColor = when {
        hit.badge.startsWith("概念") -> MaterialTheme.colorScheme.primary
        hit.badge.startsWith("复习") -> MaterialTheme.colorScheme.secondary
        hit.badge.startsWith("误区") -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    PaperCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("search_hit_${hit.id}"),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VermilionSealBadge(text = hit.badge, color = badgeColor)
                Text(
                    text = hit.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            if (hit.snippet.isNotBlank()) {
                Text(
                    text = hit.snippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopicKnowledgeHubCard(
    hub: TopicHubSummary,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onOpenSession: (String) -> Unit,
    onPracticeTopic: () -> Unit
) {
    val masteryRatio = if (hub.totalCards == 0) 0f else hub.masteredCards.toFloat() / hub.totalCards.toFloat()
    val masteryPercent = (masteryRatio * 100).toInt()

    PaperCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("topic_hub_${hub.topic}"),
        onClick = onToggleExpand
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Hub,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = hub.topic,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VermilionSealBadge(
                        text = "${hub.sessions.size} 篇",
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Icon(
                        imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = "展开主题知识网",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Mastery Progress Bar
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "主题熟练度 $masteryPercent%（${hub.masteredCards}/${hub.totalCards} 卡）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (hub.unresolvedTraps > 0) {
                        Text(
                            text = "${hub.unresolvedTraps} 个待纠偏误区",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { masteryRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            }

            // Aggregated Keyword Tags
            if (hub.topTags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    hub.topTags.forEach { tag ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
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

            // Expanded Cross-Session Linked Nodes
            AnimatedVisibility(visible = isExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = LocalMoWuColors.current.hairlineBorder)
                    hub.sessions.forEach { session ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .clickable { onOpenSession(session.id) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SourcePill(source = session.sourceEnum)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = session.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${session.cardCount} 卡 · ${session.quizCount} 题",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (hub.totalCards > 0) {
                        FilledTonalButton(
                            onClick = onPracticeTopic,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("专题复习「${hub.topic}」全部 ${hub.totalCards} 张卡片")
                        }
                    }
                }
            }
        }
    }
}
