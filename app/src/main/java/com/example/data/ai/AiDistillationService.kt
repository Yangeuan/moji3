package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.ConversationSource
import com.example.data.model.DistillationResult
import com.example.data.model.DistillationTemplate
import com.example.data.model.DraftFlashcard
import com.example.data.model.DraftMisconception
import com.example.data.model.DraftQuizQuestion
import com.example.data.model.FeynmanCheckCriterion
import com.example.data.model.FeynmanEvaluationResult
import com.example.data.model.KeyConceptItem
import com.example.data.model.MindNode
import com.example.data.model.NoteSection
import com.example.data.model.SocraticMessage
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiDistillationService"
private const val MODEL_NAME = "gemini-3.8-flash"
private const val TIMEOUT_MS = 90_000L

private const val DISTILLATION_JSON_SPEC = """
你必须严格输出单个合法的 JSON 对象（不要包含 Markdown 代码块或任何额外解释文字），必须包含以下字段：
{
  "title": "10-32字中文研习标题",
  "topic": "核心学科或领域主题",
  "summary": "60-220字核心认知浓缩",
  "tags": ["3到6个关键词标签"],
  "keyConcepts": [
    {"name": "概念名", "definition": "精准定义", "importance": "核心|进阶|边界", "analogy": "生活化类比"}
  ],
  "feynmanRubrics": [
    {"conceptName": "核心概念", "mustCoverPoints": ["必讲要点1", "必讲要点2"], "jargonAvoidanceHint": "术语避坑提示", "passingChecklist": "通过标准"}
  ],
  "noteSections": [
    {"heading": "小节标题", "content": "结构化讲解", "keyTakeaway": "一句话核心结论", "codeOrFormula": ""}
  ],
  "mindNodes": [
    {"nodeId": "n1", "parentId": "", "title": "根节点", "detail": "精炼解释", "level": 0}
  ],
  "followUpTrail": "用户在对话中的追问演进路径与延伸方向",
  "flashcards": [
    {"front": "主动回忆提问", "back": "精准答案", "hint": "助记线索"}
  ],
  "quizQuestions": [
    {"conceptTag": "知识点", "question": "单选题干", "options": ["选项A", "选项B", "选项C", "选项D"], "correctIndex": 0, "explanation": "详细解析"}
  ],
  "misconceptions": [
    {"userQuestion": "原对话困惑", "trapSummary": "认知盲区", "correction": "准确心智模型", "nextInquiry": "建议延伸追问"}
  ]
}
"""

private const val FEYNMAN_JSON_SPEC = """
严格输出单个合法 JSON 对象（无额外文字）：
{
  "score": 0到100的整数,
  "strengths": ["2到3条亮点"],
  "gaps": ["1到3条遗漏或逻辑漏洞"],
  "refinedModelAnswer": "80-220字示范级通俗费曼讲解"
}
"""

private const val BONUS_QUIZ_JSON_SPEC = """
严格输出单个合法 JSON 对象（无额外文字）：
{
  "questions": [
    {"conceptTag": "知识点", "question": "题干", "options": ["选项A", "选项B", "选项C", "选项D"], "correctIndex": 0, "explanation": "详细解析"}
  ]
}
"""

private const val SOCRATIC_NOTE_JSON_SPEC = """
严格输出单个合法 JSON 对象（无额外文字）：
{
  "heading": "8-24字追问新悟标题",
  "content": "80-400字核心推理与理解",
  "keyTakeaway": "一句话核心结论",
  "codeOrFormula": ""
}
"""

