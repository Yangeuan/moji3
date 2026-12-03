package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.StudySession
import com.example.ui.theme.LocalMoWuColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private enum class GraphNodeKind { CONCEPT_HUB, SESSION }

private data class ConceptGraphNode(
    val id: String,
    val label: String,
    val kind: GraphNodeKind,
    val nx: Float, // normalized [-1..1]
    val ny: Float, // normalized [-1..1]
    val linkedSessionIds: List<String>,
    val detail: String,
    val weight: Int
)

private data class ConceptGraphEdge(
    val fromId: String,
    val toId: String
)

private data class ConceptGraphData(
    val nodes: List<ConceptGraphNode>,
    val edges: List<ConceptGraphEdge>,
    val crossSessionLinkCount: Int
)

private fun buildCrossSessionGraph(sessions: List<StudySession>): ConceptGraphData {
    if (sessions.isEmpty()) return ConceptGraphData(emptyList(), emptyList(), 0)
    val cappedSessions = sessions.take(16)

    // Aggregate concepts/tags -> sessions containing them
    val conceptMap = linkedMapOf<String, MutableList<StudySession>>()
    val conceptDefinition = mutableMapOf<String, String>()

    cappedSessions.forEach { session ->
        val seenInSession = mutableSetOf<String>()
        session.keyConcepts.forEach { kc ->
            val clean = kc.name.trim()
            if (clean.length in 2..20 && seenInSession.add(clean.lowercase())) {
                conceptMap.getOrPut(clean) { mutableListOf() }.add(session)
                if (kc.definition.isNotBlank() && clean !in conceptDefinition) {
                    conceptDefinition[clean] = kc.definition
                }
            }
        }
        session.tags.forEach { tag ->
            val clean = tag.trim()
            if (clean.length in 2..16 && seenInSession.add(clean.lowercase())) {
                conceptMap.getOrPut(clean) { mutableListOf() }.add(session)
            }
        }
        val cleanTopic = session.topic.trim()
        if (cleanTopic.length in 2..16 && seenInSession.add(cleanTopic.lowercase())) {
            conceptMap.getOrPut(cleanTopic) { mutableListOf() }.add(session)
        }
    }

    // Prioritize concepts shared across >= 2 sessions, then highest-weight core concepts
    val rankedConcepts = conceptMap.entries
        .sortedWith(compareByDescending<Map.Entry<String, MutableList<StudySession>>> { it.value.size }.thenBy { it.key.length })
        .take(10)

    val nodes = mutableListOf<ConceptGraphNode>()
    val edges = mutableListOf<ConceptGraphEdge>()

    val hubCount = rankedConcepts.size.coerceAtLeast(1)
    rankedConcepts.forEachIndexed { idx, (name, linked) ->
        val angle = (2.0 * PI * idx / hubCount) - PI / 2.0
        val radius = if (hubCount <= 4) 0.34f else 0.42f
        val hubId = "hub_$idx"
        nodes.add(
            ConceptGraphNode(
                id = hubId,
                label = name,
                kind = GraphNodeKind.CONCEPT_HUB,
                nx = (cos(angle) * radius).toFloat(),
                ny = (sin(angle) * radius).toFloat(),
                linkedSessionIds = linked.map { it.id }.distinct(),
                detail = conceptDefinition[name] ?: "串联 ${linked.size} 篇研习卷宗的关联概念",
                weight = linked.size
            )
        )
        linked.forEach { s ->
            edges.add(ConceptGraphEdge(fromId = hubId, toId = "sess_${s.id}"))
        }
    }

    val sessCount = cappedSessions.size.coerceAtLeast(1)
    cappedSessions.forEachIndexed { idx, s ->
        val angle = (2.0 * PI * idx / sessCount) - PI / 2.0 + 0.25
        val radius = 0.80f
        nodes.add(
            ConceptGraphNode(
                id = "sess_${s.id}",
                label = s.title.take(14),
                kind = GraphNodeKind.SESSION,
                nx = (cos(angle) * radius).toFloat(),
                ny = (sin(angle) * radius).toFloat(),
                linkedSessionIds = listOf(s.id),
                detail = s.summary.ifBlank { s.topic },
                weight = s.keyConcepts.size.coerceAtLeast(1)
            )
        )
    }

    val crossLinks = rankedConcepts.count { it.value.size >= 2 }
    return ConceptGraphData(nodes = nodes, edges = edges, crossSessionLinkCount = crossLinks)
}

