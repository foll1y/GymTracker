package com.example.gymtracker.data.backup

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCompatibilityTest {

    @Test
    fun collectReferencedExerciseNames_filtersOutUnusedV2Duplicates() {
        val v2BackupJson = """
            {
              "version": 3,
              "exercises": [
                {"name": "Жим штанги лёжа", "muscleGroup": "CHEST", "isCustom": false},
                {"name": "Жим штанги лёжа дроп-сет вариация", "muscleGroup": "CHEST", "isCustom": false}
              ],
              "programs": [
                {
                  "title": "Сплит",
                  "days": [
                    {
                      "name": "День 1",
                      "exercises": [
                        {"exerciseName": "Жим штанги лёжа", "targetSets": 4, "targetReps": "8-10"}
                      ]
                    }
                  ]
                }
              ],
              "workouts": [
                {
                  "dateEpochMillis": 1700000000000,
                  "exercises": [
                    {
                      "exerciseName": "Подтягивания",
                      "muscleGroup": "BACK",
                      "sets": [{"weightKg": 0, "reps": 10, "setType": "NORMAL"}]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val referenced = BackupManager.collectReferencedExerciseNames(JSONObject(v2BackupJson))
        assertEquals(2, referenced.size)
        assertTrue("жим штанги лёжа" in referenced)
        assertTrue("подтягивания" in referenced)
        assertFalse("жим штанги лёжа дроп-сет вариация" in referenced)
    }
}
