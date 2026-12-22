package com.example.gymtracker.ui.screens.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gymtracker.data.health.HealthConnectManager
import com.example.gymtracker.data.local.RawHistoryEntry
import com.example.gymtracker.data.local.WorkoutDao
import com.example.gymtracker.data.local.WorkoutEntity
import com.example.gymtracker.data.model.WorkoutWithDetails
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val workoutDao: WorkoutDao,
    private val healthConnectManager: HealthConnectManager
) : ViewModel() {

    val workouts: StateFlow<List<WorkoutWithDetails>> = workoutDao.getAllWorkouts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun getExerciseHistory(exerciseId: Long): Flow<List<RawHistoryEntry>> =
        workoutDao.getExerciseHistory(exerciseId)

    fun deleteWorkout(workout: WorkoutEntity) {
        viewModelScope.launch { workoutDao.deleteWorkout(workout) }
    }

    fun syncWithWatch(details: WorkoutWithDetails) {
        viewModelScope.launch(Dispatchers.IO) {
            val w = details.workout
            val start = if (w.startTimeEpochMillis > 0L) w.startTimeEpochMillis else w.dateEpochMillis - 3_600_000L
            val end = if (w.endTimeEpochMillis > 0L) w.endTimeEpochMillis else w.dateEpochMillis
            val health = healthConnectManager.fetchWorkoutHealthData(start, end)
            if (health.avgHeartRate != null || health.activeCalories != null) {
                workoutDao.updateWorkoutHealthStats(
                    workoutId = w.id,
                    avgHr = health.avgHeartRate ?: w.avgHeartRate,
                    maxHr = health.maxHeartRate ?: w.maxHeartRate,
                    calories = health.activeCalories ?: w.activeCalories
                )
            }
        }
    }
}
