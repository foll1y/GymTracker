package com.example.gymtracker.domain

import com.example.gymtracker.data.local.ExerciseEntity
import com.example.gymtracker.data.model.MuscleGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmPlanParserTest {

    private val catalog = listOf(
        ExerciseEntity(id = 1, name = "Жим штанги лёжа", muscleGroup = MuscleGroup.CHEST),
        ExerciseEntity(id = 2, name = "Тяга верхнего блока широким хватом", muscleGroup = MuscleGroup.BACK),
        ExerciseEntity(id = 3, name = "Приседания со штангой", muscleGroup = MuscleGroup.LEGS)
    )

    @Test
    fun parseStructuredRussianPlan_matchesCatalogExercises() {
        val input = """
            ПРОГРАММА: Верх / Низ
            ОПИСАНИЕ: Базовый сплит
            ДЕНЬ: День 1 — Верх
            - Жим штанги лежа | 4x8-10 | 80
            - Тяга верхнего блока широким хватом | 3x10-12 | 55
            ДЕНЬ: День 2 — Низ
            - Приседания со штангой | 4x6-8 | 100
        """.trimIndent()

        val plan = LlmPlanParser.parse(input, catalog)
        assertEquals("Верх / Низ", plan.title)
        assertEquals("Базовый сплит", plan.description)
        assertEquals(2, plan.days.size)
        assertEquals(2, plan.days[0].exercises.size)

        val bench = plan.days[0].exercises[0]
        assertTrue(bench.isMatched)
        assertEquals(1L, bench.matchedExercise?.id)
        assertEquals(4, bench.targetSets)
        assertEquals("8-10", bench.targetReps)
        assertEquals(80f, bench.targetWeightKg)
    }

    @Test
    fun parseJsonPlan_parsesDaysAndExercises() {
        val json = """
            ```json
            {
              "title": "Full Body",
              "description": "3 дня в неделю",
              "days": [
                {
                  "name": "День A",
                  "exercises": [
                    {"name": "Жим штанги лёжа", "sets": 3, "reps": "8-10", "weightKg": 75}
                  ]
                }
              ]
            }
            ```
        """.trimIndent()

        val plan = LlmPlanParser.parse(json, catalog)
        assertEquals("Full Body", plan.title)
        assertEquals(1, plan.days.size)
        val ex = plan.days[0].exercises[0]
        assertNotNull(ex.matchedExercise)
        assertEquals(75f, ex.targetWeightKg)
    }
}
