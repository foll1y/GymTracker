package com.example.gymtracker.domain

import com.example.gymtracker.data.model.ExerciseType
import com.example.gymtracker.data.model.MuscleGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WorkoutDraftSerializerTest {

    @Test
    fun serializeAndDeserialize_roundtripsAllFields() {
        val original = DraftWorkoutPayload(
            dayId = 42L,
            title = "День 1 — Верх",
            startTimeEpochMillis = 1700000000000L,
            note = "Хороший настрой",
            exercises = listOf(
                DraftExercisePayload(
                    exerciseId = 7L,
                    exerciseName = "Жим штанги лёжа",
                    muscleGroup = MuscleGroup.CHEST,
                    exerciseType = ExerciseType.WEIGHT_AND_REPS,
                    allTimeMaxWeightKg = 100f,
                    isWeighted = false,
                    progressionHint = "82.5 кг × 8 • +2.5 кг",
                    progressionStatus = ProgressionStatus.INCREASE,
                    sets = listOf(
                        DraftSetPayload("80", "8", true, 77.5f, 10),
                        DraftSetPayload("82.5", "8", false, null, null)
                    )
                )
            )
        )

        val json = WorkoutDraftSerializer.serialize(original)
        val restored = WorkoutDraftSerializer.deserialize(json)

        assertNotNull(restored)
        assertEquals(42L, restored!!.dayId)
        assertEquals("День 1 — Верх", restored.title)
        assertEquals(1700000000000L, restored.startTimeEpochMillis)
        assertEquals("Хороший настрой", restored.note)
        assertEquals(1, restored.exercises.size)

        val ex = restored.exercises[0]
        assertEquals(7L, ex.exerciseId)
        assertEquals(MuscleGroup.CHEST, ex.muscleGroup)
        assertEquals(ProgressionStatus.INCREASE, ex.progressionStatus)
        assertEquals("82.5 кг × 8 • +2.5 кг", ex.progressionHint)
        assertEquals(2, ex.sets.size)
        assertEquals(77.5f, ex.sets[0].previousWeightKg!!, 0.01f)
        assertEquals(10, ex.sets[0].previousReps)
        assertNull(ex.sets[1].previousWeightKg)
    }

    @Test
    fun deserialize_corruptedJsonReturnsNull() {
        assertNull(WorkoutDraftSerializer.deserialize("{not valid json"))
    }
}
