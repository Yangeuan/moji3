package com.example.domain

import android.content.Context
import com.example.R
import com.example.data.local.LocalDailyLogEntity
import com.example.data.local.LocalFeynmanAttemptEntity
import com.example.data.local.LocalFlashcardEntity
import com.example.data.local.LocalMisconceptionEntity
import com.example.data.local.LocalQuizQuestionEntity
import com.example.data.local.LocalStudySessionEntity
import com.example.data.local.MoWuLocalDao
import com.example.data.local.MoWuLocalDatabase
import com.example.data.model.ConversationSource
import com.example.data.model.DailyStudyLog
import com.example.data.model.FeynmanAttempt
import com.example.data.model.FeynmanCheckCriterion
import com.example.data.model.Flashcard
import com.example.data.model.KeyConceptItem
import com.example.data.model.MindNode
import com.example.data.model.MisconceptionItem
import com.example.data.model.NoteSection
import com.example.data.model.QuizQuestion
import com.example.data.model.QuizStatus
import com.example.data.model.StudySession
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date
import java.util.UUID

data class StudyLibrarySnapshot(
    val sessions: List<StudySession>,
    val flashcards: List<Flashcard>,
    val quizzes: List<QuizQuestion>,
    val misconceptions: List<MisconceptionItem>,
    val feynmanAttempts: List<FeynmanAttempt>,
    val dailyLogs: List<DailyStudyLog>
)

data class BackupImportSummary(
    val importedSessions: Int,
    val skippedDuplicateSessions: Int,
    val importedCards: Int,
    val importedQuizzes: Int,
    val importedMisconceptions: Int,
    val importedFeynman: Int,
    val importedDailyLogs: Int
)

/**
 * Handles zero-credential full-library JSON backup/restore (SAF) and one-tap Local Room -> Cloud Firestore migration.
 * Never exports or touches API keys or auth tokens.
 */
object StudyBackupManager {

    private const val BACKUP_SCHEMA = "mowu_backup_v1"
    private const val MAX_JSON_BYTES = 12_000_000

    fun encodeBackupJson(snapshot: StudyLibrarySnapshot): String {
        val root = JSONObject().apply {
            put("schema", BACKUP_SCHEMA)
            put("exportedAtMillis", System.currentTimeMillis())
            put("sessions", encodeSessions(snapshot.sessions))
            put("flashcards", encodeFlashcards(snapshot.flashcards))
            put("quizzes", encodeQuizzes(snapshot.quizzes))
            put("misconceptions", encodeMisconceptions(snapshot.misconceptions))
            put("feynmanAttempts", encodeFeynman(snapshot.feynmanAttempts))
            put("dailyLogs", encodeDailyLogs(snapshot.dailyLogs))
        }
        return root.toString(2)
    }

