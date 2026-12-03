package com.example.domain

import com.example.data.model.Flashcard
import com.example.data.model.MisconceptionItem
import com.example.data.model.StudySession

object ExportFormatter {

    /**
     * Formats a StudySession into clean Obsidian / Notion-compatible Markdown
     * including YAML frontmatter, structured notes, personal annotations, mind outline,
     * flashcards, and misconception reflections.
     */
    fun formatSessionAsMarkdown(
        session: StudySession,
        flashcards: List<Flashcard>,
        misconceptions: List<MisconceptionItem>
    ): String = buildString {
        appendLine("---")
        appendLine("title: \"${session.title.replace("\"", "'")}\"")
        appendLine("source: ${session.sourceEnum.label}")
        appendLine("topic: ${session.topic}")
        if (session.tags.isNotEmpty()) {
            appendLine("tags: [${session.tags.joinToString(", ")}]")
        }
        appendLine("---")
        appendLine()
        appendLine("# ${session.title}")
        appendLine()
        appendLine("> **核心摘要**：${session.summary}")
        appendLine()

        if (session.keyConcepts.isNotEmpty()) {
            appendLine("## 关键概念词典")
            appendLine()
            session.keyConcepts.forEach { c ->
                appendLine("- **${c.name}**（${c.importance}）：${c.definition}")
                if (c.analogy.isNotBlank()) {
                    appendLine("  - *直觉类比*：${c.analogy}")
                }
            }
            appendLine()
        }

        if (session.feynmanRubrics.isNotEmpty()) {
            appendLine("## 费曼复述检查标准")
            appendLine()
            session.feynmanRubrics.forEachIndexed { idx, r ->
                appendLine("### ${idx + 1}. ${r.conceptName}")
                r.mustCoverPoints.forEach { pt -> appendLine("- [ ] 必讲要点：$pt") }
                if (r.jargonAvoidanceHint.isNotBlank()) {
                    appendLine("- **避坑提醒**：${r.jargonAvoidanceHint}")
                }
                if (r.passingChecklist.isNotBlank()) {
                    appendLine("- **通过标准**：${r.passingChecklist}")
                }
                appendLine()
            }
        }

        if (session.noteSections.isNotEmpty()) {
            appendLine("## 一、结构化研习笔记")
            appendLine()
            session.noteSections.forEachIndexed { idx, sec ->
                appendLine("### ${idx + 1}. ${sec.heading}")
                appendLine()
                appendLine(sec.content)
                appendLine()
                if (sec.keyTakeaway.isNotBlank()) {
                    appendLine("- **核心要点**：${sec.keyTakeaway}")
                }
                if (sec.userAnnotation.isNotBlank()) {
                    appendLine("- **我的批注**：${sec.userAnnotation}")
                }
                if (sec.codeOrFormula.isNotBlank()) {
                    appendLine()
                    appendLine("```")
                    appendLine(sec.codeOrFormula)
                    appendLine("```")
                }
                appendLine()
            }
        }

        if (session.mindNodes.isNotEmpty()) {
            appendLine("## 二、思维脉络")
            appendLine()
            session.mindNodes.forEach { node ->
                val indent = "  ".repeat(node.level.toInt().coerceIn(0, 4))
                val detailSuffix = if (node.detail.isNotBlank()) " — ${node.detail}" else ""
                appendLine("$indent- **${node.title}**$detailSuffix")
            }
            appendLine()
        }

        if (flashcards.isNotEmpty()) {
            appendLine("## 三、知识卡片（共 ${flashcards.size} 张）")
            appendLine()
            flashcards.forEachIndexed { idx, card ->
                appendLine("${idx + 1}. **问**：${card.front}")
                appendLine("   - **答**：${card.back}")
                if (card.hint.isNotBlank()) {
                    appendLine("   - *助记线索*：${card.hint}")
                }
            }
            appendLine()
        }

        if (session.followUpTrail.isNotBlank() || misconceptions.isNotEmpty()) {
            appendLine("## 四、追问轨迹与误区反思")
            appendLine()
            if (session.followUpTrail.isNotBlank()) {
                appendLine("**追问演进**：${session.followUpTrail}")
                appendLine()
            }
            misconceptions.forEachIndexed { idx, item ->
                val mark = if (item.resolved) "[x]" else "[ ]"
                appendLine("- $mark **误区 ${idx + 1}**：${item.trapSummary}")
                appendLine("  - 原追问：${item.userQuestion}")
                appendLine("  - 精准纠偏：${item.correction}")
                if (item.nextInquiry.isNotBlank()) {
                    appendLine("  - 延伸追问：${item.nextInquiry}")
                }
            }
        }
    }

    /**
     * Formats flashcards into RFC-4180 UTF-8 CSV directly importable into Anki (Front, Back, Tags).
     */
    fun formatFlashcardsAsAnkiCsv(flashcards: List<Flashcard>): String = buildString {
        appendLine("Front,Back,Tags")
        flashcards.forEach { card ->
            val backWithHint = if (card.hint.isNotBlank()) {
                "${card.back}\n\n[线索] ${card.hint}"
            } else {
                card.back
            }
            val safeTag = card.topic.trim().replace(Regex("\\s+"), "_")
            append(csvEscape(card.front))
            append(',')
            append(csvEscape(backWithHint))
            append(',')
            appendLine(csvEscape("MoWu $safeTag"))
        }
    }

    private fun csvEscape(raw: String): String {
        val escaped = raw.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
