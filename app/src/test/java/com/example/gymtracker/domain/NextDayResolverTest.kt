package com.example.gymtracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NextDayResolverTest {

    private val days = listOf(
        PlanDayRef(dayId = 10L, name = "День 1 — Грудь", exerciseIds = setOf(1L, 2L, 3L)),
        PlanDayRef(dayId = 20L, name = "День 2 — Спина", exerciseIds = setOf(4L, 5L, 6L)),
        PlanDayRef(dayId = 30L, name = "День 3 — Ноги", exerciseIds = setOf(7L, 8L, 9L))
    )

    @Test
    fun emptyDays_returnsNull() {
        assertNull(NextDayResolver.resolveNextDay(emptyList(), emptyList()))
    }

    @Test
    fun emptyHistory_returnsFirstDay() {
        assertEquals(10L, NextDayResolver.resolveNextDay(days, emptyList())?.dayId)
    }

    @Test
    fun exactProgramDayIdMatch_advancesAndWrapsAround() {
        val afterDay1 = NextDayResolver.resolveNextDay(days, listOf(PastWorkoutRef(10L, emptySet())))
        assertEquals(20L, afterDay1?.dayId)

        val afterDay3 = NextDayResolver.resolveNextDay(days, listOf(PastWorkoutRef(30L, emptySet())))
        assertEquals(10L, afterDay3?.dayId)
    }

    @Test
    fun freeWorkoutInBetween_doesNotResetRotationToDay1() {
        val history = listOf(
            PastWorkoutRef(programDayId = null, exerciseIds = setOf(99L)), // free workout
            PastWorkoutRef(programDayId = 20L, exerciseIds = setOf(4L, 5L)) // Day 2
        )
        assertEquals(30L, NextDayResolver.resolveNextDay(days, history)?.dayId)
    }

    @Test
    fun exerciseOverlapFallback_matchesOlderWorkoutWithoutProgramDayId() {
        val history = listOf(
            PastWorkoutRef(programDayId = null, exerciseIds = setOf(100L)), // unmatched free workout
            PastWorkoutRef(programDayId = null, exerciseIds = setOf(4L, 6L)) // 2 of 3 Day 2 exercises
        )
        assertEquals(30L, NextDayResolver.resolveNextDay(days, history)?.dayId)
    }
}
