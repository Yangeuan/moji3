package com.example.widget

import android.content.Context
import com.example.data.model.DailyStudyLog
import com.example.data.model.Flashcard
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class WidgetFlashcardPreview(
    val topic: String,
    val front: String,
    val back: String
)

data class WidgetReviewSnapshot(
    val dueCount: Int,
    val masteredCount: Int,
    val totalCount: Int,
    val streakDays: Int,
    val cards: List<WidgetFlashcardPreview>,
    val currentIndex: Int,
    val showingAnswer: Boolean
)

/**
 * Lightweight SharedPreferences snapshot store backing the Warm Paper Home Screen Widget.
 * Contains only non-sensitive flashcard review summaries — never credentials or API keys.
 */
object MoWuWidgetSnapshotStore {
    private const val PREFS_NAME = "mowu_home_widget_snapshot"
    private const val KEY_DUE_COUNT = "due_count"
    private const val KEY_MASTERED_COUNT = "mastered_count"
    private const val KEY_TOTAL_COUNT = "total_count"
    private const val KEY_STREAK_DAYS = "streak_days"
    private const val KEY_CARDS_JSON = "cards_json"
    private const val KEY_CURRENT_INDEX = "current_index"
    private const val KEY_SHOWING_ANSWER = "showing_answer"

    fun updateFromData(
        context: Context,
        flashcards: List<Flashcard>,
        dailyLogs: List<DailyStudyLog>
    ) {
        val now = System.currentTimeMillis()
        val dueCards = flashcards.filter { it.nextReviewAtMillis <= now }
        val masteredCount = flashcards.count { it.repetitions >= 2L }
        val previewSource = (if (dueCards.isNotEmpty()) dueCards else flashcards).take(12)

        val arr = JSONArray()
        previewSource.forEach { c ->
            arr.put(
                JSONObject().apply {
                    put("topic", c.topic.ifBlank { "研习卡片" }.take(20))
                    put("front", c.front.trim().take(140))
                    put("back", c.back.trim().take(180))
                }
            )
        }

        val streak = computeStreakDays(dailyLogs)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prevIdx = prefs.getInt(KEY_CURRENT_INDEX, 0)
        val safeIdx = if (previewSource.isEmpty()) 0 else prevIdx.coerceIn(0, previewSource.lastIndex)

        prefs.edit()
            .putInt(KEY_DUE_COUNT, dueCards.size)
            .putInt(KEY_MASTERED_COUNT, masteredCount)
            .putInt(KEY_TOTAL_COUNT, flashcards.size)
            .putInt(KEY_STREAK_DAYS, streak)
            .putString(KEY_CARDS_JSON, arr.toString())
            .putInt(KEY_CURRENT_INDEX, safeIdx)
            .apply()

        MoWuReviewWidgetProvider.requestUpdateAll(context.applicationContext)
    }

    fun readSnapshot(context: Context): WidgetReviewSnapshot {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawCards = prefs.getString(KEY_CARDS_JSON, "[]").orEmpty()
        val cards = runCatching {
            val arr = JSONArray(rawCards)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val front = o.optString("front").trim()
                    if (front.isNotBlank()) {
                        add(
                            WidgetFlashcardPreview(
                                topic = o.optString("topic", "研习卡片"),
                                front = front,
                                back = o.optString("back")
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())

        val rawIndex = prefs.getInt(KEY_CURRENT_INDEX, 0)
        val safeIndex = if (cards.isEmpty()) 0 else rawIndex.coerceIn(0, cards.lastIndex)
        return WidgetReviewSnapshot(
            dueCount = prefs.getInt(KEY_DUE_COUNT, 0),
            masteredCount = prefs.getInt(KEY_MASTERED_COUNT, 0),
            totalCount = prefs.getInt(KEY_TOTAL_COUNT, 0),
            streakDays = prefs.getInt(KEY_STREAK_DAYS, 0),
            cards = cards,
            currentIndex = safeIndex,
            showingAnswer = prefs.getBoolean(KEY_SHOWING_ANSWER, false)
        )
    }

    fun cycleNextCard(context: Context) {
        val snap = readSnapshot(context)
        if (snap.cards.isEmpty()) return
        val nextIdx = (snap.currentIndex + 1) % snap.cards.size
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_CURRENT_INDEX, nextIdx)
            .putBoolean(KEY_SHOWING_ANSWER, false)
            .apply()
    }

    fun toggleAnswer(context: Context) {
        val snap = readSnapshot(context)
        if (snap.cards.isEmpty()) return
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHOWING_ANSWER, !snap.showingAnswer)
            .apply()
    }

    private fun computeStreakDays(dailyLogs: List<DailyStudyLog>): Int {
        if (dailyLogs.isEmpty()) return 0
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val activeDates = dailyLogs
            .filter { it.activityCount > 0L }
            .map { it.dateKey.ifBlank { it.id } }
            .toSet()
        val cal = Calendar.getInstance()
        var streak = 0
        for (offset in 0 until 60) {
            val c = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -offset) }
            val key = fmt.format(Date(c.timeInMillis))
            if (key in activeDates) {
                streak++
            } else if (offset > 0) {
                break
            }
        }
        return streak
    }
}
