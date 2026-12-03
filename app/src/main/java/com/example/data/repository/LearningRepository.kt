package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.ConversationSource
import com.example.data.model.DailyStudyLog
import com.example.data.model.DistillationResult
import com.example.data.model.DraftQuizQuestion
import com.example.data.model.FeynmanAttempt
import com.example.data.model.FeynmanEvaluationResult
import com.example.data.model.Flashcard
import com.example.data.model.MisconceptionItem
import com.example.data.model.NoteSection
import com.example.data.model.QuizQuestion
import com.example.data.model.QuizStatus
import com.example.data.model.StudySession
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.domain.ReviewRating
import com.example.domain.Sm2Scheduler
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class LearningRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : LearningRepositoryContract {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireAuthorizedUserId(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("请先使用 Google 账号登录再同步云端数据。")
        check(uid == expectedUserId) { "当前登录账号已切换，操作已取消。" }
        return uid
    }

    private fun userRoot(uid: String) = db.collection("users").document(uid)

    override fun observeSessions(userId: String): Flow<List<StudySession>> = observeSubcollection(
        userId = userId,
        collection = "studySessions",
        clazz = StudySession::class.java
    ).map { list ->
        list.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
    }

    override fun observeFlashcards(userId: String): Flow<List<Flashcard>> = observeSubcollection(
        userId = userId,
        collection = "flashcards",
        clazz = Flashcard::class.java
    ).map { list ->
        list.sortedBy { it.nextReviewAtMillis }
    }

    override fun observeQuizQuestions(userId: String): Flow<List<QuizQuestion>> = observeSubcollection(
        userId = userId,
        collection = "quizQuestions",
        clazz = QuizQuestion::class.java
    ).map { list ->
        list.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
    }

    override fun observeMisconceptions(userId: String): Flow<List<MisconceptionItem>> = observeSubcollection(
        userId = userId,
        collection = "misconceptions",
        clazz = MisconceptionItem::class.java
    ).map { list ->
        list.sortedWith(
            compareBy<MisconceptionItem> { it.resolved }
                .thenByDescending { it.createdAt ?: Timestamp(0, 0) }
        )
    }

    override fun observeFeynmanAttempts(userId: String): Flow<List<FeynmanAttempt>> = observeSubcollection(
        userId = userId,
        collection = "feynmanAttempts",
        clazz = FeynmanAttempt::class.java
    ).map { list ->
        list.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
    }

    override fun observeDailyLogs(userId: String): Flow<List<DailyStudyLog>> = observeSubcollection(
        userId = userId,
        collection = "dailyLogs",
        clazz = DailyStudyLog::class.java
    ).map { list ->
        list.sortedByDescending { it.dateKey }
    }

    private fun <T> observeSubcollection(
        userId: String,
        collection: String,
        clazz: Class<T>
    ): Flow<List<T>> = flow {
        val path = "users/$userId/$collection"
        emitAll(
            userRoot(userId).collection(collection)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(clazz, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override suspend fun saveDistilledSession(
        userId: String,
        source: ConversationSource,
        rawTranscript: String,
        result: DistillationResult
    ): Result<String> {
        val basePath = "users/$userId/studySessions"
        return try {
            val uid = requireAuthorizedUserId(userId)
            val root = userRoot(uid)
            val sessionRef = root.collection("studySessions").document()
            val sessionId = sessionRef.id

            val safeTitle = result.title.trim().ifBlank { "AI 对话研习笔记" }.take(160)
            val safeTopic = result.topic.trim().ifBlank { "综合研习" }.take(80)
            val safeSummary = result.summary.trim().ifBlank { "已提炼核心要点与复习卡片。" }.take(1200)
            val safeTags = result.tags.map { it.trim().take(40) }.filter { it.isNotBlank() }.take(10)
            val safeSections = result.noteSections.take(20).map { sec ->
                mapOf(
                    "heading" to sec.heading.trim().take(150),
                    "content" to sec.content.trim().take(2000),
                    "keyTakeaway" to sec.keyTakeaway.trim().take(400),
                    "codeOrFormula" to sec.codeOrFormula.trim().take(1500),
                    "userAnnotation" to sec.userAnnotation.trim().take(1000)
                )
            }
            val safeMindNodes = result.mindNodes.take(40).map { node ->
                mapOf(
                    "nodeId" to node.nodeId.trim().take(40),
                    "parentId" to node.parentId.trim().take(40),
                    "title" to node.title.trim().take(120),
                    "detail" to node.detail.trim().take(500),
                    "level" to node.level.coerceIn(0L, 4L)
                )
            }

            val safeKeyConcepts = result.keyConcepts.take(15).map { concept ->
                mapOf(
                    "name" to concept.name.trim().take(80),
                    "definition" to concept.definition.trim().take(500),
                    "importance" to concept.importance.trim().ifBlank { "核心" }.take(20),
                    "analogy" to concept.analogy.trim().take(400)
                )
            }
            val safeRubrics = result.feynmanRubrics.take(10).map { rubric ->
                mapOf(
                    "conceptName" to rubric.conceptName.trim().take(100),
                    "mustCoverPoints" to rubric.mustCoverPoints.map { it.trim().take(240) }.filter { it.isNotBlank() }.take(6),
                    "jargonAvoidanceHint" to rubric.jargonAvoidanceHint.trim().take(350),
                    "passingChecklist" to rubric.passingChecklist.trim().take(400)
                )
            }

            val batch = db.batch()
            val sessionPayload = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "source" to source.name,
                "topic" to safeTopic,
                "summary" to safeSummary,
                "tags" to safeTags,
                "keyConcepts" to safeKeyConcepts,
                "feynmanRubrics" to safeRubrics,
                "noteSections" to safeSections,
                "mindNodes" to safeMindNodes,
                "followUpTrail" to result.followUpTrail.trim().take(4000),
                "rawExcerpt" to rawTranscript.trim().take(14_000),
                "cardCount" to result.flashcards.size.toLong().coerceIn(0L, 200L),
                "quizCount" to result.quizQuestions.size.toLong().coerceIn(0L, 200L),
                "misconceptionCount" to result.misconceptions.size.toLong().coerceIn(0L, 200L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            batch.set(sessionRef, sessionPayload)

            val nowMillis = System.currentTimeMillis()
            result.flashcards.forEach { draft ->
                val cardRef = root.collection("flashcards").document()
                val cardPayload = mapOf(
                    "userId" to uid,
                    "sessionId" to sessionId,
                    "sessionTitle" to safeTitle,
                    "topic" to safeTopic,
                    "front" to draft.front.trim().ifBlank { "核心概念回顾" }.take(600),
                    "back" to draft.back.trim().ifBlank { safeSummary }.take(2000),
                    "hint" to draft.hint.trim().take(400),
                    "easeFactor" to 2.5,
                    "intervalDays" to 0L,
                    "repetitions" to 0L,
                    "nextReviewAtMillis" to nowMillis,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(cardRef, cardPayload)
            }

            result.quizQuestions.forEach { draft ->
                val validOptions = draft.options.map { it.trim().take(300) }.filter { it.isNotBlank() }.take(6)
                if (validOptions.size >= 2) {
                    val quizRef = root.collection("quizQuestions").document()
                    val quizPayload = mapOf(
                        "userId" to uid,
                        "sessionId" to sessionId,
                        "sessionTitle" to safeTitle,
                        "conceptTag" to draft.conceptTag.trim().ifBlank { safeTopic }.take(80),
                        "question" to draft.question.trim().ifBlank { "请选择最准确的说法" }.take(1000),
                        "options" to validOptions,
                        "correctIndex" to draft.correctIndex.toLong().coerceIn(0L, (validOptions.size - 1).toLong()),
                        "explanation" to draft.explanation.trim().ifBlank { safeSummary }.take(1500),
                        "status" to QuizStatus.UNANSWERED.name,
                        "lastSelectedIndex" to -1L,
                        "attemptCount" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    batch.set(quizRef, quizPayload)
                }
            }

            result.misconceptions.forEach { draft ->
                val miscRef = root.collection("misconceptions").document()
                val miscPayload = mapOf(
                    "userId" to uid,
                    "sessionId" to sessionId,
                    "sessionTitle" to safeTitle,
                    "userQuestion" to draft.userQuestion.trim().ifBlank { "核心疑问" }.take(800),
                    "trapSummary" to draft.trapSummary.trim().ifBlank { "易混认知点" }.take(800),
                    "correction" to draft.correction.trim().ifBlank { safeSummary }.take(1500),
                    "nextInquiry" to draft.nextInquiry.trim().take(800),
                    "resolved" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(miscRef, miscPayload)
            }

            batch.commit().await()
            recordDailyActivity(uid, reviewDelta = 0L, quizDelta = 0L, feynmanDelta = 0L, extraActivity = 1L)
            Result.success(sessionId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, basePath)
            Result.failure(e)
        }
    }

    override suspend fun reviewFlashcard(
        userId: String,
        card: Flashcard,
        rating: ReviewRating
    ): Result<Unit> {
        val path = "users/$userId/flashcards/${card.id}"
        return try {
            val uid = requireAuthorizedUserId(userId)
            require(card.id.isNotBlank()) { "卡片 ID 不能为空" }
            val next = Sm2Scheduler.calculateNext(card, rating)
            userRoot(uid).collection("flashcards").document(card.id)
                .update(
                    mapOf(
                        "easeFactor" to next.easeFactor,
                        "intervalDays" to next.intervalDays,
                        "repetitions" to next.repetitions,
                        "nextReviewAtMillis" to next.nextReviewAtMillis,
                        "lastReviewedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            recordDailyActivity(uid, reviewDelta = 1L, quizDelta = 0L, feynmanDelta = 0L)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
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
        val path = "users/$userId/flashcards"
        return try {
            val uid = requireAuthorizedUserId(userId)
            val cleanFront = front.trim().take(600)
            val cleanBack = back.trim().take(2000)
            require(cleanFront.isNotBlank() && cleanBack.isNotBlank()) { "问题和答案均不能为空" }

            val root = userRoot(uid)
            val batch = db.batch()
            val cardRef = root.collection("flashcards").document()
            batch.set(
                cardRef,
                mapOf(
                    "userId" to uid,
                    "sessionId" to session.id,
                    "sessionTitle" to session.title.ifBlank { "研习笔记" }.take(160),
                    "topic" to session.topic.ifBlank { "综合研习" }.take(80),
                    "front" to cleanFront,
                    "back" to cleanBack,
                    "hint" to hint.trim().take(400),
                    "easeFactor" to 2.5,
                    "intervalDays" to 0L,
                    "repetitions" to 0L,
                    "nextReviewAtMillis" to System.currentTimeMillis(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                root.collection("studySessions").document(session.id),
                mapOf(
                    "cardCount" to (session.cardCount + 1L).coerceAtMost(200L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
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
        val path = "users/$userId/flashcards/$cardId"
        return try {
            val uid = requireAuthorizedUserId(userId)
            require(cardId.isNotBlank()) { "卡片 ID 不能为空" }
            val cleanFront = front.trim().take(600)
            val cleanBack = back.trim().take(2000)
            require(cleanFront.isNotBlank() && cleanBack.isNotBlank()) { "问题和答案均不能为空" }
            userRoot(uid).collection("flashcards").document(cardId)
                .update(
                    mapOf(
                        "front" to cleanFront,
                        "back" to cleanBack,
                        "hint" to hint.trim().take(400),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteFlashcard(userId: String, cardId: String): Result<Unit> {
        val path = "users/$userId/flashcards/$cardId"
        return try {
            val uid = requireAuthorizedUserId(userId)
            require(cardId.isNotBlank()) { "卡片 ID 不能为空" }
            userRoot(uid).collection("flashcards").document(cardId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    override suspend fun submitQuizAnswer(
        userId: String,
        question: QuizQuestion,
        selectedIndex: Int
    ): Result<Boolean> {
        val path = "users/$userId/quizQuestions/${question.id}"
        return try {
            val uid = requireAuthorizedUserId(userId)
            require(question.id.isNotBlank()) { "题目 ID 不能为空" }
            require(selectedIndex in question.options.indices) { "选项索引无效" }
            val isCorrect = selectedIndex.toLong() == question.correctIndex
            val nextStatus = if (isCorrect) QuizStatus.CORRECT.name else QuizStatus.INCORRECT.name
            userRoot(uid).collection("quizQuestions").document(question.id)
                .update(
                    mapOf(
                        "status" to nextStatus,
                        "lastSelectedIndex" to selectedIndex.toLong(),
                        "attemptCount" to (question.attemptCount + 1L).coerceAtMost(10000L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            recordDailyActivity(uid, reviewDelta = 0L, quizDelta = 1L, feynmanDelta = 0L)
            Result.success(isCorrect)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun addBonusQuizQuestions(
        userId: String,
        session: StudySession,
        drafts: List<DraftQuizQuestion>
    ): Result<Int> {
        val path = "users/$userId/quizQuestions"
        return try {
            val uid = requireAuthorizedUserId(userId)
            val root = userRoot(uid)
            val batch = db.batch()
            var added = 0
            drafts.forEach { draft ->
                val validOptions = draft.options.map { it.trim().take(300) }.filter { it.isNotBlank() }.take(6)
                if (validOptions.size >= 2) {
                    val ref = root.collection("quizQuestions").document()
                    batch.set(
                        ref,
                        mapOf(
                            "userId" to uid,
                            "sessionId" to session.id,
                            "sessionTitle" to session.title.ifBlank { "研习笔记" }.take(160),
                            "conceptTag" to draft.conceptTag.trim().ifBlank { session.topic.ifBlank { "核心概念" } }.take(80),
                            "question" to draft.question.trim().take(1000),
                            "options" to validOptions,
                            "correctIndex" to draft.correctIndex.toLong().coerceIn(0L, (validOptions.size - 1).toLong()),
                            "explanation" to draft.explanation.trim().take(1500),
                            "status" to QuizStatus.UNANSWERED.name,
                            "lastSelectedIndex" to -1L,
                            "attemptCount" to 0L,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    added++
                }
            }
            if (added > 0) {
                batch.update(
                    root.collection("studySessions").document(session.id),
                    mapOf(
                        "quizCount" to (session.quizCount + added.toLong()).coerceAtMost(200L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.commit().await()
            }
            Result.success(added)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun toggleMisconceptionResolved(
        userId: String,
        item: MisconceptionItem
    ): Result<Unit> {
        val path = "users/$userId/misconceptions/${item.id}"
        return try {
            val uid = requireAuthorizedUserId(userId)
            require(item.id.isNotBlank()) { "误区记录 ID 不能为空" }
            userRoot(uid).collection("misconceptions").document(item.id)
                .update(
                    mapOf(
                        "resolved" to !item.resolved,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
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
        val path = "users/$userId/feynmanAttempts"
        return try {
            val uid = requireAuthorizedUserId(userId)
            val cleanConcept = conceptTitle.trim().take(160)
            val cleanExplanation = userExplanation.trim().take(4000)
            require(cleanConcept.isNotBlank() && cleanExplanation.isNotBlank()) {
                "概念名称与复述内容均不能为空"
            }
            val safeSessionId = sessionId.trim().take(128)
            val ref = userRoot(uid).collection("feynmanAttempts").document()
            ref.set(
                mapOf(
                    "userId" to uid,
                    "sessionId" to safeSessionId,
                    "conceptTitle" to cleanConcept,
                    "userExplanation" to cleanExplanation,
                    "score" to evaluation.score.toLong().coerceIn(0L, 100L),
                    "strengths" to evaluation.strengths.map { it.trim().take(300) }.filter { it.isNotBlank() }.take(10),
                    "gaps" to evaluation.gaps.map { it.trim().take(300) }.filter { it.isNotBlank() }.take(10),
                    "refinedModelAnswer" to evaluation.refinedModelAnswer.trim().ifBlank { "建议补充关键前提与通俗例证。" }.take(2000),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            recordDailyActivity(uid, reviewDelta = 0L, quizDelta = 0L, feynmanDelta = 1L)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun updateSessionNoteSections(
        userId: String,
        sessionId: String,
        sections: List<NoteSection>
    ): Result<Unit> {
        val path = "users/$userId/studySessions/$sessionId"
        return try {
            val uid = requireAuthorizedUserId(userId)
            require(sessionId.isNotBlank()) { "会话 ID 不能为空" }
            val safeSections = sections.take(20).map { sec ->
                mapOf(
                    "heading" to sec.heading.trim().ifBlank { "笔记小节" }.take(150),
                    "content" to sec.content.trim().ifBlank { "（空）" }.take(2000),
                    "keyTakeaway" to sec.keyTakeaway.trim().take(400),
                    "codeOrFormula" to sec.codeOrFormula.trim().take(1500),
                    "userAnnotation" to sec.userAnnotation.trim().take(1000)
                )
            }
            userRoot(uid).collection("studySessions").document(sessionId)
                .update(
                    mapOf(
                        "noteSections" to safeSections,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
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
        val path = "users/$userId/misconceptions/$misconceptionId"
        return try {
            val uid = requireAuthorizedUserId(userId)
            require(misconceptionId.isNotBlank()) { "误区 ID 不能为空" }
            val cleanTrap = trapSummary.trim().take(800)
            val cleanCorrection = correction.trim().take(1500)
            require(cleanTrap.isNotBlank() && cleanCorrection.isNotBlank()) { "误区描述与纠偏均不能为空" }
            userRoot(uid).collection("misconceptions").document(misconceptionId)
                .update(
                    mapOf(
                        "trapSummary" to cleanTrap,
                        "correction" to cleanCorrection,
                        "nextInquiry" to nextInquiry.trim().take(800),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private suspend fun recordDailyActivity(
        uid: String,
        reviewDelta: Long,
        quizDelta: Long,
        feynmanDelta: Long,
        extraActivity: Long = 0L
    ) {
        val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val docRef = userRoot(uid).collection("dailyLogs").document(dateKey)
        val totalDelta = reviewDelta + quizDelta + feynmanDelta + extraActivity
        if (totalDelta <= 0L) return
        try {
            db.runTransaction { txn ->
                val snap = txn.get(docRef)
                if (snap.exists()) {
                    val curActivity = (snap.getLong("activityCount") ?: 0L)
                    val curReview = (snap.getLong("reviewCount") ?: 0L)
                    val curQuiz = (snap.getLong("quizCount") ?: 0L)
                    val curFeynman = (snap.getLong("feynmanCount") ?: 0L)
                    txn.update(
                        docRef,
                        mapOf(
                            "activityCount" to (curActivity + totalDelta).coerceAtMost(10000L),
                            "reviewCount" to (curReview + reviewDelta).coerceAtMost(10000L),
                            "quizCount" to (curQuiz + quizDelta).coerceAtMost(10000L),
                            "feynmanCount" to (curFeynman + feynmanDelta).coerceAtMost(10000L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    txn.set(
                        docRef,
                        mapOf(
                            "userId" to uid,
                            "dateKey" to dateKey,
                            "activityCount" to totalDelta.coerceAtMost(10000L),
                            "reviewCount" to reviewDelta.coerceAtMost(10000L),
                            "quizCount" to quizDelta.coerceAtMost(10000L),
                            "feynmanCount" to feynmanDelta.coerceAtMost(10000L),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
        }
    }

    override suspend fun deleteSessionCascade(
        userId: String,
        sessionId: String,
        relatedCardIds: List<String>,
        relatedQuizIds: List<String>,
        relatedMisconceptionIds: List<String>
    ): Result<Unit> {
        val path = "users/$userId/studySessions/$sessionId"
        return try {
            val uid = requireAuthorizedUserId(userId)
            require(sessionId.isNotBlank()) { "会话 ID 不能为空" }
            val root = userRoot(uid)
            val batch = db.batch()
            batch.delete(root.collection("studySessions").document(sessionId))
            relatedCardIds.forEach { id ->
                if (id.isNotBlank()) batch.delete(root.collection("flashcards").document(id))
            }
            relatedQuizIds.forEach { id ->
                if (id.isNotBlank()) batch.delete(root.collection("quizQuestions").document(id))
            }
            relatedMisconceptionIds.forEach { id ->
                if (id.isNotBlank()) batch.delete(root.collection("misconceptions").document(id))
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
