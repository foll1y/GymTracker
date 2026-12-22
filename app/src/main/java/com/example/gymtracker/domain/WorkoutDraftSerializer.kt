package com.example.gymtracker.domain

import com.example.gymtracker.data.model.ExerciseType
import com.example.gymtracker.data.model.MuscleGroup
import org.json.JSONArray
import org.json.JSONObject

data class DraftSetPayload(
    val weight: String,
    val reps: String,
    val isCompleted: Boolean,
    val previousWeightKg: Float?,
    val previousReps: Int?
)

data class DraftExercisePayload(
    val exerciseId: Long,
    val exerciseName: String,
    val muscleGroup: MuscleGroup,
    val exerciseType: ExerciseType,
    val allTimeMaxWeightKg: Float,
    val isWeighted: Boolean,
    val progressionHint: String?,
    val progressionStatus: ProgressionStatus?,
    val sets: List<DraftSetPayload>
)

data class DraftWorkoutPayload(
    val dayId: Long?,
    val title: String,
    val startTimeEpochMillis: Long,
    val note: String,
    val exercises: List<DraftExercisePayload>
)

object WorkoutDraftSerializer {

    fun serialize(payload: DraftWorkoutPayload): String {
        val root = JSONObject().apply {
            payload.dayId?.let { put("dayId", it) }
            put("title", payload.title)
            put("startTimeEpochMillis", payload.startTimeEpochMillis)
            put("note", payload.note)
            val exArr = JSONArray()
            payload.exercises.forEach { ex ->
                val setsArr = JSONArray()
                ex.sets.forEach { set ->
                    setsArr.put(
                        JSONObject().apply {
                            put("weight", set.weight)
                            put("reps", set.reps)
                            put("isCompleted", set.isCompleted)
                            set.previousWeightKg?.let { put("prevW", it.toDouble()) }
                            set.previousReps?.let { put("prevR", it) }
                        }
                    )
                }
                exArr.put(
                    JSONObject().apply {
                        put("exerciseId", ex.exerciseId)
                        put("exerciseName", ex.exerciseName)
                        put("muscleGroup", ex.muscleGroup.name)
                        put("exerciseType", ex.exerciseType.name)
                        put("allTimeMaxWeightKg", ex.allTimeMaxWeightKg.toDouble())
                        put("isWeighted", ex.isWeighted)
                        ex.progressionHint?.let { put("progressionHint", it) }
                        ex.progressionStatus?.let { put("progressionStatus", it.name) }
                        put("sets", setsArr)
                    }
                )
            }
            put("exercises", exArr)
        }
        return root.toString()
    }

    fun deserialize(rawJson: String): DraftWorkoutPayload? {
        return runCatching {
            val root = JSONObject(rawJson)
            val dayId = if (root.has("dayId") && !root.isNull("dayId")) root.getLong("dayId") else null
            val title = root.optString("title", "Тренировка")
            val startTime = root.optLong("startTimeEpochMillis", System.currentTimeMillis())
            val note = root.optString("note", "")
            val exArr = root.optJSONArray("exercises") ?: JSONArray()
            val exercises = mutableListOf<DraftExercisePayload>()

            for (i in 0 until exArr.length()) {
                val obj = exArr.getJSONObject(i)
                val setsArr = obj.optJSONArray("sets") ?: JSONArray()
                val sets = mutableListOf<DraftSetPayload>()
                for (j in 0 until setsArr.length()) {
                    val sObj = setsArr.getJSONObject(j)
                    sets.add(
                        DraftSetPayload(
                            weight = sObj.optString("weight", ""),
                            reps = sObj.optString("reps", ""),
                            isCompleted = sObj.optBoolean("isCompleted", false),
                            previousWeightKg = if (sObj.has("prevW") && !sObj.isNull("prevW")) {
                                sObj.getDouble("prevW").toFloat()
                            } else null,
                            previousReps = if (sObj.has("prevR") && !sObj.isNull("prevR")) {
                                sObj.getInt("prevR")
                            } else null
                        )
                    )
                }
                exercises.add(
                    DraftExercisePayload(
                        exerciseId = obj.getLong("exerciseId"),
                        exerciseName = obj.optString("exerciseName", "Упражнение"),
                        muscleGroup = runCatching {
                            MuscleGroup.valueOf(obj.optString("muscleGroup", "CHEST"))
                        }.getOrDefault(MuscleGroup.CHEST),
                        exerciseType = runCatching {
                            ExerciseType.valueOf(obj.optString("exerciseType", "WEIGHT_AND_REPS"))
                        }.getOrDefault(ExerciseType.WEIGHT_AND_REPS),
                        allTimeMaxWeightKg = obj.optDouble("allTimeMaxWeightKg", 0.0).toFloat(),
                        isWeighted = obj.optBoolean("isWeighted", false),
                        progressionHint = obj.optString("progressionHint", "").takeIf { it.isNotBlank() },
                        progressionStatus = obj.optString("progressionStatus", "").takeIf { it.isNotBlank() }
                            ?.let { runCatching { ProgressionStatus.valueOf(it) }.getOrNull() },
                        sets = sets
                    )
                )
            }

            DraftWorkoutPayload(
                dayId = dayId,
                title = title,
                startTimeEpochMillis = startTime,
                note = note,
                exercises = exercises
            )
        }.getOrNull()
    }
}
