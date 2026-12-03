package com.example.domain

import com.example.data.model.ConversationSource
import com.example.data.model.ParsedConversation
import org.json.JSONArray
import org.json.JSONObject

object ConversationParser {

    /**
     * Parses raw text from pasted content, Android ACTION_SEND shares,
     * ChatGPT conversations.json, DeepSeek/Claude JSON exports, or Markdown logs.
     */
    fun parseContent(
        rawContent: String,
        fileName: String? = null
    ): List<ParsedConversation> {
        val trimmed = rawContent.trim()
        if (trimmed.isEmpty()) return emptyList()

        val looksJson = trimmed.startsWith("{") || trimmed.startsWith("[") ||
            fileName?.endsWith(".json", ignoreCase = true) == true

        if (looksJson) {
            val jsonParsed = tryParseJson(trimmed)
            if (jsonParsed.isNotEmpty()) return jsonParsed
        }

        // Fallback to Markdown / Plain text transcript with gentle noise cleaning
        val cleaned = cleanTranscriptNoise(trimmed)
        val detectedSource = detectSource(cleaned, fileName)
        val turnCount = estimateTurnCount(cleaned)
        val guessedTitle = extractTitleFromText(cleaned, fileName)
        return listOf(
            ParsedConversation(
                title = guessedTitle,
                source = detectedSource,
                transcript = cleaned,
                turnCount = turnCount
            )
        )
    }

    /**
     * Removes common copy-paste UI boilerplate from AI chat apps (copy buttons, regenerate prompts,
     * collapsed thinking duration banners) while preserving code blocks, formulas, and dialogue structure.
     */
    fun cleanTranscriptNoise(raw: String): String {
        if (raw.isBlank()) return ""
        val noiseExactLines = setOf(
            "copy",
            "copy code",
            "copied!",
            "copied",
            "复制",
            "复制代码",
            "已复制",
            "重新生成",
            "regenerate",
            "regenerate response",
            "分享",
            "share",
            "赞",
            "踩",
            "朗读",
            "read aloud",
            "编辑",
            "edit",
            "继续生成",
            "内容由 ai 生成，请仔细甄别",
            "内容由ai生成，请仔细甄别",
            "本回答由 ai 生成，内容仅供参考，请仔细甄别。",
            "chatgpt can make mistakes. check important info.",
            "claude can make mistakes. please double-check responses."
        )
        val thinkingBannerRegex = Regex(
            """^(?:已深度思考|深度思考完成|思考过程|thought for)\s*[（(]?\s*(?:用时\s*)?\d+\s*(?:秒|s|seconds?)[)）]?\s*$""",
            RegexOption.IGNORE_CASE
        )

        var inCodeFence = false
        val cleanedLines = mutableListOf<String>()
        var consecutiveBlank = 0

        raw.replace("\r\n", "\n").lines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("```")) {
                inCodeFence = !inCodeFence
                cleanedLines.add(line)
                consecutiveBlank = 0
                return@forEach
            }
            if (inCodeFence) {
                cleanedLines.add(line)
                return@forEach
            }

            if (trimmed.isEmpty()) {
                consecutiveBlank++
                if (consecutiveBlank <= 1) {
                    cleanedLines.add("")
                }
                return@forEach
            }

            val lower = trimmed.lowercase()
            if (lower in noiseExactLines || thinkingBannerRegex.matches(trimmed)) {
                return@forEach
            }

