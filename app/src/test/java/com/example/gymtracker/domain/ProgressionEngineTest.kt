package com.example.gymtracker.domain

import com.example.gymtracker.data.local.RawHistoryEntry
import com.example.gymtracker.data.model.ExerciseType
import com.example.gymtracker.data.model.MuscleGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ProgressionEngineTest {

    @Test
    fun firstTimeHittingTopOfRange_consolidatesWeightInsteadOfJumping() {
        val history = listOf(
            RawHistoryEntry(dateEpochMillis = 2000L, weightKg = 70f, reps = 12),
            RawHistoryEntry(dateEpochMillis = 2000L, weightKg = 70f, reps = 12),
            RawHistoryEntry(dateEpochMillis = 2000L, weightKg = 70f, reps = 12),
            RawHistoryEntry(dateEpochMillis = 1000L, weightKg = 70f, reps = 11),
            RawHistoryEntry(dateEpochMillis = 1000L, weightKg = 70f, reps = 10)
        )

        val rec = ProgressionEngine.recommend(history, "8-12", "Штанга", MuscleGroup.CHEST, ExerciseType.WEIGHT_AND_REPS)
        assertNotNull(rec)
        assertEquals(ProgressionStatus.CONSOLIDATE, rec!!.status)
        assertEquals(70f, rec.suggestedWeightKg, 0.01f)
        assertEquals(12, rec.suggestedReps)
    }

    @Test
    fun twoConsecutiveSessionsAtTopOfRange_increasesWeightSmoothly() {
        val history = listOf(
            RawHistoryEntry(dateEpochMillis = 2000L, weightKg = 70f, reps = 12),
            RawHistoryEntry(dateEpochMillis = 2000L, weightKg = 70f, reps = 12),
            RawHistoryEntry(dateEpochMillis = 1000L, weightKg = 70f, reps = 12),
            RawHistoryEntry(dateEpochMillis = 1000L, weightKg = 70f, reps = 12)
        )

        val rec = ProgressionEngine.recommend(history, "8-12", "Штанга", MuscleGroup.CHEST, ExerciseType.WEIGHT_AND_REPS)
        assertNotNull(rec)
        assertEquals(ProgressionStatus.INCREASE, rec!!.status)
        assertEquals(72.5f, rec.suggestedWeightKg, 0.01f)
        assertEquals(8, rec.suggestedReps)
    }

    @Test
    fun singleHardSessionBelowMin_doesNotDeload() {
        val history = listOf(
            RawHistoryEntry(dateEpochMillis = 2000L, weightKg = 70f, reps = 6),
            RawHistoryEntry(dateEpochMillis = 2000L, weightKg = 70f, reps = 7),
            RawHistoryEntry(dateEpochMillis = 1000L, weightKg = 70f, reps = 10),
            RawHistoryEntry(dateEpochMillis = 1000L, weightKg = 70f, reps = 9)
        )

        val rec = ProgressionEngine.recommend(history, "8-12", "Штанга", MuscleGroup.CHEST, ExerciseType.WEIGHT_AND_REPS)
        assertNotNull(rec)
        assertEquals(ProgressionStatus.BUILD_REPS, rec!!.status)
        assertEquals(70f, rec.suggestedWeightKg, 0.01f)
    }

    @Test
    fun twoConsecutiveSessionsBelowMin_suggestsGentleDeload() {
        val history = listOf(
            RawHistoryEntry(dateEpochMillis = 2000L, weightKg = 70f, reps = 6),
            RawHistoryEntry(dateEpochMillis = 2000L, weightKg = 70f, reps = 6),
            RawHistoryEntry(dateEpochMillis = 1000L, weightKg = 70f, reps = 7),
            RawHistoryEntry(dateEpochMillis = 1000L, weightKg = 70f, reps = 6)
        )

        val rec = ProgressionEngine.recommend(history, "8-12", "Штанга", MuscleGroup.CHEST, ExerciseType.WEIGHT_AND_REPS)
        assertNotNull(rec)
        assertEquals(ProgressionStatus.DELOAD, rec!!.status)
        assertEquals(67.5f, rec.suggestedWeightKg, 0.01f)
    }

    @Test
    fun repRangeShift_recalculatesFromAverage1RM() {
        val history = listOf(
            RawHistoryEntry(dateEpochMillis = 2000L, weightKg = 60f, reps = 15),
            RawHistoryEntry(dateEpochMillis = 1000L, weightKg = 60f, reps = 15)
        )

        val rec = ProgressionEngine.recommend(history, "6-8", "Штанга", MuscleGroup.CHEST, ExerciseType.WEIGHT_AND_REPS)
        assertNotNull(rec)
        assertEquals(ProgressionStatus.REP_RANGE_SHIFT, rec!!.status)
        // 1RM = 60 * 1.5 = 90 -> for 7 reps: 90 / (1 + 7/30) = 72.97 -> rounded down to 2.5 step = 72.5
        assertEquals(72.5f, rec.suggestedWeightKg, 0.01f)
    }
}
