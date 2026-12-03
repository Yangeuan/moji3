package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ConversationSource(val label: String) {
    CHATGPT("ChatGPT"),
    DEEPSEEK("DeepSeek"),
    OTHER("通用对话");

    companion object {
        fun fromRaw(raw: String?): ConversationSource =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

enum class QuizStatus {
    UNANSWERED,
    CORRECT,
    INCORRECT;

    companion object {
        fun fromRaw(raw: String?): QuizStatus =
            entries.firstOrNull { it.name == raw } ?: UNANSWERED
    }
}

enum class DistillationTemplate(
    val label: String,
    val tagline: String,
    val promptDirectives: String
) {
    GENERAL(
        label = "通用研习",
        tagline = "均衡提炼概念、脉络与费曼标准",
        promptDirectives = "均衡覆盖核心原理、因果脉络、生活化类比与常见误区。"
    ),
    CODING(
        label = "编程与架构",
        tagline = "强化代码实现、边界坑点与系统权衡",
        promptDirectives = "重点提炼数据结构、核心代码片段或伪代码（放入 codeOrFormula）、时间/空间复杂度、并发或边界坑点以及架构方案权衡；知识卡片与测验题多出排查场景与设计取舍题。"
    ),
    EXAM(
        label = "考试与背诵",
        tagline = "强化高频考点、易混辨析与记忆口诀",
        promptDirectives = "重点提炼高频考点、易混淆概念对比、前提条件与记忆口诀；知识卡片尽量精炼短小便于高频抽背，测验题强化迷惑干扰项与考点辨析。"
    ),
    PAPER(
        label = "论文与深读",
        tagline = "强化研究动机、核心方法与实验局限",
        promptDirectives = "按「研究动机/问题定义 → 核心方法与创新点 → 实验结论与消融 → 局限性与后续方向」组织结构化笔记；关键概念侧重数学定义或核心假设，费曼标准检验能否讲清为何该方法优于基线。"
    );

    companion object {
        fun fromRaw(raw: String?): DistillationTemplate =
            entries.firstOrNull { it.name == raw } ?: GENERAL
    }
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class NoteSection(
    val heading: String = "",
    val content: String = "",
    val keyTakeaway: String = "",
    val codeOrFormula: String = "",
    val userAnnotation: String = ""
)

@Keep
@IgnoreExtraProperties
data class MindNode(
    val nodeId: String = "",
    val parentId: String = "",
    val title: String = "",
    val detail: String = "",
    val level: Long = 0L
)

@Keep
@IgnoreExtraProperties
data class KeyConceptItem(
    val name: String = "",
    val definition: String = "",
    val importance: String = "核心",
    val analogy: String = ""
)

@Keep
@IgnoreExtraProperties
data class FeynmanCheckCriterion(
    val conceptName: String = "",
    val mustCoverPoints: List<String> = emptyList(),
    val jargonAvoidanceHint: String = "",
    val passingChecklist: String = ""
)

@Keep
@IgnoreExtraProperties
data class StudySession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val source: String = ConversationSource.OTHER.name,
    val topic: String = "",
    val summary: String = "",
    val tags: List<String> = emptyList(),
    val keyConcepts: List<KeyConceptItem> = emptyList(),
    val feynmanRubrics: List<FeynmanCheckCriterion> = emptyList(),
    val noteSections: List<NoteSection> = emptyList(),
    val mindNodes: List<MindNode> = emptyList(),
    val followUpTrail: String = "",
    val rawExcerpt: String = "",
    val cardCount: Long = 0L,
    val quizCount: Long = 0L,
    val misconceptionCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val sourceEnum: ConversationSource
        get() = ConversationSource.fromRaw(source)
}

@Keep
@IgnoreExtraProperties
data class Flashcard(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sessionId: String = "",
    val sessionTitle: String = "",
    val topic: String = "",
    val front: String = "",
    val back: String = "",
    val hint: String = "",
    val easeFactor: Double = 2.5,
    val intervalDays: Long = 0L,
    val repetitions: Long = 0L,
    val nextReviewAtMillis: Long = 0L,
    @ServerTimestamp val lastReviewedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class QuizQuestion(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sessionId: String = "",
    val sessionTitle: String = "",
    val conceptTag: String = "",
    val question: String = "",
    val options: List<String> = emptyList(),
    val correctIndex: Long = 0L,
    val explanation: String = "",
    val status: String = QuizStatus.UNANSWERED.name,
    val lastSelectedIndex: Long = -1L,
    val attemptCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val statusEnum: QuizStatus
        get() = QuizStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class MisconceptionItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sessionId: String = "",
    val sessionTitle: String = "",
    val userQuestion: String = "",
    val trapSummary: String = "",
    val correction: String = "",
    val nextInquiry: String = "",
    val resolved: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FeynmanAttempt(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sessionId: String = "",
    val conceptTitle: String = "",
    val userExplanation: String = "",
    val score: Long = 0L,
    val strengths: List<String> = emptyList(),
    val gaps: List<String> = emptyList(),
    val refinedModelAnswer: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

// Domain DTOs for AI Distillation & Import Parsing
data class ParsedConversation(
    val title: String,
    val source: ConversationSource,
    val transcript: String,
    val turnCount: Int
)

data class DraftFlashcard(
    val front: String,
    val back: String,
    val hint: String
)

data class DraftQuizQuestion(
    val conceptTag: String,
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String
)

data class DraftMisconception(
    val userQuestion: String,
    val trapSummary: String,
    val correction: String,
    val nextInquiry: String
)

data class DistillationResult(
    val title: String,
    val topic: String,
    val summary: String,
    val tags: List<String>,
    val keyConcepts: List<KeyConceptItem> = emptyList(),
    val feynmanRubrics: List<FeynmanCheckCriterion> = emptyList(),
    val noteSections: List<NoteSection>,
    val mindNodes: List<MindNode>,
    val followUpTrail: String,
    val flashcards: List<DraftFlashcard>,
    val quizQuestions: List<DraftQuizQuestion>,
    val misconceptions: List<DraftMisconception>
)

data class FeynmanEvaluationResult(
    val score: Int,
    val strengths: List<String>,
    val gaps: List<String>,
    val refinedModelAnswer: String
)

@Keep
@IgnoreExtraProperties
data class DailyStudyLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val dateKey: String = "",
    val activityCount: Long = 0L,
    val reviewCount: Long = 0L,
    val quizCount: Long = 0L,
    val feynmanCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class SocraticMessage(
    val role: String, // "user" or "model"
    val text: String
)

data class TopicHubSummary(
    val topic: String,
    val sessions: List<StudySession>,
    val totalCards: Int,
    val masteredCards: Int,
    val unresolvedTraps: Int,
    val topTags: List<String>
)

