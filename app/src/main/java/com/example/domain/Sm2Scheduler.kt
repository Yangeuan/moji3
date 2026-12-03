package com.example.domain

import com.example.data.model.Flashcard
import kotlin.math.roundToLong

enum class ReviewRating(val label: String, val quality: Int) {
    AGAIN("遗忘", 1),
    HARD("困难", 3),
    GOOD("良好", 4),
    EASY("轻松", 5)
}

data class Sm2Update(
    val easeFactor: Double,
    val intervalDays: Long,
    val repetitions: Long,
    val nextReviewAtMillis: Long
)

object Sm2Scheduler {
    private const val DAY_MILLIS = 24L * 60L * 60L * 1000L
    private const val TEN_MINUTES_MILLIS = 10L * 60L * 1000L

    fun calculateNext(
        card: Flashcard,
        rating: ReviewRating,
        nowMillis: Long = System.currentTimeMillis()
    ): Sm2Update {
        val q = rating.quality
        val currentEf = card.easeFactor.coerceIn(1.3, 3.5)
        val currentReps = card.repetitions.coerceAtLeast(0L)
        val currentInterval = card.intervalDays.coerceAtLeast(0L)

        var nextEf = currentEf + (0.1 - (5 - q) * (0.08 + (5 - q) * 0.02))
        if (rating == ReviewRating.EASY) {
            nextEf += 0.1
        }
        nextEf = nextEf.coerceIn(1.3, 3.5)

        val (nextReps, nextInterval, nextReviewMillis) = when (rating) {
            ReviewRating.AGAIN -> {
                Triple(0L, 0L, nowMillis + TEN_MINUTES_MILLIS)
            }
            ReviewRating.HARD -> {
                val interval = when {
                    currentReps == 0L -> 1L
                    currentInterval <= 1L -> 2L
                    else -> (currentInterval * 1.2).roundToLong().coerceAtLeast(currentInterval + 1L)
                }.coerceIn(1L, 3650L)
                Triple((currentReps + 1L).coerceAtMost(10000L), interval, nowMillis + interval * DAY_MILLIS)
            }
            ReviewRating.GOOD -> {
                val interval = when {
                    currentReps == 0L -> 1L
                    currentReps == 1L -> 6L
                    else -> (currentInterval * nextEf).roundToLong().coerceAtLeast(currentInterval + 1L)
                }.coerceIn(1L, 3650L)
                Triple((currentReps + 1L).coerceAtMost(10000L), interval, nowMillis + interval * DAY_MILLIS)
            }
            ReviewRating.EASY -> {
                val interval = when {
                    currentReps == 0L -> 4L
                    currentReps == 1L -> 10L
                    else -> (currentInterval * nextEf * 1.3).roundToLong().coerceAtLeast(currentInterval + 2L)
                }.coerceIn(1L, 3650L)
                Triple((currentReps + 1L).coerceAtMost(10000L), interval, nowMillis + interval * DAY_MILLIS)
            }
        }

        return Sm2Update(
            easeFactor = (nextEf * 100.0).roundToLong() / 100.0,
            intervalDays = nextInterval,
            repetitions = nextReps,
            nextReviewAtMillis = nextReviewMillis
        )
    }

    fun previewIntervalLabel(card: Flashcard, rating: ReviewRating): String {
        val result = calculateNext(card, rating)
        return when {
            rating == ReviewRating.AGAIN -> "10 分钟后"
            result.intervalDays == 1L -> "1 天后"
            result.intervalDays < 30L -> "${result.intervalDays} 天后"
            else -> "${(result.intervalDays / 30.0).roundToLong()} 个月后"
        }
    }
}
