package com.example.data.local

import com.example.data.model.ConversationSource
import com.example.data.model.DailyStudyLog
import com.example.data.model.DistillationResult
import com.example.data.model.DraftQuizQuestion
import com.example.data.model.FeynmanAttempt
import com.example.data.model.FeynmanCheckCriterion
import com.example.data.model.FeynmanEvaluationResult
import com.example.data.model.Flashcard
import com.example.data.model.KeyConceptItem
import com.example.data.model.MindNode
import com.example.data.model.MisconceptionItem
import com.example.data.model.NoteSection
import com.example.data.model.QuizQuestion
import com.example.data.model.QuizStatus
import com.example.data.model.StudySession
import com.example.data.repository.LearningRepositoryContract
import com.example.domain.ReviewRating
import com.example.domain.Sm2Scheduler
import com.google.firebase.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Room-backed local storage implementation of [LearningRepositoryContract].
 * Enables full offline-ready, login-free usage of MoWu on-device without touching Firestore.
 */
class LocalRoomLearningRepository(
    private val dao: MoWuLocalDao
) : LearningRepositoryContract {

    override fun observeSessions(userId: String): Flow<List<StudySession>> =
        dao.observeSessions().map { list -> list.map { it.toDomain() } }

    override fun observeFlashcards(userId: String): Flow<List<Flashcard>> =
        dao.observeFlashcards().map { list -> list.map { it.toDomain() } }

    override fun observeQuizQuestions(userId: String): Flow<List<QuizQuestion>> =
        dao.observeQuizQuestions().map { list -> list.map { it.toDomain() } }

    override fun observeMisconceptions(userId: String): Flow<List<MisconceptionItem>> =
        dao.observeMisconceptions().map { list -> list.map { it.toDomain() } }

    override fun observeFeynmanAttempts(userId: String): Flow<List<FeynmanAttempt>> =
        dao.observeFeynmanAttempts().map { list -> list.map { it.toDomain() } }

    override fun observeDailyLogs(userId: String): Flow<List<DailyStudyLog>> =
        dao.observeDailyLogs().map { list -> list.map { it.toDomain() } }

    override suspend fun saveDistilledSession(
        userId: String,
        source: ConversationSource,
        rawTranscript: String,
        result: DistillationResult
    ): Result<String> {
        return try {
            val now = System.currentTimeMillis()
            val sessionId = UUID.randomUUID().toString()
            val safeTitle = result.title.trim().ifBlank { "AI 对话研习笔记" }.take(160)
            val safeTopic = result.topic.trim().ifBlank { "综合研习" }.take(80)
            val safeSummary = result.summary.trim().ifBlank { "已提炼核心要点与复习卡片。" }.take(1200)
            val safeTags = result.tags.map { it.trim().take(40) }.filter { it.isNotBlank() }.take(10)

            val sessionEntity = LocalStudySessionEntity(
                id = sessionId,
                userId = userId,
                title = safeTitle,
                source = source.name,
                topic = safeTopic,
                summary = safeSummary,
                tagsJson = encodeStringList(safeTags),
                keyConceptsJson = encodeKeyConcepts(result.keyConcepts.take(15)),
                feynmanRubricsJson = encodeRubrics(result.feynmanRubrics.take(10)),
                noteSectionsJson = encodeNoteSections(result.noteSections.take(20)),
                mindNodesJson = encodeMindNodes(result.mindNodes.take(40)),
                followUpTrail = result.followUpTrail.trim().take(4000),
                rawExcerpt = rawTranscript.trim().take(14_000),
                cardCount = result.flashcards.size.toLong().coerceIn(0L, 200L),
                quizCount = result.quizQuestions.size.toLong().coerceIn(0L, 200L),
                misconceptionCount = result.misconceptions.size.toLong().coerceIn(0L, 200L),
                createdAtMillis = now,
                updatedAtMillis = now
            )
            dao.insertSession(sessionEntity)

            val cardEntities = result.flashcards.map { draft ->
                LocalFlashcardEntity(
                    id = UUID.randomUUID().toString(),
                    userId = userId,
                    sessionId = sessionId,
                    sessionTitle = safeTitle,
                    topic = safeTopic,
                    front = draft.front.trim().ifBlank { "核心概念回顾" }.take(600),
                    back = draft.back.trim().ifBlank { safeSummary }.take(2000),
                    hint = draft.hint.trim().take(400),
                    easeFactor = 2.5,
                    intervalDays = 0L,
                    repetitions = 0L,
                    nextReviewAtMillis = now,
                    lastReviewedAtMillis = null,
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            }
            if (cardEntities.isNotEmpty()) dao.insertFlashcards(cardEntities)

            val quizEntities = result.quizQuestions.mapNotNull { draft ->
                val validOptions = draft.options.map { it.trim().take(300) }.filter { it.isNotBlank() }.take(6)
                if (validOptions.size < 2) return@mapNotNull null
                LocalQuizQuestionEntity(
                    id = UUID.randomUUID().toString(),
                    userId = userId,
                    sessionId = sessionId,
                    sessionTitle = safeTitle,
                    conceptTag = draft.conceptTag.trim().ifBlank { safeTopic }.take(80),
                    question = draft.question.trim().ifBlank { "请选择最准确的说法" }.take(1000),
                    optionsJson = encodeStringList(validOptions),
                    correctIndex = draft.correctIndex.toLong().coerceIn(0L, (validOptions.size - 1).toLong()),
                    explanation = draft.explanation.trim().ifBlank { safeSummary }.take(1500),
                    status = QuizStatus.UNANSWERED.name,
                    lastSelectedIndex = -1L,
                    attemptCount = 0L,
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            }
            if (quizEntities.isNotEmpty()) dao.insertQuizQuestions(quizEntities)

            val misconceptionEntities = result.misconceptions.map { draft ->
                LocalMisconceptionEntity(
                    id = UUID.randomUUID().toString(),
                    userId = userId,
                    sessionId = sessionId,
                    sessionTitle = safeTitle,
                    userQuestion = draft.userQuestion.trim().ifBlank { "核心疑问" }.take(800),
                    trapSummary = draft.trapSummary.trim().ifBlank { "易混认知点" }.take(800),
                    correction = draft.correction.trim().ifBlank { safeSummary }.take(1500),
                    nextInquiry = draft.nextInquiry.trim().take(800),
                    resolved = false,
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            }
            if (misconceptionEntities.isNotEmpty()) dao.insertMisconceptions(misconceptionEntities)

            recordDailyActivity(userId, reviewDelta = 0L, quizDelta = 0L, feynmanDelta = 0L, extraActivity = 1L)
            Result.success(sessionId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun reviewFlashcard(
        userId: String,
        card: Flashcard,
        rating: ReviewRating
    ): Result<Unit> {
        return try {
            require(card.id.isNotBlank()) { "卡片 ID 不能为空" }
            val next = Sm2Scheduler.calculateNext(card, rating)
            dao.updateFlashcardSchedule(
                cardId = card.id,
                easeFactor = next.easeFactor,
                intervalDays = next.intervalDays,
                repetitions = next.repetitions,
                nextReviewAtMillis = next.nextReviewAtMillis,
                nowMillis = System.currentTimeMillis()
            )
            recordDailyActivity(userId, reviewDelta = 1L, quizDelta = 0L, feynmanDelta = 0L)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun createFlashcard(
        userId: String,
        session: StudySession,
        front: String,
        back: String,
        hint: String
    ): Result<Unit> {
        return try {
            val cleanFront = front.trim().take(600)
            val cleanBack = back.trim().take(2000)
            require(cleanFront.isNotBlank() && cleanBack.isNotBlank()) { "问题和答案均不能为空" }
            val now = System.currentTimeMillis()
            dao.insertFlashcard(
                LocalFlashcardEntity(
                    id = UUID.randomUUID().toString(),
                    userId = userId,
                    sessionId = session.id,
                    sessionTitle = session.title.ifBlank { "研习笔记" }.take(160),
                    topic = session.topic.ifBlank { "综合研习" }.take(80),
                    front = cleanFront,
                    back = cleanBack,
                    hint = hint.trim().take(400),
                    easeFactor = 2.5,
                    intervalDays = 0L,
                    repetitions = 0L,
                    nextReviewAtMillis = now,
                    lastReviewedAtMillis = null,
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
            dao.updateSessionCardCount(
                sessionId = session.id,
                cardCount = (session.cardCount + 1L).coerceAtMost(200L),
                nowMillis = now
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun updateFlashcardContent(
        userId: String,
        cardId: String,
        front: String,
        back: String,
        hint: String
    ): Result<Unit> {
        return try {
            require(cardId.isNotBlank()) { "卡片 ID 不能为空" }
            val cleanFront = front.trim().take(600)
            val cleanBack = back.trim().take(2000)
            require(cleanFront.isNotBlank() && cleanBack.isNotBlank()) { "问题和答案均不能为空" }
            dao.updateFlashcardContent(
                cardId = cardId,
                front = cleanFront,
                back = cleanBack,
                hint = hint.trim().take(400),
                nowMillis = System.currentTimeMillis()
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteFlashcard(userId: String, cardId: String): Result<Unit> {
        return try {
            require(cardId.isNotBlank()) { "卡片 ID 不能为空" }
            dao.deleteFlashcard(cardId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun submitQuizAnswer(
        userId: String,
        question: QuizQuestion,
        selectedIndex: Int
    ): Result<Boolean> {
        return try {
            require(question.id.isNotBlank()) { "题目 ID 不能为空" }
            require(selectedIndex in question.options.indices) { "选项索引无效" }
            val isCorrect = selectedIndex.toLong() == question.correctIndex
            val nextStatus = if (isCorrect) QuizStatus.CORRECT.name else QuizStatus.INCORRECT.name
            dao.updateQuizAnswer(
                questionId = question.id,
                status = nextStatus,
                lastSelectedIndex = selectedIndex.toLong(),
                attemptCount = (question.attemptCount + 1L).coerceAtMost(10000L),
                nowMillis = System.currentTimeMillis()
            )
            recordDailyActivity(userId, reviewDelta = 0L, quizDelta = 1L, feynmanDelta = 0L)
            Result.success(isCorrect)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun addBonusQuizQuestions(
        userId: String,
        session: StudySession,
        drafts: List<DraftQuizQuestion>
    ): Result<Int> {
        return try {
            val now = System.currentTimeMillis()
            val entities = drafts.mapNotNull { draft ->
                val validOptions = draft.options.map { it.trim().take(300) }.filter { it.isNotBlank() }.take(6)
                if (validOptions.size < 2) return@mapNotNull null
                LocalQuizQuestionEntity(
                    id = UUID.randomUUID().toString(),
                    userId = userId,
                    sessionId = session.id,
                    sessionTitle = session.title.ifBlank { "研习笔记" }.take(160),
                    conceptTag = draft.conceptTag.trim().ifBlank { session.topic.ifBlank { "核心概念" } }.take(80),
                    question = draft.question.trim().take(1000),
                    optionsJson = encodeStringList(validOptions),
                    correctIndex = draft.correctIndex.toLong().coerceIn(0L, (validOptions.size - 1).toLong()),
                    explanation = draft.explanation.trim().take(1500),
                    status = QuizStatus.UNANSWERED.name,
                    lastSelectedIndex = -1L,
                    attemptCount = 0L,
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            }
            if (entities.isNotEmpty()) {
                dao.insertQuizQuestions(entities)
                dao.updateSessionQuizCount(
                    sessionId = session.id,
                    quizCount = (session.quizCount + entities.size.toLong()).coerceAtMost(200L),
                    nowMillis = now
                )
            }
            Result.success(entities.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun toggleMisconceptionResolved(
        userId: String,
        item: MisconceptionItem
    ): Result<Unit> {
        return try {
            require(item.id.isNotBlank()) { "误区记录 ID 不能为空" }
            dao.updateMisconceptionResolved(item.id, !item.resolved, System.currentTimeMillis())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun saveFeynmanAttempt(
        userId: String,
        sessionId: String,
        conceptTitle: String,
        userExplanation: String,
        evaluation: FeynmanEvaluationResult
    ): Result<Unit> {
        return try {
            val cleanConcept = conceptTitle.trim().take(160)
            val cleanExplanation = userExplanation.trim().take(4000)
            require(cleanConcept.isNotBlank() && cleanExplanation.isNotBlank()) {
                "概念名称与复述内容均不能为空"
            }
            val now = System.currentTimeMillis()
            dao.insertFeynmanAttempt(
                LocalFeynmanAttemptEntity(
                    id = UUID.randomUUID().toString(),
                    userId = userId,
                    sessionId = sessionId.trim().take(128),
                    conceptTitle = cleanConcept,
                    userExplanation = cleanExplanation,
                    score = evaluation.score.toLong().coerceIn(0L, 100L),
                    strengthsJson = encodeStringList(evaluation.strengths.map { it.trim().take(300) }.filter { it.isNotBlank() }.take(10)),
                    gapsJson = encodeStringList(evaluation.gaps.map { it.trim().take(300) }.filter { it.isNotBlank() }.take(10)),
                    refinedModelAnswer = evaluation.refinedModelAnswer.trim().ifBlank { "建议补充关键前提与通俗例证。" }.take(2000),
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
            recordDailyActivity(userId, reviewDelta = 0L, quizDelta = 0L, feynmanDelta = 1L)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun updateSessionNoteSections(
        userId: String,
        sessionId: String,
        sections: List<NoteSection>
    ): Result<Unit> {
        return try {
            require(sessionId.isNotBlank()) { "会话 ID 不能为空" }
            dao.updateSessionNoteSections(
                sessionId = sessionId,
                noteSectionsJson = encodeNoteSections(sections.take(20)),
                nowMillis = System.currentTimeMillis()
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun updateMisconceptionContent(
        userId: String,
        misconceptionId: String,
        trapSummary: String,
        correction: String,
        nextInquiry: String
    ): Result<Unit> {
        return try {
            require(misconceptionId.isNotBlank()) { "误区 ID 不能为空" }
            val cleanTrap = trapSummary.trim().take(800)
            val cleanCorrection = correction.trim().take(1500)
            require(cleanTrap.isNotBlank() && cleanCorrection.isNotBlank()) { "误区描述与纠偏均不能为空" }
            dao.updateMisconceptionContent(
                id = misconceptionId,
                trapSummary = cleanTrap,
                correction = cleanCorrection,
                nextInquiry = nextInquiry.trim().take(800),
                nowMillis = System.currentTimeMillis()
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteSessionCascade(
        userId: String,
        sessionId: String,
        relatedCardIds: List<String>,
        relatedQuizIds: List<String>,
        relatedMisconceptionIds: List<String>
    ): Result<Unit> {
        return try {
            require(sessionId.isNotBlank()) { "会话 ID 不能为空" }
            dao.deleteFlashcardsBySession(sessionId)
            dao.deleteQuizzesBySession(sessionId)
            dao.deleteMisconceptionsBySession(sessionId)
            dao.deleteSession(sessionId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun recordDailyActivity(
        userId: String,
        reviewDelta: Long,
        quizDelta: Long,
        feynmanDelta: Long,
        extraActivity: Long = 0L
    ) {
        val totalDelta = reviewDelta + quizDelta + feynmanDelta + extraActivity
        if (totalDelta <= 0L) return
        val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val now = System.currentTimeMillis()
        val existing = dao.getDailyLog(dateKey)
        val updated = if (existing != null) {
            existing.copy(
                activityCount = (existing.activityCount + totalDelta).coerceAtMost(10000L),
                reviewCount = (existing.reviewCount + reviewDelta).coerceAtMost(10000L),
                quizCount = (existing.quizCount + quizDelta).coerceAtMost(10000L),
                feynmanCount = (existing.feynmanCount + feynmanDelta).coerceAtMost(10000L),
                updatedAtMillis = now
            )
        } else {
            LocalDailyLogEntity(
                dateKey = dateKey,
                userId = userId,
                activityCount = totalDelta.coerceAtMost(10000L),
                reviewCount = reviewDelta.coerceAtMost(10000L),
                quizCount = quizDelta.coerceAtMost(10000L),
                feynmanCount = feynmanDelta.coerceAtMost(10000L),
                createdAtMillis = now,
                updatedAtMillis = now
            )
        }
        dao.upsertDailyLog(updated)
    }

    // --- Entity <-> Domain Mappers & Safe JSON Codecs ---

    private fun Long.toTimestamp(): Timestamp = Timestamp(Date(this))

    private fun LocalStudySessionEntity.toDomain(): StudySession = StudySession(
        id = id,
        userId = userId,
        title = title,
        source = source,
        topic = topic,
        summary = summary,
        tags = decodeStringList(tagsJson),
        keyConcepts = decodeKeyConcepts(keyConceptsJson),
        feynmanRubrics = decodeRubrics(feynmanRubricsJson),
        noteSections = decodeNoteSections(noteSectionsJson),
        mindNodes = decodeMindNodes(mindNodesJson),
        followUpTrail = followUpTrail,
        rawExcerpt = rawExcerpt,
        cardCount = cardCount,
        quizCount = quizCount,
        misconceptionCount = misconceptionCount,
        createdAt = createdAtMillis.toTimestamp(),
        updatedAt = updatedAtMillis.toTimestamp()
    )

    private fun LocalFlashcardEntity.toDomain(): Flashcard = Flashcard(
        id = id,
        userId = userId,
        sessionId = sessionId,
        sessionTitle = sessionTitle,
        topic = topic,
        front = front,
        back = back,
        hint = hint,
        easeFactor = easeFactor,
        intervalDays = intervalDays,
        repetitions = repetitions,
        nextReviewAtMillis = nextReviewAtMillis,
        lastReviewedAt = lastReviewedAtMillis?.toTimestamp(),
        createdAt = createdAtMillis.toTimestamp(),
        updatedAt = updatedAtMillis.toTimestamp()
    )

    private fun LocalQuizQuestionEntity.toDomain(): QuizQuestion = QuizQuestion(
        id = id,
        userId = userId,
        sessionId = sessionId,
        sessionTitle = sessionTitle,
        conceptTag = conceptTag,
        question = question,
        options = decodeStringList(optionsJson),
        correctIndex = correctIndex,
        explanation = explanation,
        status = status,
        lastSelectedIndex = lastSelectedIndex,
        attemptCount = attemptCount,
        createdAt = createdAtMillis.toTimestamp(),
        updatedAt = updatedAtMillis.toTimestamp()
    )

    private fun LocalMisconceptionEntity.toDomain(): MisconceptionItem = MisconceptionItem(
        id = id,
        userId = userId,
        sessionId = sessionId,
        sessionTitle = sessionTitle,
        userQuestion = userQuestion,
        trapSummary = trapSummary,
        correction = correction,
        nextInquiry = nextInquiry,
        resolved = resolved,
        createdAt = createdAtMillis.toTimestamp(),
        updatedAt = updatedAtMillis.toTimestamp()
    )

    private fun LocalFeynmanAttemptEntity.toDomain(): FeynmanAttempt = FeynmanAttempt(
        id = id,
        userId = userId,
        sessionId = sessionId,
        conceptTitle = conceptTitle,
        userExplanation = userExplanation,
        score = score,
        strengths = decodeStringList(strengthsJson),
        gaps = decodeStringList(gapsJson),
        refinedModelAnswer = refinedModelAnswer,
        createdAt = createdAtMillis.toTimestamp(),
        updatedAt = updatedAtMillis.toTimestamp()
    )

    private fun LocalDailyLogEntity.toDomain(): DailyStudyLog = DailyStudyLog(
        id = dateKey,
        userId = userId,
        dateKey = dateKey,
        activityCount = activityCount,
        reviewCount = reviewCount,
        quizCount = quizCount,
        feynmanCount = feynmanCount,
        createdAt = createdAtMillis.toTimestamp(),
        updatedAt = updatedAtMillis.toTimestamp()
    )

    private fun encodeStringList(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        return arr.toString()
    }

    private fun decodeStringList(json: String): List<String> = runCatching {
        val arr = JSONArray(json)
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val v = arr.optString(i)
                if (v.isNotBlank()) add(v)
            }
        }
    }.getOrDefault(emptyList())

    private fun encodeKeyConcepts(items: List<KeyConceptItem>): String {
        val arr = JSONArray()
        items.forEach { c ->
            arr.put(
                JSONObject().apply {
                    put("name", c.name.trim().take(80))
                    put("definition", c.definition.trim().take(500))
                    put("importance", c.importance.trim().ifBlank { "核心" }.take(20))
                    put("analogy", c.analogy.trim().take(400))
                }
            )
        }
        return arr.toString()
    }

    private fun decodeKeyConcepts(json: String): List<KeyConceptItem> = runCatching {
        val arr = JSONArray(json)
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    KeyConceptItem(
                        name = o.optString("name"),
                        definition = o.optString("definition"),
                        importance = o.optString("importance", "核心"),
                        analogy = o.optString("analogy")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun encodeRubrics(items: List<FeynmanCheckCriterion>): String {
        val arr = JSONArray()
        items.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("conceptName", r.conceptName.trim().take(100))
                    val pts = JSONArray()
                    r.mustCoverPoints.map { it.trim().take(240) }.filter { it.isNotBlank() }.take(6)
                        .forEach { pts.put(it) }
                    put("mustCoverPoints", pts)
                    put("jargonAvoidanceHint", r.jargonAvoidanceHint.trim().take(350))
                    put("passingChecklist", r.passingChecklist.trim().take(400))
                }
            )
        }
        return arr.toString()
    }

    private fun decodeRubrics(json: String): List<FeynmanCheckCriterion> = runCatching {
        val arr = JSONArray(json)
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val ptsArr = o.optJSONArray("mustCoverPoints")
                val pts = buildList {
                    if (ptsArr != null) {
                        for (j in 0 until ptsArr.length()) {
                            val p = ptsArr.optString(j)
                            if (p.isNotBlank()) add(p)
                        }
                    }
                }
                add(
                    FeynmanCheckCriterion(
                        conceptName = o.optString("conceptName"),
                        mustCoverPoints = pts,
                        jargonAvoidanceHint = o.optString("jargonAvoidanceHint"),
                        passingChecklist = o.optString("passingChecklist")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun encodeNoteSections(items: List<NoteSection>): String {
        val arr = JSONArray()
        items.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("heading", s.heading.trim().ifBlank { "笔记小节" }.take(150))
                    put("content", s.content.trim().take(2000))
                    put("keyTakeaway", s.keyTakeaway.trim().take(400))
                    put("codeOrFormula", s.codeOrFormula.trim().take(1500))
                    put("userAnnotation", s.userAnnotation.trim().take(1000))
                }
            )
        }
        return arr.toString()
    }

    private fun decodeNoteSections(json: String): List<NoteSection> = runCatching {
        val arr = JSONArray(json)
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    NoteSection(
                        heading = o.optString("heading"),
                        content = o.optString("content"),
                        keyTakeaway = o.optString("keyTakeaway"),
                        codeOrFormula = o.optString("codeOrFormula"),
                        userAnnotation = o.optString("userAnnotation")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun encodeMindNodes(items: List<MindNode>): String {
        val arr = JSONArray()
        items.forEach { n ->
            arr.put(
                JSONObject().apply {
                    put("nodeId", n.nodeId.trim().take(40))
                    put("parentId", n.parentId.trim().take(40))
                    put("title", n.title.trim().take(120))
                    put("detail", n.detail.trim().take(500))
                    put("level", n.level.coerceIn(0L, 4L))
                }
            )
        }
        return arr.toString()
    }

    private fun decodeMindNodes(json: String): List<MindNode> = runCatching {
        val arr = JSONArray(json)
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    MindNode(
                        nodeId = o.optString("nodeId"),
                        parentId = o.optString("parentId"),
                        title = o.optString("title"),
                        detail = o.optString("detail"),
                        level = o.optLong("level", 0L)
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}
