package com.example.gymtracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ReminderDecisionEngineTest {

    @Test
    fun goalAlreadyMet_doesNotNotify() {
        val wed = LocalDate.of(2026, 12, 16) // Wednesday
        val workouts = setOf(
            LocalDate.of(2026, 12, 14), // Mon
            LocalDate.of(2026, 12, 15), // Tue
            LocalDate.of(2026, 12, 16)  // Wed
        )
        val decision = ReminderDecisionEngine.evaluate(workouts, today = wed, weeklyGoal = 3)
        assertFalse(decision.shouldNotify)
        assertEquals(3, decision.doneThisWeek)
    }

    @Test
    fun trainedToday_doesNotNotify() {
        val tue = LocalDate.of(2026, 12, 15)
        val decision = ReminderDecisionEngine.evaluate(setOf(tue), today = tue, weeklyGoal = 3)
        assertFalse(decision.shouldNotify)
    }

    @Test
    fun restedEnoughForGoal3_notifiesWithPlanName() {
        val wed = LocalDate.of(2026, 12, 16)
        val mon = LocalDate.of(2026, 12, 14) // 2 days ago
        val decision = ReminderDecisionEngine.evaluate(
            workoutDates = setOf(mon),
            today = wed,
            weeklyGoal = 3,
            nextDayName = "День 2 — Спина"
        )
        assertTrue(decision.shouldNotify)
        assertTrue(decision.body.contains("1 из 3"))
        assertTrue(decision.body.contains("День 2 — Спина"))
    }

    @Test
    fun trainedYesterdayWithGoal3AndPlentyOfDaysLeft_staysSilent() {
        val tue = LocalDate.of(2026, 12, 15)
        val mon = LocalDate.of(2026, 12, 14)
        val decision = ReminderDecisionEngine.evaluate(setOf(mon), today = tue, weeklyGoal = 3)
        assertFalse(decision.shouldNotify)
    }

    @Test
    fun weekendCatchUp_notifiesEvenIfTrainedYesterday() {
        val sat = LocalDate.of(2026, 12, 19)
        val fri = LocalDate.of(2026, 12, 18) // only 1 done, 2 needed, 2 days left (Sat & Sun)
        val decision = ReminderDecisionEngine.evaluate(setOf(fri), today = sat, weeklyGoal = 3)
        assertTrue(decision.shouldNotify)
    }
}
