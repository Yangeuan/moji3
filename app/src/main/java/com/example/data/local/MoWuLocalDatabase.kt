package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "local_study_sessions")
data class LocalStudySessionEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val source: String,
    val topic: String,
    val summary: String,
    val tagsJson: String,
    val keyConceptsJson: String,
    val feynmanRubricsJson: String,
    val noteSectionsJson: String,
    val mindNodesJson: String,
    val followUpTrail: String,
    val rawExcerpt: String,
    val cardCount: Long,
    val quizCount: Long,
    val misconceptionCount: Long,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "local_flashcards")
data class LocalFlashcardEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val sessionId: String,
    val sessionTitle: String,
    val topic: String,
    val front: String,
    val back: String,
    val hint: String,
    val easeFactor: Double,
    val intervalDays: Long,
    val repetitions: Long,
    val nextReviewAtMillis: Long,
    val lastReviewedAtMillis: Long?,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "local_quiz_questions")
data class LocalQuizQuestionEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val sessionId: String,
    val sessionTitle: String,
    val conceptTag: String,
    val question: String,
    val optionsJson: String,
    val correctIndex: Long,
    val explanation: String,
    val status: String,
    val lastSelectedIndex: Long,
    val attemptCount: Long,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "local_misconceptions")
data class LocalMisconceptionEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val sessionId: String,
    val sessionTitle: String,
    val userQuestion: String,
    val trapSummary: String,
    val correction: String,
    val nextInquiry: String,
    val resolved: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "local_feynman_attempts")
data class LocalFeynmanAttemptEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val sessionId: String,
    val conceptTitle: String,
    val userExplanation: String,
    val score: Long,
    val strengthsJson: String,
    val gapsJson: String,
    val refinedModelAnswer: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "local_daily_logs")