    fun decodeBackupJson(rawJson: String): Result<StudyLibrarySnapshot> {
        val trimmed = rawJson.trim()
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("所选备份文件为空。"))
        }
        if (trimmed.length > MAX_JSON_BYTES) {
            return Result.failure(IllegalArgumentException("备份文件过大，无法导入。"))
        }
        return try {
            val root = JSONObject(trimmed)
            val schema = root.optString("schema")
            if (schema.isNotBlank() && schema != BACKUP_SCHEMA) {
                return Result.failure(IllegalArgumentException("暂不支持此备份格式版本：$schema"))
            }
            val sessions = decodeSessions(root.optJSONArray("sessions"))
            val flashcards = decodeFlashcards(root.optJSONArray("flashcards"))
            val quizzes = decodeQuizzes(root.optJSONArray("quizzes"))
            val misconceptions = decodeMisconceptions(root.optJSONArray("misconceptions"))
            val feynman = decodeFeynman(root.optJSONArray("feynmanAttempts"))
            val dailyLogs = decodeDailyLogs(root.optJSONArray("dailyLogs"))

            if (sessions.isEmpty() && flashcards.isEmpty() && feynman.isEmpty() && dailyLogs.isEmpty()) {
                return Result.failure(IllegalArgumentException("未在 JSON 文件中识别出墨悟学习记录，请检查是否为有效备份文件。"))
            }

            Result.success(
                StudyLibrarySnapshot(
                    sessions = sessions,
                    flashcards = flashcards,
                    quizzes = quizzes,
                    misconceptions = misconceptions,
                    feynmanAttempts = feynman,
                    dailyLogs = dailyLogs
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("备份文件解析失败：${e.localizedMessage ?: "JSON 格式有误"}"))
        }
    }

    suspend fun readLocalRoomSnapshot(context: Context): StudyLibrarySnapshot = withContext(Dispatchers.IO) {
        val dao = MoWuLocalDatabase.getInstance(context.applicationContext).dao()
        val sessions = dao.getAllSessionsOnce().map { it.toDomain() }
        val cards = dao.getAllFlashcardsOnce().map { it.toDomain() }
        val quizzes = dao.getAllQuizzesOnce().map { it.toDomain() }
        val miscs = dao.getAllMisconceptionsOnce().map { it.toDomain() }
        val feynman = dao.getAllFeynmanOnce().map { it.toDomain() }
        val logs = dao.getAllDailyLogsOnce().map { it.toDomain() }
        StudyLibrarySnapshot(
            sessions = sessions,
            flashcards = cards,
            quizzes = quizzes,
            misconceptions = miscs,
            feynmanAttempts = feynman,
            dailyLogs = logs
        )
    }

    suspend fun restoreIntoLocal(
        context: Context,
        userId: String,
        snapshot: StudyLibrarySnapshot
    ): Result<BackupImportSummary> = withContext(Dispatchers.IO) {
        try {
            val dao: MoWuLocalDao = MoWuLocalDatabase.getInstance(context.applicationContext).dao()
            val existingSessions = dao.getAllSessionsOnce()
            val existingKeys = existingSessions.map { sessionDedupeKey(it.title, it.topic) }.toMutableSet()
            val now = System.currentTimeMillis()

            val sessionIdRemap = mutableMapOf<String, String>()
            val newSessions = mutableListOf<LocalStudySessionEntity>()
            var skipped = 0

            snapshot.sessions.take(300).forEach { s ->
                val key = sessionDedupeKey(s.title, s.topic)
                if (key in existingKeys) {
                    skipped++
                    val matched = existingSessions.firstOrNull { sessionDedupeKey(it.title, it.topic) == key }
                    if (matched != null && s.id.isNotBlank()) {
                        sessionIdRemap[s.id] = matched.id
                    }
                    return@forEach
                }
                existingKeys.add(key)
                val targetId = s.id.ifBlank { UUID.randomUUID().toString() }
                if (s.id.isNotBlank()) sessionIdRemap[s.id] = targetId
                val createdMs = s.createdAt?.toDate()?.time ?: now
                val updatedMs = s.updatedAt?.toDate()?.time ?: now
                newSessions.add(
                    LocalStudySessionEntity(
                        id = targetId,
                        userId = userId,
                        title = s.title.trim().ifBlank { "研习笔记" }.take(160),
                        source = s.sourceEnum.name,
                        topic = s.topic.trim().ifBlank { "综合研习" }.take(80),
                        summary = s.summary.trim().take(1200),
                        tagsJson = encodeStringList(s.tags.take(10)),
                        keyConceptsJson = encodeKeyConcepts(s.keyConcepts.take(15)),
                        feynmanRubricsJson = encodeRubrics(s.feynmanRubrics.take(10)),
                        noteSectionsJson = encodeNoteSections(s.noteSections.take(20)),
                        mindNodesJson = encodeMindNodes(s.mindNodes.take(40)),
                        followUpTrail = s.followUpTrail.take(4000),
                        rawExcerpt = s.rawExcerpt.take(14_000),
                        cardCount = s.cardCount.coerceIn(0L, 200L),
                        quizCount = s.quizCount.coerceIn(0L, 200L),
                        misconceptionCount = s.misconceptionCount.coerceIn(0L, 200L),
                        createdAtMillis = createdMs,
                        updatedAtMillis = updatedMs
                    )
                )
            }
            if (newSessions.isNotEmpty()) dao.insertSessions(newSessions)

            val importedSessionIdSet = newSessions.map { it.id }.toSet()
            val newCards = snapshot.flashcards.take(2000).mapNotNull { c ->
                val mappedSid = sessionIdRemap[c.sessionId] ?: c.sessionId
                if (mappedSid.isNotBlank() && mappedSid !in importedSessionIdSet && existingSessions.any { it.id == mappedSid }) {
                    return@mapNotNull null
                }
                LocalFlashcardEntity(
                    id = c.id.ifBlank { UUID.randomUUID().toString() },
                    userId = userId,
                    sessionId = mappedSid,
                    sessionTitle = c.sessionTitle.take(160),
                    topic = c.topic.take(80),
                    front = c.front.trim().ifBlank { return@mapNotNull null }.take(600),
                    back = c.back.trim().ifBlank { return@mapNotNull null }.take(2000),
                    hint = c.hint.take(400),
                    easeFactor = c.easeFactor.coerceIn(1.3, 4.0),
                    intervalDays = c.intervalDays.coerceAtLeast(0L),
                    repetitions = c.repetitions.coerceAtLeast(0L),
                    nextReviewAtMillis = if (c.nextReviewAtMillis > 0L) c.nextReviewAtMillis else now,
                    lastReviewedAtMillis = c.lastReviewedAt?.toDate()?.time,
                    createdAtMillis = c.createdAt?.toDate()?.time ?: now,
                    updatedAtMillis = c.updatedAt?.toDate()?.time ?: now
                )
            }
            if (newCards.isNotEmpty()) dao.insertFlashcards(newCards)

            val newQuizzes = snapshot.quizzes.take(1500).mapNotNull { q ->
                val mappedSid = sessionIdRemap[q.sessionId] ?: q.sessionId
                if (mappedSid.isNotBlank() && mappedSid !in importedSessionIdSet && existingSessions.any { it.id == mappedSid }) {
                    return@mapNotNull null
                }
                val opts = q.options.map { it.trim().take(300) }.filter { it.isNotBlank() }.take(6)
                if (opts.size < 2 || q.question.isBlank()) return@mapNotNull null
                LocalQuizQuestionEntity(
                    id = q.id.ifBlank { UUID.randomUUID().toString() },
                    userId = userId,
                    sessionId = mappedSid,
                    sessionTitle = q.sessionTitle.take(160),
                    conceptTag = q.conceptTag.take(80),
                    question = q.question.take(1000),
                    optionsJson = encodeStringList(opts),
                    correctIndex = q.correctIndex.coerceIn(0L, opts.lastIndex.toLong()),
                    explanation = q.explanation.take(1500),
                    status = q.statusEnum.name,
                    lastSelectedIndex = q.lastSelectedIndex,
                    attemptCount = q.attemptCount.coerceIn(0L, 10000L),
                    createdAtMillis = q.createdAt?.toDate()?.time ?: now,
                    updatedAtMillis = q.updatedAt?.toDate()?.time ?: now
                )
            }
            if (newQuizzes.isNotEmpty()) dao.insertQuizQuestions(newQuizzes)

            val newMiscs = snapshot.misconceptions.take(1000).mapNotNull { m ->
                val mappedSid = sessionIdRemap[m.sessionId] ?: m.sessionId
                if (mappedSid.isNotBlank() && mappedSid !in importedSessionIdSet && existingSessions.any { it.id == mappedSid }) {
                    return@mapNotNull null
                }
                if (m.trapSummary.isBlank() || m.correction.isBlank()) return@mapNotNull null
                LocalMisconceptionEntity(
                    id = m.id.ifBlank { UUID.randomUUID().toString() },
                    userId = userId,
                    sessionId = mappedSid,
                    sessionTitle = m.sessionTitle.take(160),
                    userQuestion = m.userQuestion.take(800),
                    trapSummary = m.trapSummary.take(800),
                    correction = m.correction.take(1500),
                    nextInquiry = m.nextInquiry.take(800),
                    resolved = m.resolved,
                    createdAtMillis = m.createdAt?.toDate()?.time ?: now,
                    updatedAtMillis = m.updatedAt?.toDate()?.time ?: now
                )
            }
            if (newMiscs.isNotEmpty()) dao.insertMisconceptions(newMiscs)

            val newFeynman = snapshot.feynmanAttempts.take(500).mapNotNull { f ->
                if (f.conceptTitle.isBlank() || f.userExplanation.isBlank()) return@mapNotNull null
                val mappedSid = sessionIdRemap[f.sessionId] ?: f.sessionId
                LocalFeynmanAttemptEntity(
                    id = f.id.ifBlank { UUID.randomUUID().toString() },
                    userId = userId,
                    sessionId = mappedSid.take(128),
                    conceptTitle = f.conceptTitle.take(160),
                    userExplanation = f.userExplanation.take(4000),
                    score = f.score.coerceIn(0L, 100L),
                    strengthsJson = encodeStringList(f.strengths.take(10)),
                    gapsJson = encodeStringList(f.gaps.take(10)),
                    refinedModelAnswer = f.refinedModelAnswer.take(2000),
                    createdAtMillis = f.createdAt?.toDate()?.time ?: now,
                    updatedAtMillis = f.updatedAt?.toDate()?.time ?: now
                )
            }
            if (newFeynman.isNotEmpty()) dao.insertFeynmanAttempts(newFeynman)

            val mergedLogs = mutableListOf<LocalDailyLogEntity>()
            snapshot.dailyLogs.take(400).forEach { log ->
                val dk = log.dateKey.ifBlank { log.id }.trim()
                if (!Regex("""^\d{4}-\d{2}-\d{2}$""").matches(dk)) return@forEach
                val existing = dao.getDailyLog(dk)
                mergedLogs.add(
                    LocalDailyLogEntity(
                        dateKey = dk,
                        userId = userId,
                        activityCount = maxOf(existing?.activityCount ?: 0L, log.activityCount).coerceIn(0L, 10000L),
                        reviewCount = maxOf(existing?.reviewCount ?: 0L, log.reviewCount).coerceIn(0L, 10000L),
                        quizCount = maxOf(existing?.quizCount ?: 0L, log.quizCount).coerceIn(0L, 10000L),
                        feynmanCount = maxOf(existing?.feynmanCount ?: 0L, log.feynmanCount).coerceIn(0L, 10000L),
                        createdAtMillis = existing?.createdAtMillis ?: now,
                        updatedAtMillis = now
                    )
                )
            }
            if (mergedLogs.isNotEmpty()) dao.upsertDailyLogs(mergedLogs)

            Result.success(
                BackupImportSummary(
                    importedSessions = newSessions.size,
                    skippedDuplicateSessions = skipped,
                    importedCards = newCards.size,
                    importedQuizzes = newQuizzes.size,
                    importedMisconceptions = newMiscs.size,
                    importedFeynman = newFeynman.size,
                    importedDailyLogs = mergedLogs.size
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Merges a snapshot (from JSON restore or Local Room migration) into the authenticated user's Firestore database.
     * Enforces Google Sign-In authentication and respects all firestore.rules schema constraints.
     */
    suspend fun restoreIntoCloud(
        context: Context,
        expectedUserId: String,
        existingCloudSessions: List<StudySession>,
        snapshot: StudyLibrarySnapshot
    ): Result<BackupImportSummary> = withContext(Dispatchers.IO) {
        try {
            val uid = Firebase.auth.currentUser?.uid
                ?: return@withContext Result.failure(IllegalStateException("请先使用 Google 账号登录再执行云端迁移或恢复。"))
            if (uid != expectedUserId) {
                return@withContext Result.failure(IllegalStateException("登录账号与目标用户不一致，请重新登录后重试。"))
            }

            val databaseId = context.applicationContext.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(databaseId)
            val userRoot = db.collection("users").document(uid)

            val existingKeys = existingCloudSessions.map { sessionDedupeKey(it.title, it.topic) }.toMutableSet()
            val skippedOldIds = mutableSetOf<String>()
            val oldToNewSessionId = mutableMapOf<String, String>()

            val ops = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>()
            var importedSessions = 0
            var skippedSessions = 0
            var importedCards = 0
            var importedQuizzes = 0
            var importedMiscs = 0
            var importedFeynman = 0
            var importedLogs = 0

            snapshot.sessions.take(150).forEach { s ->
                val key = sessionDedupeKey(s.title, s.topic)
                if (key in existingKeys) {
                    skippedSessions++
                    if (s.id.isNotBlank()) skippedOldIds.add(s.id)
                    return@forEach
                }
                existingKeys.add(key)
                val ref = userRoot.collection("studySessions").document()
                val newId = ref.id
                if (s.id.isNotBlank()) oldToNewSessionId[s.id] = newId

                val safeSections = s.noteSections.take(20).map { sec ->
                    mapOf(
                        "heading" to sec.heading.trim().ifBlank { "笔记小节" }.take(150),
                        "content" to sec.content.trim().ifBlank { "（空）" }.take(2000),
                        "keyTakeaway" to sec.keyTakeaway.trim().take(400),
                        "codeOrFormula" to sec.codeOrFormula.trim().take(1500),
                        "userAnnotation" to sec.userAnnotation.trim().take(1000)
                    )
                }
                val safeMindNodes = s.mindNodes.take(40).map { node ->
                    mapOf(
                        "nodeId" to node.nodeId.trim().take(40),
                        "parentId" to node.parentId.trim().take(40),
                        "title" to node.title.trim().take(120),
                        "detail" to node.detail.trim().take(500),
                        "level" to node.level.coerceIn(0L, 4L)
                    )
                }
                val safeConcepts = s.keyConcepts.take(15).map { c ->
                    mapOf(
                        "name" to c.name.trim().take(80),
                        "definition" to c.definition.trim().take(500),
                        "importance" to c.importance.trim().ifBlank { "核心" }.take(20),
                        "analogy" to c.analogy.trim().take(400)
                    )
                }
                val safeRubrics = s.feynmanRubrics.take(10).map { r ->
                    mapOf(
                        "conceptName" to r.conceptName.trim().take(100),
                        "mustCoverPoints" to r.mustCoverPoints.map { it.trim().take(240) }.filter { it.isNotBlank() }.take(6),
                        "jargonAvoidanceHint" to r.jargonAvoidanceHint.trim().take(350),
                        "passingChecklist" to r.passingChecklist.trim().take(400)
                    )
                }

                ops.add(
                    ref to mapOf(
                        "userId" to uid,
                        "title" to s.title.trim().ifBlank { "AI 对话研习笔记" }.take(160),
                        "source" to s.sourceEnum.name,
                        "topic" to s.topic.trim().ifBlank { "综合研习" }.take(80),
                        "summary" to s.summary.trim().ifBlank { "已迁移研习笔记" }.take(1200),
                        "tags" to s.tags.map { it.trim().take(40) }.filter { it.isNotBlank() }.take(10),
                        "keyConcepts" to safeConcepts,
                        "feynmanRubrics" to safeRubrics,
                        "noteSections" to safeSections,
                        "mindNodes" to safeMindNodes,
                        "followUpTrail" to s.followUpTrail.trim().take(4000),
                        "rawExcerpt" to s.rawExcerpt.trim().take(14_000),
                        "cardCount" to s.cardCount.coerceIn(0L, 200L),
                        "quizCount" to s.quizCount.coerceIn(0L, 200L),
                        "misconceptionCount" to s.misconceptionCount.coerceIn(0L, 200L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                importedSessions++
            }

            val now = System.currentTimeMillis()
            snapshot.flashcards.take(1000).forEach { c ->
                if (c.sessionId in skippedOldIds) return@forEach
                val cleanFront = c.front.trim().take(600)
                val cleanBack = c.back.trim().take(2000)
                if (cleanFront.isBlank() || cleanBack.isBlank()) return@forEach
                val mappedSid = oldToNewSessionId[c.sessionId] ?: c.sessionId.take(128)
                val ref = userRoot.collection("flashcards").document()
                ops.add(
                    ref to mapOf(
                        "userId" to uid,
                        "sessionId" to mappedSid,
                        "sessionTitle" to c.sessionTitle.trim().ifBlank { "研习笔记" }.take(160),
                        "topic" to c.topic.trim().ifBlank { "综合研习" }.take(80),
                        "front" to cleanFront,
                        "back" to cleanBack,
                        "hint" to c.hint.trim().take(400),
                        "easeFactor" to c.easeFactor.coerceIn(1.3, 4.0),
                        "intervalDays" to c.intervalDays.coerceIn(0L, 3650L),
                        "repetitions" to c.repetitions.coerceIn(0L, 1000L),
                        "nextReviewAtMillis" to if (c.nextReviewAtMillis > 0L) c.nextReviewAtMillis else now,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                importedCards++
            }

            snapshot.quizzes.take(800).forEach { q ->
                if (q.sessionId in skippedOldIds) return@forEach
                val opts = q.options.map { it.trim().take(300) }.filter { it.isNotBlank() }.take(6)
                if (opts.size < 2 || q.question.isBlank()) return@forEach
                val mappedSid = oldToNewSessionId[q.sessionId] ?: q.sessionId.take(128)
                val ref = userRoot.collection("quizQuestions").document()
                ops.add(
                    ref to mapOf(
                        "userId" to uid,
                        "sessionId" to mappedSid,
                        "sessionTitle" to q.sessionTitle.trim().ifBlank { "研习笔记" }.take(160),
                        "conceptTag" to q.conceptTag.trim().ifBlank { "核心概念" }.take(80),
                        "question" to q.question.trim().take(1000),
                        "options" to opts,
                        "correctIndex" to q.correctIndex.coerceIn(0L, opts.lastIndex.toLong()),
                        "explanation" to q.explanation.trim().ifBlank { "见笔记解析" }.take(1500),
                        "status" to q.statusEnum.name,
                        "lastSelectedIndex" to q.lastSelectedIndex.coerceIn(-1L, opts.lastIndex.toLong()),
                        "attemptCount" to q.attemptCount.coerceIn(0L, 10000L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                importedQuizzes++
            }

            snapshot.misconceptions.take(500).forEach { m ->
                if (m.sessionId in skippedOldIds) return@forEach
                val cleanTrap = m.trapSummary.trim().take(800)
                val cleanCorr = m.correction.trim().take(1500)
                if (cleanTrap.isBlank() || cleanCorr.isBlank()) return@forEach
                val mappedSid = oldToNewSessionId[m.sessionId] ?: m.sessionId.take(128)
                val ref = userRoot.collection("misconceptions").document()
                ops.add(
                    ref to mapOf(
                        "userId" to uid,
                        "sessionId" to mappedSid,
                        "sessionTitle" to m.sessionTitle.trim().ifBlank { "研习笔记" }.take(160),
                        "userQuestion" to m.userQuestion.trim().ifBlank { "核心疑问" }.take(800),
                        "trapSummary" to cleanTrap,
                        "correction" to cleanCorr,
                        "nextInquiry" to m.nextInquiry.trim().take(800),
                        "resolved" to m.resolved,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                importedMiscs++
            }

            snapshot.feynmanAttempts.take(300).forEach { f ->
                val cleanConcept = f.conceptTitle.trim().take(160)
                val cleanExp = f.userExplanation.trim().take(4000)
                if (cleanConcept.isBlank() || cleanExp.isBlank()) return@forEach
                val mappedSid = oldToNewSessionId[f.sessionId] ?: f.sessionId.trim().take(128)
                val ref = userRoot.collection("feynmanAttempts").document()
                ops.add(
                    ref to mapOf(
                        "userId" to uid,
                        "sessionId" to mappedSid,
                        "conceptTitle" to cleanConcept,
                        "userExplanation" to cleanExp,
                        "score" to f.score.coerceIn(0L, 100L),
                        "strengths" to f.strengths.map { it.trim().take(300) }.filter { it.isNotBlank() }.take(10),
                        "gaps" to f.gaps.map { it.trim().take(300) }.filter { it.isNotBlank() }.take(10),
                        "refinedModelAnswer" to f.refinedModelAnswer.trim().ifBlank { "参考示范讲解" }.take(2000),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                importedFeynman++
            }

            // Commit in safe Firestore write batches (max 400 per batch)
            ops.chunked(380).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { (ref, payload) -> batch.set(ref, payload) }
                batch.commit().await()
            }

            // Merge daily logs safely using transactions
            snapshot.dailyLogs.take(180).forEach { log ->
                val dk = log.dateKey.ifBlank { log.id }.trim()
                if (!Regex("""^\d{4}-\d{2}-\d{2}$""").matches(dk)) return@forEach
                val docRef = userRoot.collection("dailyLogs").document(dk)
                db.runTransaction { txn ->
                    val snap = txn.get(docRef)
                    if (snap.exists()) {
                        txn.update(
                            docRef,
                            mapOf(
                                "activityCount" to maxOf(snap.getLong("activityCount") ?: 0L, log.activityCount).coerceIn(0L, 10000L),
                                "reviewCount" to maxOf(snap.getLong("reviewCount") ?: 0L, log.reviewCount).coerceIn(0L, 10000L),
                                "quizCount" to maxOf(snap.getLong("quizCount") ?: 0L, log.quizCount).coerceIn(0L, 10000L),
                                "feynmanCount" to maxOf(snap.getLong("feynmanCount") ?: 0L, log.feynmanCount).coerceIn(0L, 10000L),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    } else {
                        txn.set(
                            docRef,
                            mapOf(
                                "userId" to uid,
                                "dateKey" to dk,
                                "activityCount" to log.activityCount.coerceIn(0L, 10000L),
                                "reviewCount" to log.reviewCount.coerceIn(0L, 10000L),
                                "quizCount" to log.quizCount.coerceIn(0L, 10000L),
                                "feynmanCount" to log.feynmanCount.coerceIn(0L, 10000L),
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }.await()
                importedLogs++
            }

            Result.success(
                BackupImportSummary(
                    importedSessions = importedSessions,
                    skippedDuplicateSessions = skippedSessions,
                    importedCards = importedCards,
                    importedQuizzes = importedQuizzes,
                    importedMisconceptions = importedMiscs,
                    importedFeynman = importedFeynman,
                    importedDailyLogs = importedLogs
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun migrateLocalRoomToCloud(
        context: Context,
        cloudUserId: String,
        existingCloudSessions: List<StudySession>
    ): Result<BackupImportSummary> {
        val localSnapshot = readLocalRoomSnapshot(context)
        if (localSnapshot.sessions.isEmpty() && localSnapshot.feynmanAttempts.isEmpty() && localSnapshot.dailyLogs.isEmpty()) {
            return Result.failure(IllegalStateException("本机 Room 数据库暂无可迁移的研习记录。"))
        }
        return restoreIntoCloud(
            context = context,
            expectedUserId = cloudUserId,
            existingCloudSessions = existingCloudSessions,
            snapshot = localSnapshot
        )
    }

    private fun sessionDedupeKey(title: String, topic: String): String =
        "${title.trim().lowercase()}|${topic.trim().lowercase()}"

    // --- JSON Encoders ---

    private fun encodeSessions(list: List<StudySession>): JSONArray = JSONArray().apply {
        list.forEach { s ->
            put(
                JSONObject().apply {
                    put("id", s.id)
                    put("title", s.title)
                    put("source", s.sourceEnum.name)
                    put("topic", s.topic)
                    put("summary", s.summary)
                    put("tags", JSONArray(s.tags))
                    put("keyConcepts", JSONArray(encodeKeyConcepts(s.keyConcepts)))
                    put("feynmanRubrics", JSONArray(encodeRubrics(s.feynmanRubrics)))
                    put("noteSections", JSONArray(encodeNoteSections(s.noteSections)))
                    put("mindNodes", JSONArray(encodeMindNodes(s.mindNodes)))
                    put("followUpTrail", s.followUpTrail)
                    put("rawExcerpt", s.rawExcerpt)
                    put("cardCount", s.cardCount)
                    put("quizCount", s.quizCount)
                    put("misconceptionCount", s.misconceptionCount)
                    put("createdAtMillis", s.createdAt?.toDate()?.time ?: System.currentTimeMillis())
                }
            )
        }
    }

    private fun encodeFlashcards(list: List<Flashcard>): JSONArray = JSONArray().apply {
        list.forEach { c ->
            put(
                JSONObject().apply {
                    put("id", c.id)
                    put("sessionId", c.sessionId)
                    put("sessionTitle", c.sessionTitle)
                    put("topic", c.topic)
                    put("front", c.front)
                    put("back", c.back)
                    put("hint", c.hint)
                    put("easeFactor", c.easeFactor)
                    put("intervalDays", c.intervalDays)
                    put("repetitions", c.repetitions)
                    put("nextReviewAtMillis", c.nextReviewAtMillis)
                }
            )
        }
    }

    private fun encodeQuizzes(list: List<QuizQuestion>): JSONArray = JSONArray().apply {
        list.forEach { q ->
            put(
                JSONObject().apply {
                    put("id", q.id)
                    put("sessionId", q.sessionId)
                    put("sessionTitle", q.sessionTitle)
                    put("conceptTag", q.conceptTag)
                    put("question", q.question)
                    put("options", JSONArray(q.options))
                    put("correctIndex", q.correctIndex)
                    put("explanation", q.explanation)
                    put("status", q.statusEnum.name)
                    put("lastSelectedIndex", q.lastSelectedIndex)
                    put("attemptCount", q.attemptCount)
                }
            )
        }
    }

    private fun encodeMisconceptions(list: List<MisconceptionItem>): JSONArray = JSONArray().apply {
        list.forEach { m ->
            put(
                JSONObject().apply {
                    put("id", m.id)
                    put("sessionId", m.sessionId)
                    put("sessionTitle", m.sessionTitle)
                    put("userQuestion", m.userQuestion)
                    put("trapSummary", m.trapSummary)
                    put("correction", m.correction)
                    put("nextInquiry", m.nextInquiry)
                    put("resolved", m.resolved)
                }
            )
        }
    }

    private fun encodeFeynman(list: List<FeynmanAttempt>): JSONArray = JSONArray().apply {
        list.forEach { f ->
            put(
                JSONObject().apply {
                    put("id", f.id)
                    put("sessionId", f.sessionId)
                    put("conceptTitle", f.conceptTitle)
                    put("userExplanation", f.userExplanation)
                    put("score", f.score)
                    put("strengths", JSONArray(f.strengths))
                    put("gaps", JSONArray(f.gaps))
                    put("refinedModelAnswer", f.refinedModelAnswer)
                }
            )
        }
    }

    private fun encodeDailyLogs(list: List<DailyStudyLog>): JSONArray = JSONArray().apply {
        list.forEach { d ->
            put(
                JSONObject().apply {
                    put("dateKey", d.dateKey.ifBlank { d.id })
                    put("activityCount", d.activityCount)
                    put("reviewCount", d.reviewCount)
                    put("quizCount", d.quizCount)
                    put("feynmanCount", d.feynmanCount)
                }
            )
        }
    }

    // --- JSON Decoders ---

    private fun decodeSessions(arr: JSONArray?): List<StudySession> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until minOf(arr.length(), 300)) {
                val o = arr.optJSONObject(i) ?: continue
                val title = o.optString("title").trim()
                if (title.isBlank()) continue
                val createdMs = o.optLong("createdAtMillis", System.currentTimeMillis())
                add(
                    StudySession(
                        id = o.optString("id"),
                        title = title,
                        source = ConversationSource.fromRaw(o.optString("source")).name,
                        topic = o.optString("topic", "综合研习"),
                        summary = o.optString("summary"),
                        tags = decodeStringArray(o.optJSONArray("tags")),
                        keyConcepts = decodeKeyConcepts(o.optJSONArray("keyConcepts")?.toString().orEmpty()),
                        feynmanRubrics = decodeRubrics(o.optJSONArray("feynmanRubrics")?.toString().orEmpty()),
                        noteSections = decodeNoteSections(o.optJSONArray("noteSections")?.toString().orEmpty()),
                        mindNodes = decodeMindNodes(o.optJSONArray("mindNodes")?.toString().orEmpty()),
                        followUpTrail = o.optString("followUpTrail"),
                        rawExcerpt = o.optString("rawExcerpt"),
                        cardCount = o.optLong("cardCount", 0L),
                        quizCount = o.optLong("quizCount", 0L),
                        misconceptionCount = o.optLong("misconceptionCount", 0L),
                        createdAt = Timestamp(Date(createdMs)),
                        updatedAt = Timestamp(Date(createdMs))
                    )
                )
            }
        }
    }

    private fun decodeFlashcards(arr: JSONArray?): List<Flashcard> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until minOf(arr.length(), 2000)) {
                val o = arr.optJSONObject(i) ?: continue
                val front = o.optString("front").trim()
                val back = o.optString("back").trim()
                if (front.isBlank() || back.isBlank()) continue
                add(
                    Flashcard(
                        id = o.optString("id"),
                        sessionId = o.optString("sessionId"),
                        sessionTitle = o.optString("sessionTitle"),
                        topic = o.optString("topic"),
                        front = front,
                        back = back,
                        hint = o.optString("hint"),
                        easeFactor = o.optDouble("easeFactor", 2.5),
                        intervalDays = o.optLong("intervalDays", 0L),
                        repetitions = o.optLong("repetitions", 0L),
                        nextReviewAtMillis = o.optLong("nextReviewAtMillis", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun decodeQuizzes(arr: JSONArray?): List<QuizQuestion> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until minOf(arr.length(), 1500)) {
                val o = arr.optJSONObject(i) ?: continue
                val q = o.optString("question").trim()
                val opts = decodeStringArray(o.optJSONArray("options"))
                if (q.isBlank() || opts.size < 2) continue
                add(
                    QuizQuestion(
                        id = o.optString("id"),
                        sessionId = o.optString("sessionId"),
                        sessionTitle = o.optString("sessionTitle"),
                        conceptTag = o.optString("conceptTag"),
                        question = q,
                        options = opts,
                        correctIndex = o.optLong("correctIndex", 0L),
                        explanation = o.optString("explanation"),
                        status = QuizStatus.fromRaw(o.optString("status")).name,
                        lastSelectedIndex = o.optLong("lastSelectedIndex", -1L),
                        attemptCount = o.optLong("attemptCount", 0L)
                    )
                )
            }
        }
    }

    private fun decodeMisconceptions(arr: JSONArray?): List<MisconceptionItem> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until minOf(arr.length(), 1000)) {
                val o = arr.optJSONObject(i) ?: continue
                val trap = o.optString("trapSummary").trim()
                val corr = o.optString("correction").trim()
                if (trap.isBlank() || corr.isBlank()) continue
                add(
                    MisconceptionItem(
                        id = o.optString("id"),
                        sessionId = o.optString("sessionId"),
                        sessionTitle = o.optString("sessionTitle"),
                        userQuestion = o.optString("userQuestion"),
                        trapSummary = trap,
                        correction = corr,
                        nextInquiry = o.optString("nextInquiry"),
                        resolved = o.optBoolean("resolved", false)
                    )
                )
            }
        }
    }

    private fun decodeFeynman(arr: JSONArray?): List<FeynmanAttempt> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until minOf(arr.length(), 500)) {
                val o = arr.optJSONObject(i) ?: continue
                val title = o.optString("conceptTitle").trim()
                val exp = o.optString("userExplanation").trim()
                if (title.isBlank() || exp.isBlank()) continue
                add(
                    FeynmanAttempt(
                        id = o.optString("id"),
                        sessionId = o.optString("sessionId"),
                        conceptTitle = title,
                        userExplanation = exp,
                        score = o.optLong("score", 0L),
                        strengths = decodeStringArray(o.optJSONArray("strengths")),
                        gaps = decodeStringArray(o.optJSONArray("gaps")),
                        refinedModelAnswer = o.optString("refinedModelAnswer")
                    )
                )
            }
        }
    }

    private fun decodeDailyLogs(arr: JSONArray?): List<DailyStudyLog> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until minOf(arr.length(), 400)) {
                val o = arr.optJSONObject(i) ?: continue
                val dk = o.optString("dateKey").trim()
                if (dk.isBlank()) continue
                add(
                    DailyStudyLog(
                        id = dk,
                        dateKey = dk,
                        activityCount = o.optLong("activityCount", 0L),
                        reviewCount = o.optLong("reviewCount", 0L),
                        quizCount = o.optLong("quizCount", 0L),
                        feynmanCount = o.optLong("feynmanCount", 0L)
                    )
                )
            }
        }
    }

    // --- Shared Entity <-> Domain & Sub-Object Codecs ---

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
        createdAt = Timestamp(Date(createdAtMillis)),
        updatedAt = Timestamp(Date(updatedAtMillis))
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
        lastReviewedAt = lastReviewedAtMillis?.let { Timestamp(Date(it)) },
        createdAt = Timestamp(Date(createdAtMillis)),
        updatedAt = Timestamp(Date(updatedAtMillis))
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
        createdAt = Timestamp(Date(createdAtMillis)),
        updatedAt = Timestamp(Date(updatedAtMillis))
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
        createdAt = Timestamp(Date(createdAtMillis)),
        updatedAt = Timestamp(Date(updatedAtMillis))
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
        createdAt = Timestamp(Date(createdAtMillis)),
        updatedAt = Timestamp(Date(updatedAtMillis))
    )

    private fun LocalDailyLogEntity.toDomain(): DailyStudyLog = DailyStudyLog(
        id = dateKey,
        userId = userId,
        dateKey = dateKey,
        activityCount = activityCount,
        reviewCount = reviewCount,
        quizCount = quizCount,
        feynmanCount = feynmanCount,
        createdAt = Timestamp(Date(createdAtMillis)),
        updatedAt = Timestamp(Date(updatedAtMillis))
    )

    private fun encodeStringList(items: List<String>): String = JSONArray(items).toString()

    private fun decodeStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val v = arr.optString(i).trim()
                if (v.isNotBlank()) add(v)
            }
        }
    }

    private fun decodeStringList(json: String): List<String> = runCatching {
        decodeStringArray(JSONArray(json))
    }.getOrDefault(emptyList())

    private fun encodeKeyConcepts(items: List<KeyConceptItem>): String = JSONArray().apply {
        items.forEach { c ->
            put(
                JSONObject().apply {
                    put("name", c.name.trim().take(80))
                    put("definition", c.definition.trim().take(500))
                    put("importance", c.importance.trim().ifBlank { "核心" }.take(20))
                    put("analogy", c.analogy.trim().take(400))
                }
            )
        }
    }.toString()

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

    private fun encodeRubrics(items: List<FeynmanCheckCriterion>): String = JSONArray().apply {
        items.forEach { r ->
            put(
                JSONObject().apply {
                    put("conceptName", r.conceptName.trim().take(100))
                    put("mustCoverPoints", JSONArray(r.mustCoverPoints.take(6)))
                    put("jargonAvoidanceHint", r.jargonAvoidanceHint.trim().take(350))
                    put("passingChecklist", r.passingChecklist.trim().take(400))
                }
            )
        }
    }.toString()

    private fun decodeRubrics(json: String): List<FeynmanCheckCriterion> = runCatching {
        val arr = JSONArray(json)
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    FeynmanCheckCriterion(
                        conceptName = o.optString("conceptName"),
                        mustCoverPoints = decodeStringArray(o.optJSONArray("mustCoverPoints")),
                        jargonAvoidanceHint = o.optString("jargonAvoidanceHint"),
                        passingChecklist = o.optString("passingChecklist")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun encodeNoteSections(items: List<NoteSection>): String = JSONArray().apply {
        items.forEach { s ->
            put(
                JSONObject().apply {
                    put("heading", s.heading.trim().ifBlank { "笔记小节" }.take(150))
                    put("content", s.content.trim().take(2000))
                    put("keyTakeaway", s.keyTakeaway.trim().take(400))
                    put("codeOrFormula", s.codeOrFormula.trim().take(1500))
                    put("userAnnotation", s.userAnnotation.trim().take(1000))
                }
            )
        }
    }.toString()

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

    private fun encodeMindNodes(items: List<MindNode>): String = JSONArray().apply {
        items.forEach { n ->
            put(
                JSONObject().apply {
                    put("nodeId", n.nodeId.trim().take(40))
                    put("parentId", n.parentId.trim().take(40))
                    put("title", n.title.trim().take(120))
                    put("detail", n.detail.trim().take(500))
                    put("level", n.level.coerceIn(0L, 4L))
                }
            )
        }
    }.toString()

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
