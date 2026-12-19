package com.example.gymtracker.ui.screens.train

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gymtracker.data.local.ProgramDao
import com.example.gymtracker.data.local.WorkoutDao
import com.example.gymtracker.data.model.ProgramDayWithExercises
import com.example.gymtracker.domain.Formulas
import com.example.gymtracker.ui.screens.workout.ActiveWorkoutHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import java.util.concurrent.TimeUnit
import javax.inject.Inject

data class TrainUiState(
    val activeProgramId: Long? = null,
    val activeProgramTitle: String? = null,
    val days: List<ProgramDayWithExercises> = emptyList(),
    val recommendedDayId: Long? = null,
    val weeklyWorkoutsCount: Int = 0,
    val currentStreak: Int = 0,
    val hasActiveWorkout: Boolean = false
)

@HiltViewModel
class TrainViewModel @Inject constructor(
    workoutDao: WorkoutDao,
    programDao: ProgramDao,
    private val activeWorkoutHolder: ActiveWorkoutHolder
) : ViewModel() {

    val uiState: StateFlow<TrainUiState> = combine(
        workoutDao.getAllWorkouts(),
        programDao.getActiveProgram(),
        activeWorkoutHolder.state
    ) { workouts, activeProgram, activeState ->
        val now = System.currentTimeMillis()
        val weekMillis = TimeUnit.DAYS.toMillis(7)
        val weeklyCount = workouts.count { now - it.workout.dateEpochMillis <= weekMillis }
        val streak = Formulas.calculateStreak(workouts.map { TimeUnit.MILLISECONDS.toDays(it.workout.dateEpochMillis) })

        val sortedDays = activeProgram?.days?.sortedBy { it.day.orderIndex } ?: emptyList()
        val recommendedDayId = if (sortedDays.isNotEmpty()) {
            val latest = workouts.firstOrNull()
            if (latest != null && sortedDays.size > 1) {
                val latestExIds = latest.exercises.map { it.exercise.id }.toSet()
                val matchedIdx = sortedDays.indexOfFirst { d ->
                    val dayIds = d.exercises.map { it.exercise.id }.toSet()
                    dayIds.isNotEmpty() && dayIds.intersect(latestExIds).size >= (dayIds.size + 1) / 2
                }
                if (matchedIdx >= 0) sortedDays[(matchedIdx + 1) % sortedDays.size].day.id
                else sortedDays.first().day.id
            } else {
                sortedDays.first().day.id
            }
        } else null

        TrainUiState(
            activeProgramId = activeProgram?.program?.id,
            activeProgramTitle = activeProgram?.program?.title,
            days = sortedDays,
            recommendedDayId = recommendedDayId,
            weeklyWorkoutsCount = weeklyCount,
            currentStreak = streak,
            hasActiveWorkout = activeState.isActive
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TrainUiState())

    fun startFreeWorkout() {
        activeWorkoutHolder.startFreeWorkout()
    }

    fun startProgramDay(dayId: Long) {
        activeWorkoutHolder.startProgramDay(dayId)
    }
}
