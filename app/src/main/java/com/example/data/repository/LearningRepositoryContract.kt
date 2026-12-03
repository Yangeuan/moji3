package com.example.data.repository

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
import com.example.data.model.StudySession
import com.example.domain.ReviewRating
import kotlinx.coroutines.flow.Flow

/**
 * Unified storage contract implemented by both:
 * - [LearningRepository]: Firebase Firestore cloud sync (Google Sign-In gated)
 * - [com.example.data.local.LocalRoomLearningRepository]: Offline-ready local Room SQLite storage (no login required)
 */
interface LearningRepositoryContract {
    fun observeSessions(userId: String): Flow<List<StudySession>>
    fun observeFlashcards(userId: String): Flow<List<Flashcard>>
    fun observeQuizQuestions(userId: String): Flow<List<QuizQuestion>>
    fun observeMisconceptions(userId: String): Flow<List<MisconceptionItem>>
    fun observeFeynmanAttempts(userId: String): Flow<List<FeynmanAttempt>>
    fun observeDailyLogs(userId: String): Flow<List<DailyStudyLog>>

    suspend fun saveDistilledSession(
        userId: String,
        source: ConversationSource,
        rawTranscript: String,
        result: DistillationResult
    ): Result<String>

    suspend fun reviewFlashcard(
        userId: String,
        card: Flashcard,
        rating: ReviewRating
    ): Result<Unit>

    suspend fun createFlashcard(
        userId: String,
        session: StudySession,
        front: String,
        back: String,
        hint: String
    ): Result<Unit>

    suspend fun updateFlashcardContent(
        userId: String,
        cardId: String,
        front: String,
        back: String,
        hint: String
    ): Result<Unit>

    suspend fun deleteFlashcard(userId: String, cardId: String): Result<Unit>

    suspend fun submitQuizAnswer(
        userId: String,
        question: QuizQuestion,
        selectedIndex: Int
    ): Result<Boolean>

    suspend fun addBonusQuizQuestions(
        userId: String,
        session: StudySession,
        drafts: List<DraftQuizQuestion>
    ): Result<Int>

    suspend fun toggleMisconceptionResolved(
        userId: String,
        item: MisconceptionItem
    ): Result<Unit>

    suspend fun saveFeynmanAttempt(
        userId: String,
        sessionId: String,
        conceptTitle: String,
        userExplanation: String,
        evaluation: FeynmanEvaluationResult
    ): Result<Unit>

    suspend fun updateSessionNoteSections(
        userId: String,
        sessionId: String,
        sections: List<NoteSection>
    ): Result<Unit>

    suspend fun updateMisconceptionContent(
        userId: String,
        misconceptionId: String,
        trapSummary: String,
        correction: String,
        nextInquiry: String
    ): Result<Unit>

    suspend fun deleteSessionCascade(
        userId: String,
        sessionId: String,
        relatedCardIds: List<String>,
        relatedQuizIds: List<String>,
        relatedMisconceptionIds: List<String>
    ): Result<Unit>
}
