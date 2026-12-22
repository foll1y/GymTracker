package com.example.gymtracker.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.example.gymtracker.data.local.*
import com.example.gymtracker.data.model.ExerciseType
import com.example.gymtracker.data.model.MuscleGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

data class BackupImportSummary(
    val importedWorkouts: Int,
    val importedPrograms: Int
)

@Singleton
class BackupManager @Inject constructor(
    private val database: AppDatabase
) {
    suspend fun exportBackup(context: Context, uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val exercises = database.exerciseDao().getAllExercises().first()
            val programs = database.programDao().getAllProgramsWithDays().first()
            val workouts = database.workoutDao().getAllWorkouts().first()

            val json = buildExportJson(exercises, programs, workouts)
            context.contentResolver.openOutputStream(uri)?.use { os ->
                os.write(json.toByteArray(Charsets.UTF_8))
            } ?: return@withContext Result.failure(Exception("Не удалось открыть файл для записи"))

            Result.success(workouts.size)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun importBackup(context: Context, uri: Uri): Result<BackupImportSummary> = withContext(Dispatchers.IO) {
        try {
            val rawJson = context.contentResolver.openInputStream(uri)?.use { input ->
                input.bufferedReader(Charsets.UTF_8).readText()
            } ?: return@withContext Result.failure(Exception("Не удалось прочитать файл бэкапа"))

            val summary = importFromJson(rawJson)
            Result.success(summary)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal suspend fun importFromJson(rawJson: String): BackupImportSummary = database.withTransaction {
        val root = JSONObject(rawJson)

        // Собираем имена упражнений, реально используемых в программах и тренировках бэкапа,
        // чтобы при импорте старого v2-бэкапа не замусорить базу 700 неиспользуемыми дублями.
        val referencedNames = collectReferencedExerciseNames(root)

        val existingExercises = database.exerciseDao().getAllExercises().first()
            .associateBy { it.name.lowercase().trim() }
            .toMutableMap()

        val exercisesJson = root.optJSONArray("exercises") ?: JSONArray()
        for (i in 0 until exercisesJson.length()) {
            val exObj = exercisesJson.getJSONObject(i)
            val name = exObj.optString("name", "").trim()
            if (name.isEmpty()) continue
            val key = name.lowercase()
            val isCustom = exObj.optBoolean("isCustom", false)
            if (key in existingExercises) {
                if (exObj.optBoolean("isFavorite", false)) {
                    database.exerciseDao().setFavorite(existingExercises[key]!!.id, true)
                }
                continue
            }
            if (!isCustom && key !in referencedNames) continue

            val entity = ExerciseEntity(
                name = name,
                nameEn = exObj.optString("nameEn", ""),
                muscleGroup = runCatching {
                    MuscleGroup.valueOf(exObj.optString("muscleGroup", "CHEST"))
                }.getOrDefault(MuscleGroup.CHEST),
                exerciseType = runCatching {
                    ExerciseType.valueOf(exObj.optString("exerciseType", "WEIGHT_AND_REPS"))
                }.getOrDefault(ExerciseType.WEIGHT_AND_REPS),
                equipment = exObj.optString("equipment", ""),
                setupTip = exObj.optString("setupTip", ""),
                executionTip = exObj.optString("executionTip", ""),
                mistakeTip = exObj.optString("mistakeTip", ""),
                imagePath = exObj.optString("imagePath", ""),
                isCustom = isCustom,
                isFavorite = exObj.optBoolean("isFavorite", false)
            )
            val id = database.exerciseDao().insert(entity)
            existingExercises[key] = entity.copy(id = id)
        }

        val existingPrograms = database.programDao().getAllProgramsWithDays().first()
        val existingProgramTitles = existingPrograms.map { it.program.title.lowercase().trim() }.toMutableSet()
        var hasAnyActiveProgram = existingPrograms.any { it.program.isActive }

        var importedPrograms = 0
        val programsJson = root.optJSONArray("programs") ?: JSONArray()
        for (p in 0 until programsJson.length()) {
            val pObj = programsJson.getJSONObject(p)
            val title = pObj.optString("title", "").trim()
            if (title.isEmpty() || title.lowercase() in existingProgramTitles) continue
            existingProgramTitles.add(title.lowercase())

            val isActive = pObj.optBoolean("isActive", false) && !hasAnyActiveProgram
            if (isActive) {
                hasAnyActiveProgram = true
            }
            val programId = database.programDao().insertProgram(
                ProgramEntity(
                    title = title,
                    description = pObj.optString("description", ""),
                    isActive = isActive
                )
            )

            val daysJson = pObj.optJSONArray("days") ?: JSONArray()
            for (d in 0 until daysJson.length()) {
                val dObj = daysJson.getJSONObject(d)
                val dayId = database.programDao().insertProgramDay(
                    ProgramDayEntity(
                        programId = programId,
                        name = dObj.optString("name", "День ${d + 1}"),
                        orderIndex = dObj.optInt("orderIndex", d)
                    )
                )
                val planExJson = dObj.optJSONArray("exercises") ?: JSONArray()
                for (e in 0 until planExJson.length()) {
                    val peObj = planExJson.getJSONObject(e)
                    val exName = peObj.optString("exerciseName", "").trim()
                    if (exName.isEmpty()) continue
                    val ex = existingExercises[exName.lowercase()] ?: run {
                        val created = ExerciseEntity(name = exName, muscleGroup = MuscleGroup.CHEST, isCustom = true)
                        val newId = database.exerciseDao().insert(created)
                        created.copy(id = newId).also { existingExercises[exName.lowercase()] = it }
                    }
                    database.programDao().insertProgramDayExercise(
                        ProgramDayExerciseEntity(
                            dayId = dayId,
                            exerciseId = ex.id,
                            orderIndex = peObj.optInt("orderIndex", e),
                            targetSets = peObj.optInt("targetSets", 3).coerceIn(1, 15),
                            targetReps = peObj.optString("targetReps", "8-12"),
                            targetWeightKg = if (peObj.has("targetWeightKg") && !peObj.isNull("targetWeightKg")) {
                                peObj.optDouble("targetWeightKg", 0.0).toFloat().takeIf { it > 0f }
                            } else null
                        )
                    )
                }
            }
            importedPrograms++
        }

        val existingTimestamps = database.workoutDao().getAllWorkouts().first()
            .map { it.workout.dateEpochMillis }
            .toMutableSet()

        var importedWorkouts = 0
        val workoutsJson = root.optJSONArray("workouts") ?: JSONArray()
        for (i in 0 until workoutsJson.length()) {
            val wObj = workoutsJson.getJSONObject(i)
            val date = wObj.optLong("dateEpochMillis", 0L)
            if (date <= 0L || date in existingTimestamps) continue
            existingTimestamps.add(date)

            val workoutId = database.workoutDao().insertWorkout(
                WorkoutEntity(
                    title = wObj.optString("title", ""),
                    dateEpochMillis = date,
                    durationMinutes = wObj.optInt("durationMinutes", 0),
                    note = wObj.optString("note", ""),
                    startTimeEpochMillis = wObj.optLong("startTimeEpochMillis", 0L),
                    endTimeEpochMillis = wObj.optLong("endTimeEpochMillis", 0L),
                    avgHeartRate = if (wObj.has("avgHeartRate") && !wObj.isNull("avgHeartRate")) wObj.getInt("avgHeartRate") else null,
                    maxHeartRate = if (wObj.has("maxHeartRate") && !wObj.isNull("maxHeartRate")) wObj.getInt("maxHeartRate") else null,
                    activeCalories = if (wObj.has("activeCalories") && !wObj.isNull("activeCalories")) wObj.getInt("activeCalories") else null
                )
            )

            val exListJson = wObj.optJSONArray("exercises") ?: JSONArray()
            for (j in 0 until exListJson.length()) {
                val exItem = exListJson.getJSONObject(j)
                val exName = exItem.optString("exerciseName", "").trim()
                if (exName.isEmpty()) continue

                val exerciseEntity = existingExercises[exName.lowercase()] ?: run {
                    val group = runCatching {
                        MuscleGroup.valueOf(exItem.optString("muscleGroup", "CHEST"))
                    }.getOrDefault(MuscleGroup.CHEST)
                    val created = ExerciseEntity(name = exName, muscleGroup = group, isCustom = true)
                    val id = database.exerciseDao().insert(created)
                    created.copy(id = id).also { existingExercises[exName.lowercase()] = it }
                }

                val weId = database.workoutDao().insertWorkoutExercise(
                    WorkoutExerciseEntity(
                        workoutId = workoutId,
                        exerciseId = exerciseEntity.id,
                        orderIndex = exItem.optInt("orderIndex", j)
                    )
                )

                val setsJson = exItem.optJSONArray("sets") ?: JSONArray()
                val setsList = mutableListOf<SetEntryEntity>()
                for (k in 0 until setsJson.length()) {
                    val sObj = setsJson.getJSONObject(k)
                    // Пропускаем разминочные сеты из старых бэкапов только если они пустые
                    val weight = sObj.optDouble("weightKg", 0.0).toFloat()
                    val reps = sObj.optInt("reps", 0)
                    if (weight <= 0f && reps <= 0) continue
                    setsList.add(
                        SetEntryEntity(
                            workoutExerciseId = weId,
                            weightKg = weight,
                            reps = reps,
                            orderIndex = sObj.optInt("orderIndex", k),
                            isCompleted = sObj.optBoolean("isCompleted", true)
                        )
                    )
                }
                if (setsList.isNotEmpty()) {
                    database.workoutDao().insertSets(setsList)
                }
            }
            importedWorkouts++
        }

        BackupImportSummary(
            importedWorkouts = importedWorkouts,
            importedPrograms = importedPrograms
        )
    }

    companion object {
        fun collectReferencedExerciseNames(root: JSONObject): Set<String> {
            val names = mutableSetOf<String>()
            val programs = root.optJSONArray("programs") ?: JSONArray()
            for (p in 0 until programs.length()) {
                val days = programs.getJSONObject(p).optJSONArray("days") ?: continue
                for (d in 0 until days.length()) {
                    val exs = days.getJSONObject(d).optJSONArray("exercises") ?: continue
                    for (e in 0 until exs.length()) {
                        val n = exs.getJSONObject(e).optString("exerciseName", "").trim().lowercase()
                        if (n.isNotEmpty()) names.add(n)
                    }
                }
            }
            val workouts = root.optJSONArray("workouts") ?: JSONArray()
            for (w in 0 until workouts.length()) {
                val exs = workouts.getJSONObject(w).optJSONArray("exercises") ?: continue
                for (e in 0 until exs.length()) {
                    val n = exs.getJSONObject(e).optString("exerciseName", "").trim().lowercase()
                    if (n.isNotEmpty()) names.add(n)
                }
            }
            return names
        }

        fun buildExportJson(
            exercises: List<ExerciseEntity>,
            programs: List<com.example.gymtracker.data.model.ProgramWithDays>,
            workouts: List<com.example.gymtracker.data.model.WorkoutWithDetails>
        ): String {
            val root = JSONObject()
            root.put("version", 4)
            root.put("exportedAt", System.currentTimeMillis())

            val exercisesJson = JSONArray()
            exercises.forEach { ex ->
                exercisesJson.put(
                    JSONObject().apply {
                        put("id", ex.id)
                        put("name", ex.name)
                        put("nameEn", ex.nameEn)
                        put("muscleGroup", ex.muscleGroup.name)
                        put("exerciseType", ex.exerciseType.name)
                        put("equipment", ex.equipment)
                        put("setupTip", ex.setupTip)
                        put("executionTip", ex.executionTip)
                        put("mistakeTip", ex.mistakeTip)
                        put("imagePath", ex.imagePath)
                        put("isCustom", ex.isCustom)
                        put("isFavorite", ex.isFavorite)
                    }
                )
            }
            root.put("exercises", exercisesJson)

            val programsJson = JSONArray()
            programs.forEach { pd ->
                val daysJson = JSONArray()
                pd.days.sortedBy { it.day.orderIndex }.forEach { d ->
                    val exArr = JSONArray()
                    d.exercises.sortedBy { it.planExercise.orderIndex }.forEach { pe ->
                        exArr.put(
                            JSONObject().apply {
                                put("exerciseName", pe.exercise.name)
                                put("orderIndex", pe.planExercise.orderIndex)
                                put("targetSets", pe.planExercise.targetSets)
                                put("targetReps", pe.planExercise.targetReps)
                                pe.planExercise.targetWeightKg?.let { put("targetWeightKg", it.toDouble()) }
                            }
                        )
                    }
                    daysJson.put(
                        JSONObject().apply {
                            put("name", d.day.name)
                            put("orderIndex", d.day.orderIndex)
                            put("exercises", exArr)
                        }
                    )
                }
                programsJson.put(
                    JSONObject().apply {
                        put("title", pd.program.title)
                        put("description", pd.program.description)
                        put("isActive", pd.program.isActive)
                        put("days", daysJson)
                    }
                )
            }
            root.put("programs", programsJson)

            val workoutsJson = JSONArray()
            workouts.forEach { wd ->
                val w = wd.workout
                val exArr = JSONArray()
                wd.exercises.sortedBy { it.workoutExercise.orderIndex }.forEach { exDetails ->
                    val setsArr = JSONArray()
                    exDetails.sets.sortedBy { it.orderIndex }.forEach { s ->
                        setsArr.put(
                            JSONObject().apply {
                                put("weightKg", s.weightKg.toDouble())
                                put("reps", s.reps)
                                put("orderIndex", s.orderIndex)
                                put("isCompleted", s.isCompleted)
                            }
                        )
                    }
                    exArr.put(
                        JSONObject().apply {
                            put("exerciseName", exDetails.exercise.name)
                            put("muscleGroup", exDetails.exercise.muscleGroup.name)
                            put("orderIndex", exDetails.workoutExercise.orderIndex)
                            put("sets", setsArr)
                        }
                    )
                }
                workoutsJson.put(
                    JSONObject().apply {
                        put("title", w.title)
                        put("dateEpochMillis", w.dateEpochMillis)
                        put("durationMinutes", w.durationMinutes)
                        put("note", w.note)
                        put("startTimeEpochMillis", w.startTimeEpochMillis)
                        put("endTimeEpochMillis", w.endTimeEpochMillis)
                        w.avgHeartRate?.let { put("avgHeartRate", it) }
                        w.maxHeartRate?.let { put("maxHeartRate", it) }
                        w.activeCalories?.let { put("activeCalories", it) }
                        put("exercises", exArr)
                    }
                )
            }
            root.put("workouts", workoutsJson)

            return root.toString(2)
        }
    }
}
