package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.KeyConceptItem
import com.example.data.model.MindNode
import com.example.data.model.NoteSection
import com.example.data.model.StudySession
import com.example.ui.theme.MoWuTheme
import com.example.ui.theme.PaperElevationLevel
import com.example.ui.theme.PlusJakartaFontFamily
import com.example.ui.theme.ScholarlySerifFontFamily
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

enum class MindMapNodeKind(val badge: String) {
    ROOT("核心主题"),
    BRANCH("脉络分支"),
    CONCEPT("关键概念"),
    NOTE("笔记要点")
}

data class MindMapTreeNode(
    val id: String,
    val parentId: String?,
    val title: String,
    val detail: String,
    val depth: Int,
    val kind: MindMapNodeKind,
    val children: MutableList<MindMapTreeNode> = mutableListOf()
) {
    fun countDescendants(): Int {
        var total = children.size
        for (child in children) {
            total += child.countDescendants()
        }
        return total
    }
}

data class KnowledgeCrossLink(
    val fromNodeId: String,
    val toNodeId: String,
    val reason: String
)

data class MindMapGraph(
    val root: MindMapTreeNode,
    val allNodesById: Map<String, MindMapTreeNode>,
    val crossLinks: List<KnowledgeCrossLink>
)

private data class PositionedMindNode(
    val node: MindMapTreeNode,
    val rect: Rect,
    val toggleCenter: Offset?,
    val hiddenDescendantsCount: Int,
    val isCollapsed: Boolean
)

/**
 * Builds a clean, cycle-free MindMapGraph from a StudySession's mindNodes,
 * noteSections, and keyConcepts, plus semantic cross-branch associations.
 */
object MindMapGraphBuilder {

    fun build(session: StudySession): MindMapGraph {
        val rawNodes = session.mindNodes
        val allById = linkedMapOf<String, MindMapTreeNode>()

        val rootMind = rawNodes.firstOrNull { it.level == 0L || it.parentId.isBlank() }
        val rootId = rootMind?.nodeId?.ifBlank { "root" } ?: "root"
        val root = MindMapTreeNode(
            id = rootId,
            parentId = null,
            title = (rootMind?.title?.takeIf { it.isNotBlank() } ?: session.title.ifBlank { "知识主题" }).take(28),
            detail = rootMind?.detail?.ifBlank { session.summary } ?: session.summary,
            depth = 0,
            kind = MindMapNodeKind.ROOT
        )
        allById[root.id] = root

        if (rawNodes.isNotEmpty()) {
            // Sort by level so parents are registered before children when possible
            val nonRootRaw = rawNodes.filter { it !== rootMind }
            val createdList = mutableListOf<MindMapTreeNode>()

            nonRootRaw.forEachIndexed { idx, mn ->
                val nid = mn.nodeId.ifBlank { "node_${idx + 1}" }
                if (!allById.containsKey(nid)) {
                    val created = MindMapTreeNode(
                        id = nid,
                        parentId = mn.parentId.ifBlank { root.id },
                        title = mn.title.ifBlank { "概念节点 ${idx + 1}" },
                        detail = mn.detail,
                        depth = mn.level.coerceIn(1L, 3L).toInt(),
                        kind = MindMapNodeKind.BRANCH
                    )
                    allById[nid] = created
                    createdList.add(created)
                }
            }

            // Link parents safely without creating cycles
            createdList.forEach { child ->
                val parent = allById[child.parentId]
                val safeParent = if (parent != null && parent.id != child.id && !isDescendant(child, parent.id)) {
                    parent
                } else {
                    root
                }
                safeParent.children.add(child)
            }
        }

        // If mindNodes were empty or had no children, synthesize structured branches from noteSections
        if (root.children.isEmpty() && session.noteSections.isNotEmpty()) {
            appendNoteSectionBranches(root, session.noteSections, allById)
        }

        // Enrich with KeyConcepts not already covered by title in the tree
        val existingTitlesLower = allById.values.map { it.title.lowercase() }.toSet()
        val extraConcepts = session.keyConcepts.filter { kc ->
            kc.name.isNotBlank() && existingTitlesLower.none { existing ->
                existing.contains(kc.name.lowercase()) || kc.name.lowercase().contains(existing)
            }
        }
        if (extraConcepts.isNotEmpty()) {
            val conceptGroupId = "group_key_concepts"
            val conceptGroup = MindMapTreeNode(
                id = conceptGroupId,
                parentId = root.id,
                title = "关键概念词典 (${extraConcepts.size})",
                detail = "从本次对话提炼的核心术语、通俗定义与生活化类比。",
                depth = 1,
                kind = MindMapNodeKind.CONCEPT
            )
            allById[conceptGroupId] = conceptGroup
            root.children.add(conceptGroup)

            extraConcepts.take(8).forEachIndexed { idx, kc ->
                val cid = "concept_$idx"
                val detailText = buildString {
                    append(kc.definition)
                    if (kc.analogy.isNotBlank()) {
                        append("\n类比：")
                        append(kc.analogy)
                    }
                }
                val cNode = MindMapTreeNode(
                    id = cid,
                    parentId = conceptGroupId,
                    title = kc.name,
                    detail = detailText,
                    depth = 2,
                    kind = MindMapNodeKind.CONCEPT
                )
                allById[cid] = cNode
                conceptGroup.children.add(cNode)
            }
        }

        // Normalize depths accurately from root
        recomputeDepths(root, 0)

        // Discover semantic cross-branch associations
        val crossLinks = discoverCrossLinks(root, allById, session.keyConcepts)

        return MindMapGraph(
            root = root,
            allNodesById = allById,
            crossLinks = crossLinks
        )
    }

