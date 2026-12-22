package com.example.gymtracker.data.local

import android.content.Context
import android.util.Log
import com.example.gymtracker.data.model.ExerciseType
import com.example.gymtracker.data.model.MuscleGroup
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ExerciseCatalogSeeder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val exerciseDao: ExerciseDao
) {
    private val mutex = Mutex()

    suspend fun seedIfEmpty() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (exerciseDao.getExerciseCount() > 0) return@withLock
            val exercises = loadFromAssets()
            if (exercises.isNotEmpty()) {
                exerciseDao.insertAll(exercises)
            }
        }
    }

    private fun loadFromAssets(): List<ExerciseEntity> {
        return try {
            val raw = context.assets.open("exercises_catalog.json")
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            val arr = JSONArray(raw)
            val result = ArrayList<ExerciseEntity>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val name = obj.optString("name", "").trim()
                if (name.isEmpty()) continue
                val group = runCatching {
                    MuscleGroup.valueOf(obj.optString("muscleGroup", "CHEST"))
                }.getOrDefault(MuscleGroup.CHEST)
                val type = runCatching {
                    ExerciseType.valueOf(obj.optString("exerciseType", "WEIGHT_AND_REPS"))
                }.getOrDefault(ExerciseType.WEIGHT_AND_REPS)

                result.add(
                    ExerciseEntity(
                        name = name,
                        nameEn = obj.optString("nameEn", ""),
                        muscleGroup = group,
                        exerciseType = type,
                        equipment = obj.optString("equipment", ""),
                        setupTip = obj.optString("setupTip", ""),
                        executionTip = obj.optString("executionTip", ""),
                        mistakeTip = obj.optString("mistakeTip", ""),
                        imagePath = obj.optString("imagePath", ""),
                        isCustom = false
                    )
                )
            }
            result
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load exercises_catalog.json", e)
            emptyList()
        }
    }

    companion object {
        private const val TAG = "ExerciseCatalogSeeder"
    }
}