data class LocalDailyLogEntity(
    @PrimaryKey val dateKey: String,
    val userId: String,
    val activityCount: Long,
    val reviewCount: Long,
    val quizCount: Long,
    val feynmanCount: Long,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Dao
interface MoWuLocalDao {

    @Query("SELECT * FROM local_study_sessions ORDER BY createdAtMillis DESC")
    fun observeSessions(): Flow<List<LocalStudySessionEntity>>

    @Query("SELECT * FROM local_flashcards ORDER BY nextReviewAtMillis ASC")
    fun observeFlashcards(): Flow<List<LocalFlashcardEntity>>

    @Query("SELECT * FROM local_quiz_questions ORDER BY createdAtMillis DESC")
    fun observeQuizQuestions(): Flow<List<LocalQuizQuestionEntity>>

    @Query("SELECT * FROM local_misconceptions ORDER BY resolved ASC, createdAtMillis DESC")
    fun observeMisconceptions(): Flow<List<LocalMisconceptionEntity>>

    @Query("SELECT * FROM local_feynman_attempts ORDER BY createdAtMillis DESC")
    fun observeFeynmanAttempts(): Flow<List<LocalFeynmanAttemptEntity>>

    @Query("SELECT * FROM local_daily_logs ORDER BY dateKey DESC")
    fun observeDailyLogs(): Flow<List<LocalDailyLogEntity>>

    @Query("SELECT * FROM local_study_sessions ORDER BY createdAtMillis DESC")
    suspend fun getAllSessionsOnce(): List<LocalStudySessionEntity>

    @Query("SELECT * FROM local_flashcards ORDER BY nextReviewAtMillis ASC")
    suspend fun getAllFlashcardsOnce(): List<LocalFlashcardEntity>

    @Query("SELECT * FROM local_quiz_questions ORDER BY createdAtMillis DESC")
    suspend fun getAllQuizzesOnce(): List<LocalQuizQuestionEntity>

    @Query("SELECT * FROM local_misconceptions ORDER BY resolved ASC, createdAtMillis DESC")
    suspend fun getAllMisconceptionsOnce(): List<LocalMisconceptionEntity>

    @Query("SELECT * FROM local_feynman_attempts ORDER BY createdAtMillis DESC")
    suspend fun getAllFeynmanOnce(): List<LocalFeynmanAttemptEntity>

    @Query("SELECT * FROM local_daily_logs ORDER BY dateKey DESC")
    suspend fun getAllDailyLogsOnce(): List<LocalDailyLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(entity: LocalStudySessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSessions(entities: List<LocalStudySessionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFlashcards(entities: List<LocalFlashcardEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFlashcard(entity: LocalFlashcardEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuizQuestions(entities: List<LocalQuizQuestionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMisconceptions(entities: List<LocalMisconceptionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFeynmanAttempt(entity: LocalFeynmanAttemptEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFeynmanAttempts(entities: List<LocalFeynmanAttemptEntity>)

    @Query("SELECT * FROM local_daily_logs WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getDailyLog(dateKey: String): LocalDailyLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyLog(entity: LocalDailyLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyLogs(entities: List<LocalDailyLogEntity>)

    @Query(
        """
        UPDATE local_flashcards
        SET easeFactor = :easeFactor,
            intervalDays = :intervalDays,
            repetitions = :repetitions,
            nextReviewAtMillis = :nextReviewAtMillis,
            lastReviewedAtMillis = :nowMillis,
            updatedAtMillis = :nowMillis
        WHERE id = :cardId
        """
    )
    suspend fun updateFlashcardSchedule(
        cardId: String,
        easeFactor: Double,
        intervalDays: Long,
        repetitions: Long,
        nextReviewAtMillis: Long,
        nowMillis: Long
    )

    @Query(
        """
        UPDATE local_flashcards
        SET front = :front,
            back = :back,
            hint = :hint,
            updatedAtMillis = :nowMillis
        WHERE id = :cardId
        """
    )
    suspend fun updateFlashcardContent(
        cardId: String,
        front: String,
        back: String,
        hint: String,
        nowMillis: Long
    )

    @Query("DELETE FROM local_flashcards WHERE id = :cardId")
    suspend fun deleteFlashcard(cardId: String)

    @Query("UPDATE local_study_sessions SET cardCount = :cardCount, updatedAtMillis = :nowMillis WHERE id = :sessionId")
    suspend fun updateSessionCardCount(sessionId: String, cardCount: Long, nowMillis: Long)

    @Query("UPDATE local_study_sessions SET quizCount = :quizCount, updatedAtMillis = :nowMillis WHERE id = :sessionId")
    suspend fun updateSessionQuizCount(sessionId: String, quizCount: Long, nowMillis: Long)

    @Query("UPDATE local_study_sessions SET noteSectionsJson = :noteSectionsJson, updatedAtMillis = :nowMillis WHERE id = :sessionId")
    suspend fun updateSessionNoteSections(sessionId: String, noteSectionsJson: String, nowMillis: Long)

    @Query(
        """
        UPDATE local_quiz_questions
        SET status = :status,
            lastSelectedIndex = :lastSelectedIndex,
            attemptCount = :attemptCount,
            updatedAtMillis = :nowMillis
        WHERE id = :questionId
        """
    )
    suspend fun updateQuizAnswer(
        questionId: String,
        status: String,
        lastSelectedIndex: Long,
        attemptCount: Long,
        nowMillis: Long
    )

    @Query("UPDATE local_misconceptions SET resolved = :resolved, updatedAtMillis = :nowMillis WHERE id = :id")
    suspend fun updateMisconceptionResolved(id: String, resolved: Boolean, nowMillis: Long)

    @Query(
        """
        UPDATE local_misconceptions
        SET trapSummary = :trapSummary,
            correction = :correction,
            nextInquiry = :nextInquiry,
            updatedAtMillis = :nowMillis
        WHERE id = :id
        """
    )
    suspend fun updateMisconceptionContent(
        id: String,
        trapSummary: String,
        correction: String,
        nextInquiry: String,
        nowMillis: Long
    )

    @Query("DELETE FROM local_study_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: String)

    @Query("DELETE FROM local_flashcards WHERE sessionId = :sessionId")
    suspend fun deleteFlashcardsBySession(sessionId: String)

    @Query("DELETE FROM local_quiz_questions WHERE sessionId = :sessionId")
    suspend fun deleteQuizzesBySession(sessionId: String)

    @Query("DELETE FROM local_misconceptions WHERE sessionId = :sessionId")
    suspend fun deleteMisconceptionsBySession(sessionId: String)
}

@Database(
    entities = [
        LocalStudySessionEntity::class,
        LocalFlashcardEntity::class,
        LocalQuizQuestionEntity::class,
        LocalMisconceptionEntity::class,
        LocalFeynmanAttemptEntity::class,
        LocalDailyLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MoWuLocalDatabase : RoomDatabase() {
    abstract fun dao(): MoWuLocalDao

    companion object {
        @Volatile
        private var INSTANCE: MoWuLocalDatabase? = null

        fun getInstance(context: Context): MoWuLocalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MoWuLocalDatabase::class.java,
                    "mowu_local_study_db"
                ).fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