    private fun appendNoteSectionBranches(
        root: MindMapTreeNode,
        sections: List<NoteSection>,
        allById: MutableMap<String, MindMapTreeNode>
    ) {
        sections.forEachIndexed { idx, sec ->
            val sid = "note_sec_$idx"
            val secNode = MindMapTreeNode(
                id = sid,
                parentId = root.id,
                title = sec.heading.ifBlank { "笔记章节 ${idx + 1}" },
                detail = sec.content,
                depth = 1,
                kind = MindMapNodeKind.NOTE
            )
            allById[sid] = secNode
            root.children.add(secNode)

            if (sec.keyTakeaway.isNotBlank()) {
                val tid = "note_takeaway_$idx"
                val takeNode = MindMapTreeNode(
                    id = tid,
                    parentId = sid,
                    title = sec.keyTakeaway.take(26),
                    detail = sec.keyTakeaway,
                    depth = 2,
                    kind = MindMapNodeKind.NOTE
                )
                allById[tid] = takeNode
                secNode.children.add(takeNode)
            }
        }
    }

    private fun isDescendant(candidateAncestor: MindMapTreeNode, targetId: String): Boolean {
        if (candidateAncestor.id == targetId) return true
        return candidateAncestor.children.any { isDescendant(it, targetId) }
    }

    private fun recomputeDepths(node: MindMapTreeNode, depth: Int) {
        val updatedChildren = node.children.map { child ->
            val fixed = child.copy(depth = depth + 1, parentId = node.id)
            recomputeDepths(fixed, depth + 1)
            fixed
        }
        node.children.clear()
        node.children.addAll(updatedChildren)
    }

    private fun discoverCrossLinks(
        root: MindMapTreeNode,
        allById: Map<String, MindMapTreeNode>,
        concepts: List<KeyConceptItem>
    ): List<KnowledgeCrossLink> {
        val links = mutableListOf<KnowledgeCrossLink>()
        val topBranchOf = mutableMapOf<String, String>()

        fun tagBranch(node: MindMapTreeNode, branchId: String) {
            topBranchOf[node.id] = branchId
            node.children.forEach { tagBranch(it, branchId) }
        }
        root.children.forEach { child -> tagBranch(child, child.id) }

        val nonRoot = allById.values.filter { it.depth >= 1 }
        val seenPairs = mutableSetOf<String>()

        // 1. Direct mention of another node's title (len >= 2) across different top-level branches
        for (a in nonRoot) {
            val aText = "${a.title} ${a.detail}".lowercase()
            for (b in nonRoot) {
                if (a.id == b.id) continue
                if (topBranchOf[a.id] == topBranchOf[b.id]) continue
                val key = if (a.id < b.id) "${a.id}|${b.id}" else "${b.id}|${a.id}"
                if (key in seenPairs) continue

                val bTitle = b.title.trim().lowercase()
                if (bTitle.length in 2..14 && aText.contains(bTitle)) {
                    seenPairs.add(key)
                    links.add(KnowledgeCrossLink(a.id, b.id, "关联概念：${b.title}"))
                }
                if (links.size >= 8) break
            }
            if (links.size >= 8) break
        }

        // 2. Shared key-concept anchor across branches
        if (links.size < 6) {
            for (kc in concepts) {
                val term = kc.name.trim().lowercase()
                if (term.length < 2) continue
                val matching = nonRoot.filter {
                    "${it.title} ${it.detail}".lowercase().contains(term)
                }
                if (matching.size >= 2) {
                    val first = matching[0]
                    val second = matching.firstOrNull { topBranchOf[it.id] != topBranchOf[first.id] }
                    if (second != null) {
                        val key = if (first.id < second.id) "${first.id}|${second.id}" else "${second.id}|${first.id}"
                        if (seenPairs.add(key)) {
                            links.add(KnowledgeCrossLink(first.id, second.id, "共同涉及：${kc.name}"))
                        }
                    }
                }
                if (links.size >= 8) break
            }
        }
        return links
    }
}