class AiDistillationService(
    private val providerConfigStore: AiProviderConfigStore? = null
) {

    private suspend fun activeCustomProfile(): AiProviderProfile? =
        providerConfigStore?.getCurrentConfig()?.activeProfile

    private suspend fun activeFastProfile(): AiProviderProfile? =
        providerConfigStore?.getCurrentConfig()?.resolveFastTaskProfile()

    private val distillationSchema: Schema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "简洁凝练的中文研习标题（10-32字）"),
            "topic" to Schema.string(description = "核心学科或领域主题（例如：深度学习、分布式系统、经济学、Python 异步）"),
            "summary" to Schema.string(description = "一段话浓缩本次对话最核心的认知收获（60-220字）"),
            "tags" to Schema.array(
                items = Schema.string(),
                description = "3到6个核心关键词标签"
            ),
            "keyConcepts" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(description = "关键概念名称（2-24字）"),
                        "definition" to Schema.string(description = "精准而通俗的一两句概念界定"),
                        "importance" to Schema.enumeration(
                            values = listOf("核心", "进阶", "边界"),
                            description = "该概念在知识体系中的层次"
                        ),
                        "analogy" to Schema.string(description = "帮助直觉理解的生活化类比或典型应用场景")
                    )
                ),
                description = "3到6个从对话中自动提取的关键概念及其类比界定"
            ),
            "feynmanRubrics" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "conceptName" to Schema.string(description = "待进行费曼复述检验的核心概念名称"),
                        "mustCoverPoints" to Schema.array(
                            items = Schema.string(),
                            description = "2到4条复述时必须讲清楚的关键因果、前提或机制要点"
                        ),
                        "jargonAvoidanceHint" to Schema.string(description = "需要警惕的术语堆砌或空泛套话提醒"),
                        "passingChecklist" to Schema.string(description = "一句话明确的费曼复述通过标准")
                    )
                ),
                description = "2到4套针对本篇核心概念的费曼复述检查标准（评分细则）"
            ),
            "noteSections" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "heading" to Schema.string(description = "笔记小节标题"),
                        "content" to Schema.string(description = "清晰、有深度的结构化讲解"),
                        "keyTakeaway" to Schema.string(description = "本节一句话核心结论"),
                        "codeOrFormula" to Schema.string(description = "如有代码、命令或公式则填写，否则为空字符串")
                    ),
                    optionalProperties = listOf("codeOrFormula")
                ),
                description = "3到6个结构化主题笔记章节"
            ),
            "mindNodes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "nodeId" to Schema.string(description = "节点唯一短ID，如 n1, n2, n3"),
                        "parentId" to Schema.string(description = "父节点 nodeId，根节点为空字符串"),
                        "title" to Schema.string(description = "概念节点名称"),
                        "detail" to Schema.string(description = "该节点的精炼解释或因果关系"),
                        "level" to Schema.integer(description = "层级：0为根主题，1为一级分支，2为二级要点")
                    )
                ),
                description = "6到14个层级思维脉络节点，形成完整的树形知识结构"
            ),
            "followUpTrail" to Schema.string(description = "分析用户在对话中的追问演进路径：从最初的切入点如何一步步深入本质，以及还值得继续追问的方向"),
            "flashcards" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "front" to Schema.string(description = "能触发主动回忆的精准提问"),
                        "back" to Schema.string(description = "准确、凝练、可自检的答案"),
                        "hint" to Schema.string(description = "助记线索或关键词提示")
                    )
                ),
                description = "4到8张高质量间隔复习知识卡片"
            ),
            "quizQuestions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "conceptTag" to Schema.string(description = "考察的知识点标签"),
                        "question" to Schema.string(description = "结合场景或概念辨析的单选题干"),
                        "options" to Schema.array(
                            items = Schema.string(),
                            description = "4个清晰且有区分度的选项"
                        ),
                        "correctIndex" to Schema.integer(description = "正确选项索引（0到3）"),
                        "explanation" to Schema.string(description = "清晰解析为何选此项及常见干扰项误区")
                    )
                ),
                description = "3到5道概念辨析与场景应用测验题"
            ),
            "misconceptions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "userQuestion" to Schema.string(description = "用户在原对话中的困惑、追问或易混点"),
                        "trapSummary" to Schema.string(description = "初学者最容易陷入的认知误区或思维盲区"),
                        "correction" to Schema.string(description = "纠正后的准确心智模型与本质理解"),
                        "nextInquiry" to Schema.string(description = "建议下次继续向 AI 深挖的追问句")
                    )
                ),
                description = "2到4条追问反思与误区纠偏记录"
            )
        )
    )

    private val feynmanSchema: Schema = Schema.obj(
        properties = mapOf(
            "score" to Schema.integer(description = "费曼复述掌握评分（0到100），综合准确性、清晰度、是否避免生搬术语"),
            "strengths" to Schema.array(
                items = Schema.string(),
                description = "2到3条讲得准确、直观或类比精彩的亮点"
            ),
            "gaps" to Schema.array(
                items = Schema.string(),
                description = "1到3条被遗漏的关键前提、逻辑跳跃或模糊表述"
            ),
            "refinedModelAnswer" to Schema.string(description = "用通俗而严谨的语言重写一段示范级费曼讲解（80-220字）")
        )
    )

    private val bonusQuizSchema: Schema = Schema.obj(
        properties = mapOf(
            "questions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "conceptTag" to Schema.string(description = "知识点标签"),
                        "question" to Schema.string(description = "全新的实战/概念辨析题干"),
                        "options" to Schema.array(items = Schema.string(), description = "4个选项"),
                        "correctIndex" to Schema.integer(description = "正确选项索引 0-3"),
                        "explanation" to Schema.string(description = "详细解析")
                    )
                ),
                description = "3道不重复的新测验题"
            )
        )
    )

    private val distillationModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = distillationSchema
                temperature = 0.4f
            }
        )
    }

    private val feynmanModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = feynmanSchema
                temperature = 0.3f
            }
        )
    }

    private val bonusQuizModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = bonusQuizSchema
                temperature = 0.5f
            }
        )
    }

    private val socraticChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                temperature = 0.55f
            }
        )
    }

    private val socraticNoteSchema: Schema = Schema.obj(
        properties = mapOf(
            "heading" to Schema.string(description = "追问新悟的小节标题（8-24字）"),
            "content" to Schema.string(description = "提炼后的核心推理与完整理解（80-400字）"),
            "keyTakeaway" to Schema.string(description = "一句话点破本质的核心结论"),
            "codeOrFormula" to Schema.string(description = "如有代码或公式则填写，否则为空字符串")
        ),
        optionalProperties = listOf("codeOrFormula")
    )

    private val socraticInsightModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = socraticNoteSchema
                temperature = 0.3f
            }
        )
    }

    suspend fun distillConversation(
        rawTranscript: String,
        source: ConversationSource,
        titleHint: String? = null,
        template: DistillationTemplate = DistillationTemplate.GENERAL,
        customPromptNote: String = ""
    ): DistillationResult {
        val clippedTranscript = com.example.domain.ConversationParser.smartCondenseForDistillation(
            raw = rawTranscript,
            maxChars = 24_000
        )
        val prompt = buildString {
            appendLine("你是一位严谨而善于启发的深度学习导师，擅长把用户与 ${source.label} 的对话转化为真正可内化的学习材料。")
            appendLine("当前研习模板风格：「${template.label}」—— ${template.promptDirectives}")
            if (customPromptNote.isNotBlank()) {
                appendLine("学习者自定义提炼侧重：${customPromptNote.trim().take(300)}")
            }
            appendLine("请仔细阅读以下对话记录，全部使用清晰、自然、优雅的简体中文输出严格符合 JSON Schema 的学习提炼结果：")
            appendLine("- 关键概念（keyConcepts）必须提炼 3-6 个对话中最核心的术语/原理，给出准确定义、重要层级与通俗类比。")
            appendLine("- 费曼复述检查标准（feynmanRubrics）必须给出 2-4 套可落地的口述自检标准：包含必讲要点（mustCoverPoints）、避免堆砌术语的提醒（jargonAvoidanceHint）与明确通过标准（passingChecklist）。")
            appendLine("- 结构化笔记要提炼本质逻辑与因果，不要照抄废话；如有代码或数学公式放入 codeOrFormula。")
            appendLine("- 思维脉络必须有一个 level=0 且 parentId=\"\" 的核心根节点，向下展开清晰的一级和二级节点。")
            appendLine("- 知识卡片问题必须触发主动回忆（避免是非题），答案精准简洁。")
            appendLine("- 测验题必须有真实辨析度，每个题恰好 4 个选项，correctIndex 对应正确项（0-3）。")
            appendLine("- 追问与误区要敏锐捕捉用户提问中隐含的困惑或该主题最常见的认知陷阱，并给出延伸追问建议。")
            if (!titleHint.isNullOrBlank()) {
                appendLine("参考对话标题：$titleHint")
            }
            appendLine("\n=== 原始对话内容开始 ===")
            appendLine(clippedTranscript)
            appendLine("=== 原始对话内容结束 ===")
        }

        val customProfile = activeCustomProfile()
        val jsonText = executeWithTimeout("对话提炼") {
            if (customProfile != null) {
                OpenAiCompatibleClient.completeJson(
                    profile = customProfile,
                    systemPrompt = "你是一位严谨的深度学习结构化提炼引擎。$DISTILLATION_JSON_SPEC",
                    userPrompt = prompt,
                    temperature = 0.4
                )
            } else {
                distillationModel.generateContent(prompt).text
            }
        }
        return parseDistillationJson(jsonText)
    }

    suspend fun evaluateFeynman(
        conceptTitle: String,
        referenceContext: String,
        userExplanation: String,
        rubric: FeynmanCheckCriterion? = null
    ): FeynmanEvaluationResult {
        val prompt = buildString {
            appendLine("你是一位温和但严谨的费曼学习法教练。")
            appendLine("学习者正在尝试用自己的大白话向初学者讲清楚概念：「$conceptTitle」。")
            if (rubric != null) {
                appendLine("\n=== 必须逐项核对的费曼复述检查标准 ===")
                if (rubric.mustCoverPoints.isNotEmpty()) {
                    appendLine("必讲核心要点：")
                    rubric.mustCoverPoints.forEachIndexed { idx, pt -> appendLine("${idx + 1}. $pt") }
                }
                if (rubric.jargonAvoidanceHint.isNotBlank()) {
                    appendLine("术语规避检查：${rubric.jargonAvoidanceHint}")
                }
                if (rubric.passingChecklist.isNotBlank()) {
                    appendLine("通过标准：${rubric.passingChecklist}")
                }
            }
            if (referenceContext.isNotBlank()) {
                appendLine("\n相关研习笔记参考：${referenceContext.take(3000)}")
            }
            appendLine("\n学习者的费曼复述如下：")
            appendLine(userExplanation.trim().take(3500))
            appendLine("\n请严格对照上述检查标准客观评估这份复述：指出亮点、逐条暴露未覆盖的必讲要点或术语堆砌漏洞，给出 0-100 分以及一段示范级通俗讲解。")
        }

        val customProfile = activeCustomProfile()
        val jsonText = executeWithTimeout("费曼复述评估") {
            if (customProfile != null) {
                OpenAiCompatibleClient.completeJson(
                    profile = customProfile,
                    systemPrompt = "你是一位严谨的费曼学习法教练。$FEYNMAN_JSON_SPEC",
                    userPrompt = prompt,
                    temperature = 0.3
                )
            } else {
                feynmanModel.generateContent(prompt).text
            }
        }
        val json = JSONObject(OpenAiCompatibleClient.extractCleanJsonObject(jsonText))
        val score = json.optInt("score", 70).coerceIn(0, 100)
        val strengths = json.optJSONArray("strengths").toStringList(max = 6)
        val gaps = json.optJSONArray("gaps").toStringList(max = 6)
        val refined = json.optString("refinedModelAnswer").ifBlank { "试着用一个生活类比串联概念的核心原因与结果。" }
        return FeynmanEvaluationResult(
            score = score,
            strengths = strengths,
            gaps = gaps,
            refinedModelAnswer = refined.take(1800)
        )
    }

    suspend fun generateBonusQuiz(
        sessionTitle: String,
        summary: String,
        existingQuestions: List<String>
    ): List<DraftQuizQuestion> {
        val prompt = buildString {
            appendLine("请基于以下研习主题，生成 3 道全新的高质量单选题（4个选项，注重实战判断与概念辨析），不要与已有题目重复：")
            appendLine("主题：$sessionTitle")
            appendLine("核心摘要：$summary")
            if (existingQuestions.isNotEmpty()) {
                appendLine("已有题目（请避开重复）：")
                existingQuestions.take(8).forEach { appendLine("- $it") }
            }
        }

        val customProfile = activeFastProfile()
        val jsonText = executeWithTimeout("生成补充测验") {
            if (customProfile != null) {
                OpenAiCompatibleClient.completeJson(
                    profile = customProfile,
                    systemPrompt = "你是严谨的深度学习出题引擎。$BONUS_QUIZ_JSON_SPEC",
                    userPrompt = prompt,
                    temperature = 0.5
                )
            } else {
                bonusQuizModel.generateContent(prompt).text
            }
        }
        val json = JSONObject(OpenAiCompatibleClient.extractCleanJsonObject(jsonText))
        return parseQuizArray(json.optJSONArray("questions"))
    }

    suspend fun distillFromScreenshots(
        bitmaps: List<Bitmap>,
        source: ConversationSource,
        extraNote: String = "",
        template: DistillationTemplate = DistillationTemplate.GENERAL,
        customPromptNote: String = ""
    ): DistillationResult {
        require(bitmaps.isNotEmpty()) { "请至少选择一张对话截图。" }
        val prompt = buildString {
            appendLine("你是一位严谨的深度学习导师。下面按顺序提供了用户与 ${source.label} 的聊天记录截图（共 ${bitmaps.size} 张）。")
            appendLine("当前研习模板风格：「${template.label}」—— ${template.promptDirectives}")
            if (customPromptNote.isNotBlank()) {
                appendLine("学习者自定义提炼侧重：${customPromptNote.trim().take(300)}")
            }
            appendLine("请准确识别截图中的提问、追问与 AI 回答内容（包含代码与公式），全部用清晰的简体中文输出严格符合 JSON Schema 的四维研习提炼结果：")
            appendLine("- 请完整提取：3-6 个关键概念（含定义与类比）、2-4 套费曼复述检查标准（必讲要点/防术语堆砌/通过标准）、结构化笔记、层级思维脉络、4-8张待复习知识卡片、3-5道辨析测验题、2-4条追问与误区反思。")
            if (extraNote.isNotBlank()) {
                appendLine("用户补充背景：${extraNote.take(800)}")
            }
        }
        val customProfile = activeCustomProfile()
        val jsonText = executeWithTimeout("截图多模态提炼") {
            if (customProfile != null && customProfile.supportsVision) {
                OpenAiCompatibleClient.completeVisionJson(
                    profile = customProfile,
                    bitmaps = bitmaps.take(5),
                    systemPrompt = "你是支持多模态识图的深度学习结构化提炼引擎。$DISTILLATION_JSON_SPEC",
                    userPrompt = prompt
                )
            } else {
                // Built-in Firebase AI Logic handles multimodal vision seamlessly (even if custom text-only model is active)
                val inputContent = content {
                    bitmaps.take(5).forEach { bmp -> image(bmp) }
                    text(prompt)
                }
                distillationModel.generateContent(inputContent).text
            }
        }
        return parseDistillationJson(jsonText)
    }

    fun streamSocraticReply(
        sessionTitle: String,
        sessionSummary: String,
        history: List<SocraticMessage>,
        userMessage: String
    ): Flow<String> = flow {
        val systemPreamble = buildString {
            appendLine("你是「墨悟」的苏格拉底式研习导师。你正在围绕研习篇章《$sessionTitle》引导学习者深入思考。")
            appendLine("背景摘要：$sessionSummary")
            appendLine("引导原则：")
            appendLine("1. 不要直接扔出长篇大论的标准答案，先肯定学习者思考中准确的部分，再通过 1-2 个直击本质的启发式反问或生活类比，帮他们自己推导出核心机制。")
            appendLine("2. 若学习者主动要求给出完整总结或明显卡住，再给出清晰精炼的解答，并用一个检查理解的小问题收尾。")
            appendLine("3. 语言温和、凝练、有书卷感，每次回复控制在 120-260 字以内。")
        }

        val customProfile = activeFastProfile()
        try {
            withTimeout(TIMEOUT_MS) {
                if (customProfile != null) {
                    OpenAiCompatibleClient.streamChatCompletion(
                        profile = customProfile,
                        systemPrompt = systemPreamble,
                        history = history,
                        userMessage = userMessage
                    ).collect { accumulated ->
                        emit(accumulated)
                    }
                } else {
                    val chatHistory = mutableListOf(
                        content("user") { text(systemPreamble) },
                        content("model") { text("明白。我将以苏格拉底式启发引导你深入思考《$sessionTitle》，请说出你的想法或追问。") }
                    )
                    history.takeLast(12).forEach { msg ->
                        chatHistory.add(
                            content(if (msg.role == "user") "user" else "model") {
                                text(msg.text)
                            }
                        )
                    }
                    val chat = socraticChatModel.startChat(history = chatHistory)
                    val acc = StringBuilder()
                    chat.sendMessageStream(userMessage.trim()).collect { chunk ->
                        val piece = chunk.text.orEmpty()
                        if (piece.isNotEmpty()) {
                            acc.append(piece)
                            emit(acc.toString())
                        }
                    }
                    if (acc.isBlank()) {
                        throw IllegalStateException("导师暂时没有返回内容，请重试。")
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Socratic stream timed out", e)
            throw IllegalStateException("追问对练超时，请重试。", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Socratic stream failed", e)
            throw IllegalStateException(e.localizedMessage ?: "追问对练失败，请重试。", e)
        }
    }

    suspend fun distillSocraticInsight(
        sessionTitle: String,
        messages: List<SocraticMessage>
    ): NoteSection {
        val transcript = messages.joinToString("\n\n") { msg ->
            val who = if (msg.role == "user") "学习者" else "导师"
            "$who：${msg.text}"
        }.take(6000)
        val prompt = """
            请把下面关于《$sessionTitle》的苏格拉底追问对练，浓缩为一节适合追加到结构化笔记中的「追问新悟」章节（简体中文 JSON）：
            
            $transcript
        """.trimIndent()
        val customProfile = activeFastProfile()
        val jsonText = executeWithTimeout("提炼追问新悟") {
            if (customProfile != null) {
                OpenAiCompatibleClient.completeJson(
                    profile = customProfile,
                    systemPrompt = "请将追问记录提炼为单节笔记。$SOCRATIC_NOTE_JSON_SPEC",
                    userPrompt = prompt,
                    temperature = 0.3
                )
            } else {
                socraticInsightModel.generateContent(prompt).text
            }
        }
        val json = JSONObject(OpenAiCompatibleClient.extractCleanJsonObject(jsonText))
        return NoteSection(
            heading = json.optString("heading").trim().ifBlank { "追问新悟" }.take(120),
            content = json.optString("content").trim().ifBlank { "通过追问深化了对该主题的理解。" }.take(1500),
            keyTakeaway = json.optString("keyTakeaway").trim().take(300),
            codeOrFormula = json.optString("codeOrFormula").trim().take(1200),
            userAnnotation = ""
        )
    }

    private suspend fun executeWithTimeout(
        taskName: String,
        block: suspend () -> String?
    ): String {
        return try {
            val result = withTimeout(TIMEOUT_MS) { block() }
            if (result.isNullOrBlank()) {
                throw IllegalStateException("${taskName}返回了空结果，请稍后重试。")
            }
            result
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "$taskName timed out", e)
            throw IllegalStateException("${taskName}超过 60 秒未响应，请检查网络或缩短文本后重试。", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "$taskName failed", e)
            throw IllegalStateException(e.localizedMessage ?: "${taskName}失败，请稍后重试。", e)
        }
    }

    private fun parseDistillationJson(raw: String): DistillationResult {
        val json = JSONObject(OpenAiCompatibleClient.extractCleanJsonObject(raw))
        val title = json.optString("title").trim().ifBlank { "AI 对话研习笔记" }.take(150)
        val topic = json.optString("topic").trim().ifBlank { "综合研习" }.take(70)
        val summary = json.optString("summary").trim().ifBlank { "本次对话已提炼核心概念与记忆卡片。" }.take(1100)
        val tags = json.optJSONArray("tags").toStringList(max = 8).ifEmpty { listOf(topic) }
        val followUpTrail = json.optString("followUpTrail").trim().take(3800)

        val sectionsArr = json.optJSONArray("noteSections")
        val noteSections = mutableListOf<NoteSection>()
        if (sectionsArr != null) {
            for (i in 0 until minOf(sectionsArr.length(), 15)) {
                val obj = sectionsArr.optJSONObject(i) ?: continue
                val heading = obj.optString("heading").trim()
                val content = obj.optString("content").trim()
                if (heading.isNotBlank() && content.isNotBlank()) {
                    noteSections.add(
                        NoteSection(
                            heading = heading.take(120),
                            content = content.take(1500),
                            keyTakeaway = obj.optString("keyTakeaway").trim().take(300),
                            codeOrFormula = obj.optString("codeOrFormula").trim().take(1200)
                        )
                    )
                }
            }
        }

        val mindArr = json.optJSONArray("mindNodes")
        val mindNodes = mutableListOf<MindNode>()
        if (mindArr != null) {
            for (i in 0 until minOf(mindArr.length(), 30)) {
                val obj = mindArr.optJSONObject(i) ?: continue
                val nodeTitle = obj.optString("title").trim()
                if (nodeTitle.isNotBlank()) {
                    mindNodes.add(
                        MindNode(
                            nodeId = obj.optString("nodeId").trim().ifBlank { "n${i + 1}" }.take(32),
                            parentId = obj.optString("parentId").trim().take(32),
                            title = nodeTitle.take(100),
                            detail = obj.optString("detail").trim().take(400),
                            level = obj.optLong("level", 0L).coerceIn(0L, 3L)
                        )
                    )
                }
            }
        }

        val cardsArr = json.optJSONArray("flashcards")
        val flashcards = mutableListOf<DraftFlashcard>()
        if (cardsArr != null) {
            for (i in 0 until minOf(cardsArr.length(), 12)) {
                val obj = cardsArr.optJSONObject(i) ?: continue
                val front = obj.optString("front").trim()
                val back = obj.optString("back").trim()
                if (front.isNotBlank() && back.isNotBlank()) {
                    flashcards.add(
                        DraftFlashcard(
                            front = front.take(580),
                            back = back.take(1900),
                            hint = obj.optString("hint").trim().take(380)
                        )
                    )
                }
            }
        }

        val quizzes = parseQuizArray(json.optJSONArray("quizQuestions"))

        val miscArr = json.optJSONArray("misconceptions")
        val misconceptions = mutableListOf<DraftMisconception>()
        if (miscArr != null) {
            for (i in 0 until minOf(miscArr.length(), 8)) {
                val obj = miscArr.optJSONObject(i) ?: continue
                val uq = obj.optString("userQuestion").trim()
                val trap = obj.optString("trapSummary").trim()
                val corr = obj.optString("correction").trim()
                if (uq.isNotBlank() && trap.isNotBlank() && corr.isNotBlank()) {
                    misconceptions.add(
                        DraftMisconception(
                            userQuestion = uq.take(780),
                            trapSummary = trap.take(780),
                            correction = corr.take(1450),
                            nextInquiry = obj.optString("nextInquiry").trim().take(780)
                        )
                    )
                }
            }
        }

        val conceptsArr = json.optJSONArray("keyConcepts")
        val keyConcepts = mutableListOf<KeyConceptItem>()
        if (conceptsArr != null) {
            for (i in 0 until minOf(conceptsArr.length(), 12)) {
                val obj = conceptsArr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                val definition = obj.optString("definition").trim()
                if (name.isNotBlank() && definition.isNotBlank()) {
                    val rawImportance = obj.optString("importance").trim()
                    val importance = if (rawImportance in listOf("核心", "进阶", "边界")) rawImportance else "核心"
                    keyConcepts.add(
                        KeyConceptItem(
                            name = name.take(80),
                            definition = definition.take(500),
                            importance = importance,
                            analogy = obj.optString("analogy").trim().take(400)
                        )
                    )
                }
            }
        }

        val rubricsArr = json.optJSONArray("feynmanRubrics")
        val feynmanRubrics = mutableListOf<FeynmanCheckCriterion>()
        if (rubricsArr != null) {
            for (i in 0 until minOf(rubricsArr.length(), 8)) {
                val obj = rubricsArr.optJSONObject(i) ?: continue
                val conceptName = obj.optString("conceptName").trim()
                val mustCover = obj.optJSONArray("mustCoverPoints").toStringList(max = 6)
                val passing = obj.optString("passingChecklist").trim()
                if (conceptName.isNotBlank() && (mustCover.isNotEmpty() || passing.isNotBlank())) {
                    feynmanRubrics.add(
                        FeynmanCheckCriterion(
                            conceptName = conceptName.take(100),
                            mustCoverPoints = mustCover,
                            jargonAvoidanceHint = obj.optString("jargonAvoidanceHint").trim().take(350),
                            passingChecklist = passing.ifBlank { "能用通俗语言讲清核心因果与适用边界" }.take(400)
                        )
                    )
                }
            }
        }

        return DistillationResult(
            title = title,
            topic = topic,
            summary = summary,
            tags = tags,
            keyConcepts = keyConcepts,
            feynmanRubrics = feynmanRubrics,
            noteSections = noteSections,
            mindNodes = mindNodes,
            followUpTrail = followUpTrail,
            flashcards = flashcards,
            quizQuestions = quizzes,
            misconceptions = misconceptions
        )
    }

    private fun parseQuizArray(arr: org.json.JSONArray?): List<DraftQuizQuestion> {
        if (arr == null) return emptyList()
        val list = mutableListOf<DraftQuizQuestion>()
        for (i in 0 until minOf(arr.length(), 8)) {
            val obj = arr.optJSONObject(i) ?: continue
            val question = obj.optString("question").trim()
            val options = obj.optJSONArray("options").toStringList(max = 6)
            val explanation = obj.optString("explanation").trim()
            if (question.isNotBlank() && options.size >= 2 && explanation.isNotBlank()) {
                val correct = obj.optInt("correctIndex", 0).coerceIn(0, options.lastIndex)
                list.add(
                    DraftQuizQuestion(
                        conceptTag = obj.optString("conceptTag").trim().ifBlank { "核心概念" }.take(75),
                        question = question.take(980),
                        options = options.map { it.take(300) },
                        correctIndex = correct,
                        explanation = explanation.take(1450)
                    )
                )
            }
        }
        return list
    }

    private fun org.json.JSONArray?.toStringList(max: Int): List<String> {
        if (this == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until minOf(length(), max)) {
            val v = optString(i).trim()
            if (v.isNotBlank()) out.add(v.take(300))
        }
        return out
    }
}
