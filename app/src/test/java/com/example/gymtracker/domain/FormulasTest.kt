package com.example.gymtracker.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class FormulasTest {

    @Test
    fun calculate1RM_handlesEdgeCasesAndEpleyFormula() {
        assertEquals(0f, Formulas.calculate1RM(0f, 10), 0.01f)
        assertEquals(0f, Formulas.calculate1RM(100f, 0), 0.01f)
        assertEquals(100f, Formulas.calculate1RM(100f, 1), 0.01f)
        // 100 * (1 + 10/30) = 133.33 -> 133.3
        assertEquals(133.3f, Formulas.calculate1RM(100f, 10), 0.05f)
    }

    @Test
    fun calculateStreak_respectsRestDaysAndBreaksAfterGap() {
        val today = 20_000L
        // Workouts on today, -2d, -5d (gap 3d), -12d (gap 7d -> breaks)
        val days = listOf(today, today - 2, today - 5, today - 12)
        assertEquals(3, Formulas.calculateStreak(days, todayEpochDay = today))

        // Last workout 6 days ago -> streak broken
        assertEquals(0, Formulas.calculateStreak(listOf(today - 6, today - 8), todayEpochDay = today))
    }

    @Test
    fun calculateStreakFromDates_usesLocalDatesDirectly() {
        val today = LocalDate.of(2026, 12, 22)
        val dates = listOf(
            LocalDate.of(2026, 12, 22),
            LocalDate.of(2026, 12, 20),
            LocalDate.of(2026, 12, 17),
            LocalDate.of(2026, 12, 10)
        )
        assertEquals(3, Formulas.calculateStreakFromDates(dates, today = today))
    }

    @Test
    fun formattingHelpers_formatCleanly() {
        assertEquals("80", Formulas.formatNumber(80.0f))
        assertEquals("82.5", Formulas.formatNumber(82.5f))
        assertEquals("82.5 кг", Formulas.formatWeightKg(82.5f))
        assertEquals("01:30", Formulas.formatElapsed(90L))
        assertEquals("1:05:02", Formulas.formatElapsed(3902L))
    }
}