/**
 * Interactive scholarly Compose Canvas mind map with:
 * - Tidy horizontal tree layout & Bezier ink branches
 * - Tap-to-collapse / expand any parent node (with live +N badge)
 * - 1-finger pan & 2-finger pinch-zoom + Fit-to-View & Zoom controls
 * - Optional dashed cross-branch knowledge association arcs
 * - Synchronized Node Inspector panel for deep reading & Feynman launch
 */
@Composable
fun InteractiveMindMapCanvas(
    session: StudySession,
    onLaunchFeynman: (String, String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val graph = remember(session.id, session.mindNodes, session.noteSections, session.keyConcepts) {
        MindMapGraphBuilder.build(session)
    }

    var collapsedIds by remember(session.id) { mutableStateOf<Set<String>>(emptySet()) }
    var selectedNodeId by remember(session.id) { mutableStateOf<String?>(graph.root.id) }
    var showCrossLinks by remember { mutableStateOf(true) }

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val textMeasurer = rememberTextMeasurer()

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember { mutableFloatStateOf(0.95f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var hasInitializedCamera by remember(session.id) { mutableStateOf(false) }

    val animScale = remember { Animatable(0.95f) }
    val animPanX = remember { Animatable(0f) }
    val animPanY = remember { Animatable(0f) }

    // Node typography for Canvas drawing
    val rootTitleStyle = TextStyle(
        fontFamily = ScholarlySerifFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    )
    val branchTitleStyle = TextStyle(
        fontFamily = ScholarlySerifFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
        lineHeight = 18.sp
    )
    val leafTitleStyle = TextStyle(
        fontFamily = PlusJakartaFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.5.sp,
        lineHeight = 17.sp
    )
    val badgeStyle = TextStyle(
        fontFamily = PlusJakartaFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        lineHeight = 12.sp
    )

    // Pre-compute tidy tree layout in px based on current collapse state
    val layoutResult = remember(graph, collapsedIds, density) {
        computeMindMapLayout(
            root = graph.root,
            collapsedIds = collapsedIds,
            density = density,
            textMeasurer = textMeasurer,
            rootTitleStyle = rootTitleStyle,
            branchTitleStyle = branchTitleStyle,
            leafTitleStyle = leafTitleStyle
        )
    }

    val positionedNodes = layoutResult.nodes
    val positionedById = remember(positionedNodes) { positionedNodes.associateBy { it.node.id } }

    // Fit camera smoothly to center the mind map inside the current canvas viewport
    fun fitCameraToBounds(animate: Boolean) {
        if (canvasSize.width == 0 || canvasSize.height == 0 || positionedNodes.isEmpty()) return
        val bounds = layoutResult.bounds
        val padPx = with(density) { 28.dp.toPx() }
        val availW = (canvasSize.width - padPx * 2f).coerceAtLeast(100f)
        val availH = (canvasSize.height - padPx * 2f).coerceAtLeast(100f)

        val fitScale = min(availW / bounds.width.coerceAtLeast(1f), availH / bounds.height.coerceAtLeast(1f))
            .coerceIn(0.55f, 1.15f)
        val targetX = canvasSize.width / 2f - bounds.center.x * fitScale
        val targetY = canvasSize.height / 2f - bounds.center.y * fitScale

        if (!animate) {
            scale = fitScale
            panOffset = Offset(targetX, targetY)
        } else {
            scope.launch {
                animScale.snapTo(scale)
                animPanX.snapTo(panOffset.x)
                animPanY.snapTo(panOffset.y)
                launch {
                    animScale.animateTo(fitScale, tween(280, easing = FastOutSlowInEasing)) {
                        scale = value
                    }
                }
                launch {
                    animPanX.animateTo(targetX, tween(280, easing = FastOutSlowInEasing)) {
                        panOffset = Offset(value, panOffset.y)
                    }
                }
                launch {
                    animPanY.animateTo(targetY, tween(280, easing = FastOutSlowInEasing)) {
                        panOffset = Offset(panOffset.x, value)
                    }
                }
            }
        }
    }

    LaunchedEffect(canvasSize, session.id) {
        if (!hasInitializedCamera && canvasSize.width > 0 && canvasSize.height > 0) {
            fitCameraToBounds(animate = false)
            hasInitializedCamera = true
        }
    }

    fun toggleCollapse(nodeId: String) {
        val target = graph.allNodesById[nodeId] ?: return
        if (target.children.isEmpty()) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        collapsedIds = if (nodeId in collapsedIds) {
            collapsedIds - nodeId
        } else {
            collapsedIds + nodeId
        }
    }

    // Collect ancestry IDs of the currently selected node for lineage highlighting
    val highlightedAncestryIds = remember(selectedNodeId, graph) {
        val set = mutableSetOf<String>()
        var cursor = selectedNodeId?.let { graph.allNodesById[it] }
        while (cursor != null) {
            set.add(cursor.id)
            cursor = cursor.parentId?.let { graph.allNodesById[it] }
        }
        set
    }

    val extColors = MoWuTheme.colors
    val colorScheme = MaterialTheme.colorScheme
    val visibleCount = positionedNodes.size
    val totalCount = graph.allNodesById.size
    val expandableIds = remember(graph) {
        graph.allNodesById.values.filter { it.children.isNotEmpty() && it.depth >= 1 }.map { it.id }.toSet()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Compact Mind Map Controls Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = collapsedIds.isEmpty(),
                onClick = {
                    collapsedIds = emptySet()
                    fitCameraToBounds(animate = true)
                },
                leadingIcon = {
                    Icon(Icons.Outlined.UnfoldMore, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text("全部展开 ($totalCount)") },
                modifier = Modifier.testTag("mindmap_expand_all")
            )
            FilterChip(
                selected = expandableIds.isNotEmpty() && collapsedIds.containsAll(expandableIds),
                onClick = {
                    collapsedIds = expandableIds
                    fitCameraToBounds(animate = true)
                },
                leadingIcon = {
                    Icon(Icons.Outlined.UnfoldLess, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text("收起二级") },
                modifier = Modifier.testTag("mindmap_collapse_branches")
            )
            if (graph.crossLinks.isNotEmpty()) {
                FilterChip(
                    selected = showCrossLinks,
                    onClick = { showCrossLinks = !showCrossLinks },
                    leadingIcon = {
                        Icon(Icons.Outlined.Hub, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("知识关联 (${graph.crossLinks.size})") },
                    modifier = Modifier.testTag("mindmap_toggle_links")
                )
            }
        }

        // Interactive Compose Canvas Surface
        PaperCard(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            containerColor = colorScheme.surfaceContainerLowest,
            elevationLevel = PaperElevationLevel.Resting,
            cornerRadius = 18.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(18.dp))
                    .onSizeChanged { canvasSize = it }
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("interactive_mindmap_canvas")
                        .pointerInput(Unit) {
                            detectTransformGestures { centroid, pan, zoom, _ ->
                                val oldScale = scale
                                val newScale = (oldScale * zoom).coerceIn(0.45f, 2.2f)
                                val scaleFactor = newScale / oldScale
                                // Keep pinch centroid anchored cleanly during zoom
                                val newPanX = centroid.x - (centroid.x - panOffset.x) * scaleFactor + pan.x
                                val newPanY = centroid.y - (centroid.y - panOffset.y) * scaleFactor + pan.y
                                scale = newScale
                                panOffset = Offset(newPanX, newPanY)
                            }
                        }
                        .pointerInput(positionedNodes, scale, panOffset) {
                            detectTapGestures(
                                onTap = { tapPos ->
                                    val worldPos = Offset(
                                        x = (tapPos.x - panOffset.x) / scale,
                                        y = (tapPos.y - panOffset.y) / scale
                                    )
                                    val toggleHitRadius = with(density) { 22.dp.toPx() } / scale.coerceAtLeast(0.6f)

                                    // 1. Check collapse/expand badge hit first
                                    val toggledNode = positionedNodes.firstOrNull { pn ->
                                        val center = pn.toggleCenter
                                        center != null && hypot(
                                            worldPos.x - center.x,
                                            worldPos.y - center.y
                                        ) <= toggleHitRadius
                                    }
                                    if (toggledNode != null) {
                                        selectedNodeId = toggledNode.node.id
                                        toggleCollapse(toggledNode.node.id)
                                        return@detectTapGestures
                                    }

                                    // 2. Check node card body hit
                                    val tappedNode = positionedNodes.firstOrNull { pn ->
                                        pn.rect.inflate(with(density) { 4.dp.toPx() }).contains(worldPos)
                                    }
                                    if (tappedNode != null) {
                                        if (selectedNodeId == tappedNode.node.id && tappedNode.node.children.isNotEmpty()) {
                                            toggleCollapse(tappedNode.node.id)
                                        } else {
                                            selectedNodeId = tappedNode.node.id
                                        }
                                    } else {
                                        selectedNodeId = null
                                    }
                                },
                                onDoubleTap = { tapPos ->
                                    val worldPos = Offset(
                                        x = (tapPos.x - panOffset.x) / scale,
                                        y = (tapPos.y - panOffset.y) / scale
                                    )
                                    val tappedNode = positionedNodes.firstOrNull { pn ->
                                        pn.rect.contains(worldPos)
                                    }
                                    if (tappedNode != null && tappedNode.node.children.isNotEmpty()) {
                                        selectedNodeId = tappedNode.node.id
                                        toggleCollapse(tappedNode.node.id)
                                    } else {
                                        fitCameraToBounds(animate = true)
                                    }
                                }
                            )
                        }
                ) {
                    // Subtle parchment drafting dot grid in viewport space
                    drawPaperDotGrid(
                        dotColor = extColors.hairlineBorder.copy(alpha = 0.65f),
                        spacingPx = (24.dp.toPx() * scale).coerceIn(14.dp.toPx(), 42.dp.toPx()),
                        pan = panOffset
                    )

                    withTransform({
                        translate(left = panOffset.x, top = panOffset.y)
                        scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
                    }) {
                        // 1. Draw cross-branch knowledge association dashed arcs
                        if (showCrossLinks) {
                            graph.crossLinks.forEach { link ->
                                val fromPos = positionedById[link.fromNodeId]
                                val toPos = positionedById[link.toNodeId]
                                if (fromPos != null && toPos != null) {
                                    val isRelatedToSelected = selectedNodeId == link.fromNodeId ||
                                        selectedNodeId == link.toNodeId
                                    drawKnowledgeCrossArc(
                                        fromRect = fromPos.rect,
                                        toRect = toPos.rect,
                                        color = colorScheme.tertiary,
                                        emphasized = isRelatedToSelected
                                    )
                                }
                            }
                        }

                        // 2. Draw organic Bezier parent -> child tree branches
                        positionedNodes.forEach { pn ->
                            val parentId = pn.node.parentId ?: return@forEach
                            val parentPos = positionedById[parentId] ?: return@forEach
                            val isOnActiveLineage = pn.node.id in highlightedAncestryIds &&
                                parentId in highlightedAncestryIds
                            val branchColor = branchAccentForDepth(
                                depth = pn.node.depth,
                                primary = colorScheme.primary,
                                secondary = colorScheme.secondary,
                                tertiary = colorScheme.tertiary
                            )
                            drawInkBezierBranch(
                                parentRect = parentPos.rect,
                                childRect = pn.rect,
                                color = branchColor,
                                emphasized = isOnActiveLineage,
                                dimmed = selectedNodeId != null && !isOnActiveLineage
                            )
                        }

                        // 3. Draw tactile paper node cards + collapse/expand pills
                        positionedNodes.forEach { pn ->
                            val accent = branchAccentForDepth(
                                depth = pn.node.depth,
                                primary = colorScheme.primary,
                                secondary = colorScheme.secondary,
                                tertiary = colorScheme.tertiary
                            )
                            val isSelected = pn.node.id == selectedNodeId
                            val isLineage = pn.node.id in highlightedAncestryIds
                            val titleLayout = layoutResult.textLayouts[pn.node.id]

                            drawScholarlyMindNode(
                                positioned = pn,
                                titleLayout = titleLayout,
                                cardBg = if (pn.node.depth == 0) {
                                    colorScheme.primaryContainer.copy(alpha = 0.85f)
                                } else {
                                    extColors.cardElevated
                                },
                                borderColor = if (isSelected) {
                                    colorScheme.primary
                                } else if (isLineage) {
                                    accent.copy(alpha = 0.78f)
                                } else {
                                    extColors.hairlineBorder
                                },
                                accentColor = accent,
                                shadowColor = extColors.shadowAmbient,
                                textColor = if (pn.node.depth == 0) {
                                    colorScheme.onPrimaryContainer
                                } else {
                                    colorScheme.onSurface
                                },
                                isSelected = isSelected,
                                textMeasurer = textMeasurer,
                                badgeStyle = badgeStyle,
                                badgeBg = colorScheme.surfaceContainerLow,
                                badgeTextColor = accent
                            )
                        }
                    }
                }

                // Subtle top-left status pill (visible nodes / hint)
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.surfaceContainerLow.copy(alpha = 0.90f),
                    border = BorderStroke(0.8.dp, extColors.hairlineBorder)
                ) {
                    Text(
                        text = "显示 $visibleCount/$totalCount 节点 · 拖动平移 · 双指缩放 · 点圆点折叠",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }

                // Floating Zoom & Fit Camera Controls (bottom-right)
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = {
                            val center = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
                            val newScale = (scale * 1.22f).coerceIn(0.45f, 2.2f)
                            val factor = newScale / scale
                            panOffset = Offset(
                                center.x - (center.x - panOffset.x) * factor,
                                center.y - (center.y - panOffset.y) * factor
                            )
                            scale = newScale
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("mindmap_zoom_in")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "放大导图", modifier = Modifier.size(18.dp))
                    }
                    FilledTonalIconButton(
                        onClick = {
                            val center = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
                            val newScale = (scale / 1.22f).coerceIn(0.45f, 2.2f)
                            val factor = newScale / scale
                            panOffset = Offset(
                                center.x - (center.x - panOffset.x) * factor,
                                center.y - (center.y - panOffset.y) * factor
                            )
                            scale = newScale
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("mindmap_zoom_out")
                    ) {
                        Icon(Icons.Outlined.Remove, contentDescription = "缩小导图", modifier = Modifier.size(18.dp))
                    }
                    FilledTonalIconButton(
                        onClick = { fitCameraToBounds(animate = true) },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("mindmap_fit_view")
                    ) {
                        Icon(
                            Icons.Outlined.CenterFocusStrong,
                            contentDescription = "居中自适应视图",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Docked Scholarly Node Detail Inspector Card
        val selectedNode = selectedNodeId?.let { graph.allNodesById[it] }
        AnimatedVisibility(visible = selectedNode != null) {
            if (selectedNode != null) {
                val isCollapsed = selectedNode.id in collapsedIds
                val hasChildren = selectedNode.children.isNotEmpty()
                val relatedLinks = remember(selectedNode.id, graph.crossLinks) {
                    graph.crossLinks.filter {
                        it.fromNodeId == selectedNode.id || it.toNodeId == selectedNode.id
                    }
                }

                PaperCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mindmap_inspector_card"),
                    containerColor = extColors.cardElevated,
                    elevationLevel = PaperElevationLevel.Raised,
                    cornerRadius = 16.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            VermilionSealBadge(
                                text = selectedNode.kind.badge,
                                color = branchAccentForDepth(
                                    depth = selectedNode.depth,
                                    primary = colorScheme.primary,
                                    secondary = colorScheme.secondary,
                                    tertiary = colorScheme.tertiary
                                )
                            )
                            Text(
                                text = selectedNode.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { selectedNodeId = null },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Close,
                                    contentDescription = "关闭节点详情",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (selectedNode.detail.isNotBlank()) {
                            Text(
                                text = selectedNode.detail,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (relatedLinks.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                relatedLinks.forEach { link ->
                                    val otherId = if (link.fromNodeId == selectedNode.id) link.toNodeId else link.fromNodeId
                                    val otherNode = graph.allNodesById[otherId]
                                    if (otherNode != null) {
                                        Surface(
                                            onClick = { selectedNodeId = otherNode.id },
                                            shape = RoundedCornerShape(8.dp),
                                            color = colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                                            border = BorderStroke(0.7.dp, colorScheme.tertiary.copy(alpha = 0.45f))
                                        ) {
                                            Text(
                                                text = "↗ 关联：${otherNode.title.take(14)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colorScheme.onTertiaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (hasChildren) {
                                TextButton(
                                    onClick = { toggleCollapse(selectedNode.id) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("mindmap_inspector_toggle_fold")
                                ) {
                                    Icon(
                                        imageVector = if (isCollapsed) Icons.Outlined.UnfoldMore else Icons.Outlined.UnfoldLess,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        if (isCollapsed) {
                                            "展开 ${selectedNode.countDescendants()} 个子节点"
                                        } else {
                                            "折叠子节点 (${selectedNode.children.size})"
                                        }
                                    )
                                }
                            } else {
                                Spacer(Modifier.width(1.dp))
                            }

                            TextButton(
                                onClick = {
                                    onLaunchFeynman(
                                        session.id,
                                        selectedNode.title,
                                        "${selectedNode.detail}\n${session.summary}"
                                    )
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.testTag("mindmap_inspector_feynman")
                            ) {
                                Icon(Icons.Outlined.Psychology, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("费曼复述此概念 →")
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class MindMapLayoutResult(
    val nodes: List<PositionedMindNode>,
    val textLayouts: Map<String, TextLayoutResult>,
    val bounds: Rect
)

private fun computeMindMapLayout(
    root: MindMapTreeNode,
    collapsedIds: Set<String>,
    density: androidx.compose.ui.unit.Density,
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
    rootTitleStyle: TextStyle,
    branchTitleStyle: TextStyle,
    leafTitleStyle: TextStyle
): MindMapLayoutResult {
    val hGapPx = with(density) { 64.dp.toPx() }
    val vGapPx = with(density) { 18.dp.toPx() }
    val padHPx = with(density) { 14.dp.toPx() }
    val padVPx = with(density) { 10.dp.toPx() }
    val maxNodeTextWPx = with(density) { 148.dp.toPx() }.toInt()
    val minNodeWPx = with(density) { 92.dp.toPx() }
    val minNodeHPx = with(density) { 42.dp.toPx() }

    val textLayouts = mutableMapOf<String, TextLayoutResult>()
    val sizesById = mutableMapOf<String, Size>()

    fun measureVisible(node: MindMapTreeNode) {
        val style = when (node.depth) {
            0 -> rootTitleStyle
            1 -> branchTitleStyle
            else -> leafTitleStyle
        }
        val layout = textMeasurer.measure(
            text = AnnotatedString(node.title),
            style = style,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            constraints = Constraints(maxWidth = maxNodeTextWPx)
        )
        textLayouts[node.id] = layout
        val w = max(minNodeWPx, layout.size.width + padHPx * 2f + with(density) { 8.dp.toPx() })
        val h = max(minNodeHPx, layout.size.height + padVPx * 2f)
        sizesById[node.id] = Size(w, h)

        if (node.id !in collapsedIds) {
            node.children.forEach { measureVisible(it) }
        }
    }
    measureVisible(root)

    // Compute max width per depth column so columns align tidily
    val maxWidthByDepth = mutableMapOf<Int, Float>()
    fun collectDepthWidths(node: MindMapTreeNode) {
        val w = sizesById[node.id]?.width ?: minNodeWPx
        maxWidthByDepth[node.depth] = max(maxWidthByDepth[node.depth] ?: 0f, w)
        if (node.id !in collapsedIds) {
            node.children.forEach { collectDepthWidths(it) }
        }
    }
    collectDepthWidths(root)

    val xStartByDepth = mutableMapOf<Int, Float>()
    var runningX = 0f
    val maxDepth = maxWidthByDepth.keys.maxOrNull() ?: 0
    for (d in 0..maxDepth) {
        xStartByDepth[d] = runningX
        runningX += (maxWidthByDepth[d] ?: minNodeWPx) + hGapPx
    }

    val positioned = mutableListOf<PositionedMindNode>()
    var nextLeafY = 0f

    fun layoutSubtree(node: MindMapTreeNode): Float {
        val nodeSize = sizesById[node.id] ?: Size(minNodeWPx, minNodeHPx)
        val isCollapsed = node.id in collapsedIds && node.children.isNotEmpty()
        val visibleChildren = if (isCollapsed) emptyList() else node.children

        val centerY = if (visibleChildren.isEmpty()) {
            val cy = nextLeafY + nodeSize.height / 2f
            nextLeafY += nodeSize.height + vGapPx
            cy
        } else {
            val childCenters = visibleChildren.map { layoutSubtree(it) }
            (childCenters.first() + childCenters.last()) / 2f
        }

        val left = xStartByDepth[node.depth] ?: 0f
        val top = centerY - nodeSize.height / 2f
        val rect = Rect(left = left, top = top, right = left + nodeSize.width, bottom = top + nodeSize.height)
        val toggleCenter = if (node.children.isNotEmpty()) {
            Offset(x = rect.right + with(density) { 10.dp.toPx() }, y = rect.center.y)
        } else {
            null
        }
        val hiddenCount = if (isCollapsed) node.countDescendants() else 0

        positioned.add(
            PositionedMindNode(
                node = node,
                rect = rect,
                toggleCenter = toggleCenter,
                hiddenDescendantsCount = hiddenCount,
                isCollapsed = isCollapsed
            )
        )
        return centerY
    }

    layoutSubtree(root)

    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    positioned.forEach { pn ->
        minX = min(minX, pn.rect.left)
        minY = min(minY, pn.rect.top)
        maxX = max(maxX, pn.rect.right + with(density) { 26.dp.toPx() })
        maxY = max(maxY, pn.rect.bottom)
    }
    val bounds = if (positioned.isEmpty()) Rect.Zero else Rect(minX, minY, maxX, maxY)

    return MindMapLayoutResult(
        nodes = positioned,
        textLayouts = textLayouts,
        bounds = bounds
    )
}

private fun branchAccentForDepth(
    depth: Int,
    primary: Color,
    secondary: Color,
    tertiary: Color
): Color = when (depth) {
    0 -> primary
    1 -> secondary
    else -> tertiary
}

private fun DrawScope.drawPaperDotGrid(
    dotColor: Color,
    spacingPx: Float,
    pan: Offset
) {
    if (spacingPx < 10f) return
    val startX = ((pan.x % spacingPx) + spacingPx) % spacingPx
    val startY = ((pan.y % spacingPx) + spacingPx) % spacingPx
    val dotRadius = 1.1.dp.toPx()

    var x = startX
    while (x < size.width) {
        var y = startY
        while (y < size.height) {
            drawCircle(color = dotColor, radius = dotRadius, center = Offset(x, y))
            y += spacingPx
        }
        x += spacingPx
    }
}

private fun DrawScope.drawInkBezierBranch(
    parentRect: Rect,
    childRect: Rect,
    color: Color,
    emphasized: Boolean,
    dimmed: Boolean
) {
    val startX = parentRect.right + 16.dp.toPx()
    val startY = parentRect.center.y
    val endX = childRect.left
    val endY = childRect.center.y
    val midX = (startX + endX) / 2f

    val path = Path().apply {
        moveTo(startX, startY)
        cubicTo(midX, startY, midX, endY, endX, endY)
    }
    val strokeAlpha = when {
        emphasized -> 0.92f
        dimmed -> 0.28f
        else -> 0.58f
    }
    drawPath(
        path = path,
        color = color.copy(alpha = strokeAlpha),
        style = Stroke(
            width = if (emphasized) 2.6.dp.toPx() else 1.7.dp.toPx(),
            cap = StrokeCap.Round
        )
    )
    // Subtle ink terminal dot at child entry
    drawCircle(
        color = color.copy(alpha = strokeAlpha),
        radius = if (emphasized) 3.2.dp.toPx() else 2.4.dp.toPx(),
        center = Offset(endX, endY)
    )
}

private fun DrawScope.drawKnowledgeCrossArc(
    fromRect: Rect,
    toRect: Rect,
    color: Color,
    emphasized: Boolean
) {
    val start = Offset(fromRect.center.x, fromRect.center.y)
    val end = Offset(toRect.center.x, toRect.center.y)
    val dx = end.x - start.x
    val dy = end.y - start.y
    val arcBow = max(40.dp.toPx(), abs(dy) * 0.28f)
    val ctrl = Offset(
        x = (start.x + end.x) / 2f + if (dx >= 0f) arcBow * 0.45f else -arcBow * 0.45f,
        y = (start.y + end.y) / 2f - arcBow * 0.35f
    )
    val path = Path().apply {
        moveTo(start.x, start.y)
        quadraticTo(ctrl.x, ctrl.y, end.x, end.y)
    }
    drawPath(
        path = path,
        color = color.copy(alpha = if (emphasized) 0.85f else 0.34f),
        style = Stroke(
            width = if (emphasized) 2.dp.toPx() else 1.2.dp.toPx(),
            cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
        )
    )
}

private fun DrawScope.drawScholarlyMindNode(
    positioned: PositionedMindNode,
    titleLayout: TextLayoutResult?,
    cardBg: Color,
    borderColor: Color,
    accentColor: Color,
    shadowColor: Color,
    textColor: Color,
    isSelected: Boolean,
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
    badgeStyle: TextStyle,
    badgeBg: Color,
    badgeTextColor: Color
) {
    val rect = positioned.rect
    val corner = CornerRadius(12.dp.toPx(), 12.dp.toPx())

    // Soft diffused warm sepia shadow behind node
    drawRoundRect(
        color = shadowColor.copy(alpha = if (isSelected) 0.16f else 0.09f),
        topLeft = Offset(rect.left - 1.dp.toPx(), rect.top + 3.dp.toPx()),
        size = Size(rect.width + 2.dp.toPx(), rect.height + 2.dp.toPx()),
        cornerRadius = corner
    )

    // Paper card fill
    drawRoundRect(
        color = cardBg,
        topLeft = rect.topLeft,
        size = rect.size,
        cornerRadius = corner
    )

    // Left vertical pigment accent ribbon
    val ribbonWidth = if (positioned.node.depth == 0) 4.5.dp.toPx() else 3.2.dp.toPx()
    drawRoundRect(
        color = accentColor,
        topLeft = Offset(rect.left + 1.dp.toPx(), rect.top + 6.dp.toPx()),
        size = Size(ribbonWidth, (rect.height - 12.dp.toPx()).coerceAtLeast(8f)),
        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
    )

    // Hairline or Vermilion selected border
    drawRoundRect(
        color = borderColor,
        topLeft = rect.topLeft,
        size = rect.size,
        cornerRadius = corner,
        style = Stroke(width = if (isSelected) 2.dp.toPx() else 1.dp.toPx())
    )

    // Node Title Text
    if (titleLayout != null) {
        val textX = rect.left + 13.dp.toPx()
        val textY = rect.top + (rect.height - titleLayout.size.height) / 2f
        drawText(
            textLayoutResult = titleLayout,
            color = textColor,
            topLeft = Offset(textX, textY)
        )
    }

    // Trailing Collapse / Expand Circular Pill Badge (− or +N)
    val toggleCenter = positioned.toggleCenter
    if (toggleCenter != null) {
        val badgeRadius = if (positioned.isCollapsed) 12.dp.toPx() else 9.5.dp.toPx()
        // Connector tick from card right edge to toggle circle
        drawLine(
            color = accentColor.copy(alpha = 0.65f),
            start = Offset(rect.right, rect.center.y),
            end = Offset(toggleCenter.x - badgeRadius, toggleCenter.y),
            strokeWidth = 1.5.dp.toPx()
        )
        drawCircle(
            color = if (positioned.isCollapsed) accentColor else badgeBg,
            radius = badgeRadius,
            center = toggleCenter
        )
        drawCircle(
            color = accentColor,
            radius = badgeRadius,
            center = toggleCenter,
            style = Stroke(width = 1.3.dp.toPx())
        )
        val label = if (positioned.isCollapsed) "+${positioned.hiddenDescendantsCount}" else "−"
        val labelLayout = textMeasurer.measure(
            text = AnnotatedString(label),
            style = badgeStyle
        )
        drawText(
            textLayoutResult = labelLayout,
            color = if (positioned.isCollapsed) Color.White else badgeTextColor,
            topLeft = Offset(
                x = toggleCenter.x - labelLayout.size.width / 2f,
                y = toggleCenter.y - labelLayout.size.height / 2f
            )
        )
    }
}
