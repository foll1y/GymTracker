package com.example.gymtracker.ui.screens.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gymtracker.data.local.*
import com.example.gymtracker.data.model.MuscleGroup
import com.example.gymtracker.service.RestTimerManager
import com.example.gymtracker.service.RestTimerState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ActiveWorkoutViewModel @Inject constructor(
    val holder: ActiveWorkoutHolder,
    private val exerciseDao: ExerciseDao,
    private val workoutDao: WorkoutDao,
    private val restTimerManager: RestTimerManager,
    private val userPreferences: UserPreferences
) : ViewModel() {

    val state: StateFlow<ActiveWorkoutState> = holder.state
    val restTimer: StateFlow<RestTimerState> = restTimerManager.state
    val defaultRestSeconds: StateFlow<Int> = userPreferences.defaultRestSeconds
    val allExercises: Flow<List<ExerciseEntity>> = exerciseDao.getAllExercises()

    fun getExerciseHistory(exerciseId: Long): Flow<List<RawHistoryEntry>> =
        workoutDao.getExerciseHistory(exerciseId)

    fun startRestTimer(seconds: Int = defaultRestSeconds.value) = restTimerManager.start(seconds)
    fun adjustRestTimer(deltaSeconds: Int) = restTimerManager.adjust(deltaSeconds)
    fun stopRestTimer() = restTimerManager.stop()

    fun toggleFavorite(exercise: ExerciseEntity) {
        viewModelScope.launch {
            exerciseDao.setFavorite(exercise.id, !exercise.isFavorite)
        }
    }

    fun createAndAddCustomExercise(name: String, group: MuscleGroup, replaceIndex: Int? = null) {
        viewModelScope.launch {
            val entity = ExerciseEntity(name = name, muscleGroup = group, isCustom = true)
            val id = exerciseDao.insert(entity)
            val saved = entity.copy(id = id)
            if (replaceIndex != null) {
                holder.replaceExercise(replaceIndex, saved)
            } else {
                holder.addExercise(saved)
            }
        }
    }
}
