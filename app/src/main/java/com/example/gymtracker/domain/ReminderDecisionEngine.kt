package com.example.gymtracker.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

data class ReminderDecision(
    val shouldNotify: Boolean,
    val doneThisWeek: Int,
    val weeklyGoal: Int,
    val title: String = "",
    val body: String = ""
)

object ReminderDecisionEngine {

    /**
     * Умное решение о напоминании по темпу текущей недели (Пн..Вс):
     * - Молчит, если цель на неделю уже выполнена.
     * - Молчит, если сегодня уже была тренировка.
     * - Напоминает, если:
     *   a) осталось впритык дней до конца недели, чтобы успеть закрыть цель, ИЛИ
     *   b) прошло достаточно дней отдыха с последней тренировки (примерно 7 / goal).
     */
    fun evaluate(
        workoutDates: Set<LocalDate>,
        today: LocalDate,
        weeklyGoal: Int,
        nextDayName: String? = null
    ): ReminderDecision {
        val goal = weeklyGoal.coerceIn(1, 7)
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekEnd = weekStart.plusDays(6)

        val doneThisWeek = workoutDates.count { !it.isBefore(weekStart) && !it.isAfter(today) }

        if (doneThisWeek >= goal) {
            return ReminderDecision(shouldNotify = false, doneThisWeek = doneThisWeek, weeklyGoal = goal)
        }
        if (today in workoutDates) {
            return ReminderDecision(shouldNotify = false, doneThisWeek = doneThisWeek, weeklyGoal = goal)
        }

        val remainingNeeded = goal - doneThisWeek
        val daysLeftIncludingToday = ChronoUnit.DAYS.between(today, weekEnd).toInt() + 1

        val lastWorkoutBeforeToday = workoutDates.filter { it.isBefore(today) }.maxOrNull()
        val daysSinceLast = lastWorkoutBeforeToday?.let {
            ChronoUnit.DAYS.between(it, today).toInt()
        } ?: Int.MAX_VALUE

        // Оптимальный интервал между тренировками (например: цель 3 -> каждые 2 дня, цель 2 -> каждые 3 дня)
        val targetGapDays = when {
            goal >= 5 -> 1
            goal == 4 -> 2
            goal == 3 -> 2
            goal == 2 -> 3
            else -> 5
        }

        val mustTrainToFinishWeek = daysLeftIncludingToday <= remainingNeeded
        val restedEnough = daysSinceLast >= targetGapDays

        if (!mustTrainToFinishWeek && !restedEnough) {
            return ReminderDecision(shouldNotify = false, doneThisWeek = doneThisWeek, weeklyGoal = goal)
        }

        val title = if (mustTrainToFinishWeek) {
            "Пора в зал — закроем цель недели!"
        } else {
            "Время для тренировки"
        }
        val body = buildString {
            append("На этой неделе: $doneThisWeek из $goal.")
            if (!nextDayName.isNullOrBlank()) {
                append(" По плану: $nextDayName")
            }
        }

        return ReminderDecision(
            shouldNotify = true,
            doneThisWeek = doneThisWeek,
            weeklyGoal = goal,
            title = title,
            body = body
        )
    }
}