            consecutiveBlank = 0
            cleanedLines.add(line.trimEnd())
        }

        return cleanedLines.joinToString("\n").trim()
    }

    /**
     * Intelligently condenses ultra-long transcripts before sending to the AI engine.
     * Instead of hard-truncating the tail (which loses final conclusions & breakthroughs),
     * keeps the opening context, extracts middle user questions, and preserves the complete ending.
     */
    fun smartCondenseForDistillation(raw: String, maxChars: Int = 24_000): String {
        val cleaned = cleanTranscriptNoise(raw)
        if (cleaned.length <= maxChars) return cleaned

        val headBudget = (maxChars * 0.36).toInt()
        val tailBudget = (maxChars * 0.48).toInt()
        val middleBudget = (maxChars - headBudget - tailBudget - 300).coerceAtLeast(1000)

        val head = cleaned.take(headBudget).substringBeforeLast('\n', cleaned.take(headBudget))
        val tailRaw = cleaned.takeLast(tailBudget)
        val tail = tailRaw.substringAfter('\n', tailRaw)

        val middleStart = head.length.coerceAtMost(cleaned.length)
        val middleEnd = (cleaned.length - tail.length).coerceAtLeast(middleStart)
        val middleSlice = cleaned.substring(middleStart, middleEnd)

        val userTurnRegex = Regex(
            """(?m)^(?:#{1,4}\s*)?(?:\*\*)?(User|Human|You|我|用户|问|Q)(?:\*\*)?[:：].*$""",
            RegexOption.IGNORE_CASE
        )
        val middleQuestions = userTurnRegex.findAll(middleSlice)
            .map { it.value.trim() }
            .filter { it.length >= 6 }
            .take(18)
            .joinToString("\n")
            .take(middleBudget)

        return buildString {
            appendLine(head.trim())
            appendLine()
            appendLine("...[长对话中段已智能压缩，以下保留中段关键追问与完整后半段结论]...")
            if (middleQuestions.isNotBlank()) {
                appendLine("【中段学习者追问摘要】")
                appendLine(middleQuestions)
            }
            appendLine()
            append(tail.trim())
        }.take(maxChars)
    }

    fun detectSource(
        text: String,
        fileName: String? = null,
        referrerHint: String? = null
    ): ConversationSource {
        val combined = "${referrerHint.orEmpty()}\n${fileName.orEmpty()}\n${text.take(3000)}".lowercase()
        return when {
            combined.contains("deepseek") ||
                combined.contains("深度求索") ||
                combined.contains("deepseek-r1") ||
                combined.contains("deepseek-v3") ||
                combined.contains("chat.deepseek.com") ||
                combined.contains("com.deepseek") -> ConversationSource.DEEPSEEK

            combined.contains("chatgpt") ||
                combined.contains("openai") ||
                combined.contains("chatgpt.com") ||
                combined.contains("gpt-4") ||
                combined.contains("gpt-5") ||
                combined.contains("com.openai") -> ConversationSource.CHATGPT

            else -> ConversationSource.OTHER
        }
    }

    /**
     * Returns a fine-grained display platform hint (e.g. Claude / Gemini / Kimi / 豆包 / 通义千问)
     * while keeping the persisted ConversationSource enum strictly backward-compatible.
     */
    fun detectPlatformLabel(
        text: String,
        source: ConversationSource,
        urlOrFile: String? = null
    ): String {
        val sample = "${urlOrFile.orEmpty()}\n${text.take(2500)}".lowercase()
        return when {
            source == ConversationSource.DEEPSEEK || sample.contains("deepseek") -> "DeepSeek"
            source == ConversationSource.CHATGPT || sample.contains("chatgpt") || sample.contains("openai") -> "ChatGPT"
            sample.contains("claude.ai") || sample.contains("anthropic") || sample.contains("claude") -> "Claude"
            sample.contains("gemini.google") || sample.contains("gemini") -> "Gemini"
            sample.contains("kimi.moonshot") || sample.contains("kimi") -> "Kimi"
            sample.contains("doubao") || sample.contains("豆包") -> "豆包"
            sample.contains("tongyi") || sample.contains("qwen") || sample.contains("通义千问") -> "通义千问"
            sample.contains("yuanbao") || sample.contains("元宝") -> "腾讯元宝"
            sample.contains("perplexity") -> "Perplexity"
            else -> source.label
        }
    }

    /**
     * Fast, deterministic local pre-classification shown immediately upon share/paste receipt
     * before AI completes deep semantic topic & tag extraction.
     */
    fun classifyQuickCategory(text: String, titleHint: String = ""): String {
        val sample = "$titleHint\n${text.take(2500)}".lowercase()
        val rules: List<Pair<String, List<String>>> = listOf(
            "人工智能与算法" to listOf(
                "transformer", "attention", "llm", "大模型", "神经网络", "梯度", "微调",
                "rag", "embedding", "token", "强化学习", "机器学习", "深度学习", "prompt", "agent"
            ),
            "编程与架构" to listOf(
                "kotlin", "java", "python", "typescript", "compose", "android", "sql",
                "数据库", "微服务", "并发", "协程", "架构", "api", "算法", "复杂度", "代码", "函数", "git", "docker"
            ),
            "数学与逻辑" to listOf(
                "概率", "贝叶斯", "矩阵", "微积分", "导数", "定理", "证明", "统计", "分布", "线性代数", "博弈论"
            ),
            "产品与商业" to listOf(
                "商业模式", "增长", "留存", "okr", "kpi", "需求", "用户画像", "财务", "估值", "护城河", "定价", "复盘"
            ),
            "语言与写作" to listOf(
                "英语", "语法", "翻译", "写作", "润色", "词汇", "雅思", "托福", "修辞", "文章结构"
            ),
            "人文与社科" to listOf(
                "历史", "哲学", "心理学", "认知偏差", "社会学", "经济学", "文学", "伦理", "思想史"
            ),
            "科学探索" to listOf(
                "物理", "量子", "生物", "基因", "化学", "神经科学", "天体", "进化"
            )
        )

        var bestCategory = "综合研习"
        var bestScore = 0
        for ((category, keywords) in rules) {
            val score = keywords.count { sample.contains(it) }
            if (score > bestScore) {
                bestScore = score
                bestCategory = category
            }
        }
        return bestCategory
    }

    fun estimateTurnCount(text: String): Int {
        val roleRegex = Regex(
            pattern = """(?m)^(?:#{1,4}\s*)?(?:\*\*)?(User|Assistant|Human|AI|You|ChatGPT|DeepSeek|Claude|Gemini|Kimi|豆包|我|用户|问|答|助手)(?:\*\*)?[:：]""",
            option = RegexOption.IGNORE_CASE
        )
        val matches = roleRegex.findAll(text).count()
        return if (matches > 0) matches else maxOf(1, text.lines().count { it.isNotBlank() } / 4)
    }

    private fun extractTitleFromText(text: String, fileName: String?): String {
        val headingMatch = Regex("""(?m)^#\s+(.+)$""").find(text)
        if (headingMatch != null) {
            return headingMatch.groupValues[1].trim().take(80)
        }
        val firstLine = text.lines().firstOrNull { it.trim().length >= 4 }?.trim().orEmpty()
        val cleaned = firstLine
            .removePrefix("User:").removePrefix("用户:").removePrefix("我:")
            .removePrefix("Q:").removePrefix("问:")
            .trim()
        if (cleaned.isNotEmpty()) return cleaned.take(60)
        return fileName?.substringBeforeLast('.')?.take(60)?.ifBlank { "导入的对话记录" } ?: "导入的对话记录"
    }

    private fun tryParseJson(raw: String): List<ParsedConversation> {
        return try {
            if (raw.startsWith("[")) {
                val arr = JSONArray(raw)
                val results = mutableListOf<ParsedConversation>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    parseConversationObject(obj)?.let { results.add(it) }
                }
                results
            } else {
                val obj = JSONObject(raw)
                val listArray = obj.optJSONArray("conversations")
                    ?: obj.optJSONArray("data")
                    ?: obj.optJSONArray("chats")
                if (listArray != null) {
                    val results = mutableListOf<ParsedConversation>()
                    for (i in 0 until listArray.length()) {
                        val item = listArray.optJSONObject(i) ?: continue
                        parseConversationObject(item)?.let { results.add(it) }
                    }
                    if (results.isNotEmpty()) return results
                }
                listOfNotNull(parseConversationObject(obj))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseConversationObject(obj: JSONObject): ParsedConversation? {
        val title = obj.optString("title").ifBlank {
            obj.optString("name").ifBlank { "未命名对话" }
        }

        // Case 1: ChatGPT / DeepSeek mapping tree format
        val mapping = obj.optJSONObject("mapping")
        if (mapping != null) {
            val turns = extractFromMappingTree(mapping, obj.optString("current_node"))
            if (turns.isNotEmpty()) {
                val transcript = turns.joinToString("\n\n") { (role, text) -> "$role:\n$text" }
                val source = when {
                    obj.toString().lowercase().contains("deepseek") -> ConversationSource.DEEPSEEK
                    else -> ConversationSource.CHATGPT
                }
                return ParsedConversation(
                    title = title.take(80),
                    source = source,
                    transcript = transcript,
                    turnCount = turns.size
                )
            }
        }

        // Case 2: Linear messages array (DeepSeek / Claude / OpenAI API / Kimi / Markdown-to-JSON exports)
        val messages = obj.optJSONArray("messages")
            ?: obj.optJSONArray("chat_messages")
            ?: obj.optJSONArray("items")
            ?: obj.optJSONArray("fragments")
        if (messages != null) {
            val turns = mutableListOf<Pair<String, String>>()
            for (i in 0 until messages.length()) {
                val msg = messages.optJSONObject(i) ?: continue
                val roleRaw = msg.optString("role", msg.optString("sender", "user")).lowercase()
                if (roleRaw == "system") continue
                val role = if (roleRaw.contains("user") || roleRaw.contains("human") || roleRaw == "request") "用户" else "AI"
                val content = extractMessageText(msg)
                if (content.isNotBlank()) {
                    turns.add(role to content)
                }
            }
            if (turns.isNotEmpty()) {
                val transcript = turns.joinToString("\n\n") { (role, text) -> "$role:\n$text" }
                val source = detectSource(obj.toString(), title)
                return ParsedConversation(
                    title = title.take(80),
                    source = source,
                    transcript = transcript,
                    turnCount = turns.size
                )
            }
        }
        return null
    }

    private fun extractFromMappingTree(
        mapping: JSONObject,
        currentNodeId: String
    ): List<Pair<String, String>> {
        val orderedNodes = mutableListOf<JSONObject>()
        if (currentNodeId.isNotBlank() && mapping.has(currentNodeId)) {
            val visited = mutableSetOf<String>()
            var cursor: String? = currentNodeId
            while (!cursor.isNullOrBlank() && visited.add(cursor)) {
                val node = mapping.optJSONObject(cursor) ?: break
                orderedNodes.add(node)
                cursor = node.optString("parent").takeIf { it.isNotBlank() && it != "null" }
            }
            orderedNodes.reverse()
        } else {
            val keys = mapping.keys()
            while (keys.hasNext()) {
                mapping.optJSONObject(keys.next())?.let { orderedNodes.add(it) }
            }
        }

        val turns = mutableListOf<Pair<String, String>>()
        for (node in orderedNodes) {
            val message = node.optJSONObject("message") ?: continue
            val author = message.optJSONObject("author")
            val roleRaw = author?.optString("role", "")?.lowercase()
                ?: message.optString("role", "").lowercase()
            if (roleRaw == "system" || roleRaw == "tool") continue
            val role = if (roleRaw == "user" || roleRaw == "human") "用户" else "AI"
            val text = extractMessageText(message)
            if (text.isNotBlank()) {
                turns.add(role to text)
            }
        }
        return turns
    }

    private fun extractMessageText(messageObj: JSONObject): String {
        // Claude export format: content is a JSONArray of {type: "text", text: "..."}
        val contentArr = messageObj.optJSONArray("content")
        if (contentArr != null) {
            val sb = StringBuilder()
            for (i in 0 until contentArr.length()) {
                val item = contentArr.opt(i)
                when (item) {
                    is String -> if (item.isNotBlank()) sb.appendLine(item)
                    is JSONObject -> {
                        val t = item.optString("text").ifBlank { item.optString("content") }
                        if (t.isNotBlank()) sb.appendLine(t)
                    }
                }
            }
            val joined = sb.toString().trim()
            if (joined.isNotBlank()) return joined
        }

        val contentObj = messageObj.optJSONObject("content")
        if (contentObj != null) {
            val parts = contentObj.optJSONArray("parts")
            if (parts != null) {
                val builder = StringBuilder()
                for (i in 0 until parts.length()) {
                    val item = parts.opt(i)
                    when (item) {
                        is String -> if (item.isNotBlank()) builder.appendLine(item)
                        is JSONObject -> {
                            val textPart = item.optString("text")
                            if (textPart.isNotBlank()) builder.appendLine(textPart)
                        }
                    }
                }
                val joined = builder.toString().trim()
                if (joined.isNotBlank()) return joined
            }
            val directText = contentObj.optString("text")
            if (directText.isNotBlank()) return directText.trim()
        }

        val reasoning = messageObj.optString("reasoning_content").trim()
        val direct = messageObj.optString("content", messageObj.optString("text")).trim()
        return if (reasoning.isNotBlank() && direct.isNotBlank()) {
            "[思考过程节选] ${reasoning.take(500)}\n$direct"
        } else {
            direct
        }
    }
}
