package com.example.gymtracker.domain

import java.time.LocalDate
import kotlin.math.roundToInt

object Formulas {

    /**
     * Расчёт 1ПМ по формуле Эпли.
     */
    fun calculate1RM(weightKg: Float, reps: Int): Float {
        if (reps <= 0 || weightKg <= 0f) return 0f
        if (reps == 1) return roundOneDecimal(weightKg)
        return roundOneDecimal(weightKg * (1f + reps / 30f))
    }

    /**
     * Серия тренировок с учётом дней отдыха (до 4 дней между тренировками).
     */
    fun calculateStreak(
        workoutDatesEpochDays: List<Long>,
        todayEpochDay: Long = LocalDate.now().toEpochDay()
    ): Int {
        if (workoutDatesEpochDays.isEmpty()) return 0
        val sortedDays = workoutDatesEpochDays.distinct().sortedDescending()
        val latestDay = sortedDays.first()

        if (todayEpochDay - latestDay > 4L) return 0

        var streak = 1
        var prev = latestDay
        for (i in 1 until sortedDays.size) {
            val day = sortedDays[i]
            val gap = prev - day
            if (gap in 1L..4L) {
                streak++
                prev = day
            } else if (gap > 4L) {
                break
            }
        }
        return streak
    }

    fun calculateStreakFromDates(
        workoutDates: Collection<LocalDate>,
        today: LocalDate = LocalDate.now()
    ): Int = calculateStreak(
        workoutDatesEpochDays = workoutDates.map { it.toEpochDay() },
        todayEpochDay = today.toEpochDay()
    )

    fun roundOneDecimal(value: Float): Float = (value * 10f).roundToInt() / 10f

    fun formatNumber(value: Float): String {
        val rounded = roundOneDecimal(value)
        return if (rounded % 1f == 0f) rounded.toInt().toString() else rounded.toString()
    }

    fun formatWeightKg(weightKg: Float): String = "${formatNumber(weightKg)} кг"

    fun formatElapsed(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600
        val mins = (safe % 3600) / 60
        val secs = safe % 60
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format("%02d:%02d", mins, secs)
        }
    }
}