/**
 * Interactive Compose Canvas Cross-Session Knowledge Graph connecting shared concepts,
 * tags, and topics across multiple study sessions in Warm Scholarly Paper aesthetic.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CrossSessionKnowledgeGraph(
    sessions: List<StudySession>,
    onOpenSession: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val graph = remember(sessions) { buildCrossSessionGraph(sessions) }
    val sessionById = remember(sessions) { sessions.associateBy { it.id } }
    var selectedNodeId by remember(graph) {
        mutableStateOf(graph.nodes.firstOrNull { it.kind == GraphNodeKind.CONCEPT_HUB }?.id ?: graph.nodes.firstOrNull()?.id)
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(Size.Zero) }

    val textMeasurer = rememberTextMeasurer()
    val colors = LocalMoWuColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val surfaceColor = MaterialTheme.colorScheme.surface
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val edgeBaseColor = colors.hairlineBorder

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("cross_session_knowledge_graph"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PaperCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        Icon(
                            imageVector = Icons.Outlined.Hub,
                            contentDescription = null,
                            tint = primaryColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = "跨篇概念知识图谱",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "${sessions.size} 篇卷宗 · ${graph.nodes.count { it.kind == GraphNodeKind.CONCEPT_HUB }} 个枢纽概念 · ${graph.crossSessionLinkCount} 处跨篇关联",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            scale = 1f
                            pan = Offset.Zero
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CenterFocusStrong,
                            contentDescription = "重置图谱视角",
                            tint = secondaryColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Legend Row
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GraphLegendDot(color = primaryColor, label = "跨篇共现概念")
                    GraphLegendDot(color = tertiaryColor, label = "核心概念节点")
                    GraphLegendDot(color = secondaryColor, label = "研习篇章")
                }

                // Interactive Canvas
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(330.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.background)
                        .pointerInput(graph) {
                            detectTransformGestures { _, gesturePan, gestureZoom, _ ->
                                scale = (scale * gestureZoom).coerceIn(0.65f, 2.3f)
                                pan += gesturePan
                            }
                        }
                        .pointerInput(graph, scale, pan) {
                            detectTapGestures { tapOffset ->
                                if (canvasSize.width <= 0f || canvasSize.height <= 0f) return@detectTapGestures
                                val cx = canvasSize.width / 2f + pan.x
                                val cy = canvasSize.height / 2f + pan.y
                                val rx = (canvasSize.width * 0.43f) * scale
                                val ry = (canvasSize.height * 0.42f) * scale
                                val hit = graph.nodes.minByOrNull { n ->
                                    val px = cx + n.nx * rx
                                    val py = cy + n.ny * ry
                                    hypot(tapOffset.x - px, tapOffset.y - py)
                                }
                                if (hit != null) {
                                    val px = cx + hit.nx * rx
                                    val py = cy + hit.ny * ry
                                    if (hypot(tapOffset.x - px, tapOffset.y - py) <= 58f * scale.coerceAtLeast(1f)) {
                                        selectedNodeId = hit.id
                                    }
                                }
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        canvasSize = size
                        val cx = size.width / 2f + pan.x
                        val cy = size.height / 2f + pan.y
                        val rx = (size.width * 0.43f) * scale
                        val ry = (size.height * 0.42f) * scale

                        // Subtle scholar grid circles
                        drawCircle(
                            color = edgeBaseColor.copy(alpha = 0.25f),
                            radius = minOf(rx, ry) * 0.45f,
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.dp.toPx())
                        )
                        drawCircle(
                            color = edgeBaseColor.copy(alpha = 0.22f),
                            radius = minOf(rx, ry) * 0.85f,
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.dp.toPx())
                        )

                        val posById = graph.nodes.associate { n ->
                            n.id to Offset(cx + n.nx * rx, cy + n.ny * ry)
                        }

                        // Draw curved sepia edges
                        graph.edges.forEach { edge ->
                            val start = posById[edge.fromId] ?: return@forEach
                            val end = posById[edge.toId] ?: return@forEach
                            val isHighlighted = edge.fromId == selectedNodeId || edge.toId == selectedNodeId
                            val mid = Offset(
                                (start.x + end.x) / 2f + (end.y - start.y) * 0.08f,
                                (start.y + end.y) / 2f - (end.x - start.x) * 0.08f
                            )
                            val path = Path().apply {
                                moveTo(start.x, start.y)
                                quadraticTo(mid.x, mid.y, end.x, end.y)
                            }
                            drawPath(
                                path = path,
                                color = if (isHighlighted) primaryColor.copy(alpha = 0.72f) else edgeBaseColor.copy(alpha = 0.65f),
                                style = Stroke(width = if (isHighlighted) 2.2.dp.toPx() else 1.2.dp.toPx())
                            )
                        }

                        // Draw nodes
                        graph.nodes.forEach { node ->
                            val center = posById[node.id] ?: return@forEach
                            val isSelected = node.id == selectedNodeId
                            val isHub = node.kind == GraphNodeKind.CONCEPT_HUB
                            val nodeAccent = when {
                                isHub && node.weight >= 2 -> primaryColor
                                isHub -> tertiaryColor
                                else -> secondaryColor
                            }

                            val measured = textMeasurer.measure(
                                text = node.label,
                                style = TextStyle(
                                    fontSize = (if (isHub) 11.5f else 10.5f).sp,
                                    fontWeight = if (isSelected || (isHub && node.weight >= 2)) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else onSurfaceColor
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                constraints = Constraints(maxWidth = (118.dp.toPx() * scale.coerceIn(0.8f, 1.3f)).toInt().coerceAtLeast(60))
                            )

                            val padH = 10.dp.toPx()
                            val padV = 6.dp.toPx()
                            val w = measured.size.width + padH * 2f
                            val h = measured.size.height + padV * 2f
                            val topLeft = Offset(center.x - w / 2f, center.y - h / 2f)
                            val corner = if (isHub) h / 2f else 9.dp.toPx()

                            if (isSelected) {
                                drawRoundRect(
                                    color = nodeAccent.copy(alpha = 0.22f),
                                    topLeft = Offset(topLeft.x - 4.dp.toPx(), topLeft.y - 4.dp.toPx()),
                                    size = Size(w + 8.dp.toPx(), h + 8.dp.toPx()),
                                    cornerRadius = CornerRadius(corner + 4.dp.toPx())
                                )
                            }

                            drawRoundRect(
                                color = if (isSelected) nodeAccent else surfaceColor,
                                topLeft = topLeft,
                                size = Size(w, h),
                                cornerRadius = CornerRadius(corner)
                            )
                            drawRoundRect(
                                color = nodeAccent.copy(alpha = if (isSelected) 1f else 0.7f),
                                topLeft = topLeft,
                                size = Size(w, h),
                                cornerRadius = CornerRadius(corner),
                                style = Stroke(width = if (isSelected) 2.dp.toPx() else 1.2.dp.toPx())
                            )

                            drawText(
                                textLayoutResult = measured,
                                topLeft = Offset(
                                    center.x - measured.size.width / 2f,
                                    center.y - measured.size.height / 2f
                                )
                            )
                        }
                    }
                }

                Text(
                    text = "提示：双指缩放、拖拽平移，点击任意概念或篇章节点查看跨篇关联并直达原文。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Inspector Card for Selected Node
        val selectedNode = graph.nodes.firstOrNull { it.id == selectedNodeId }
        if (selectedNode != null) {
            PaperCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("graph_selected_node_card"),
                borderColor = primaryColor.copy(alpha = 0.4f)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VermilionSealBadge(
                            text = if (selectedNode.kind == GraphNodeKind.CONCEPT_HUB) {
                                if (selectedNode.weight >= 2) "跨篇枢纽 · ${selectedNode.weight} 篇" else "核心概念"
                            } else {
                                "研习篇章"
                            },
                            color = if (selectedNode.kind == GraphNodeKind.CONCEPT_HUB) primaryColor else secondaryColor
                        )
                        Text(
                            text = selectedNode.label,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (selectedNode.detail.isNotBlank()) {
                        Text(
                            text = selectedNode.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    val linkedSessions = selectedNode.linkedSessionIds.mapNotNull { sessionById[it] }
                    if (linkedSessions.isNotEmpty()) {
                        Text(
                            text = "关联篇章（点击直达）：",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            linkedSessions.forEach { sess ->
                                FilledTonalButton(
                                    onClick = { onOpenSession(sess.id) },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = sess.title.take(18),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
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

@Composable
private fun GraphLegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
