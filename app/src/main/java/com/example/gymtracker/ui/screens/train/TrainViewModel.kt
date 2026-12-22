package com.example.gymtracker.ui.screens.train

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gymtracker.data.local.ProgramDao
import com.example.gymtracker.data.local.UserPreferences
import com.example.gymtracker.data.local.WorkoutDao
import com.example.gymtracker.data.model.ProgramDayWithExercises
import com.example.gymtracker.domain.Formulas
import com.example.gymtracker.domain.NextDayResolver
import com.example.gymtracker.domain.PastWorkoutRef
import com.example.gymtracker.domain.PlanDayRef
import com.example.gymtracker.ui.screens.workout.ActiveWorkoutHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

data class TrainUiState(
    val activeProgramId: Long? = null,
    val activeProgramTitle: String? = null,
    val days: List<ProgramDayWithExercises> = emptyList(),
    val recommendedDayId: Long? = null,
    val doneThisWeek: Int = 0,
    val weeklyGoal: Int = 3,
    val currentStreak: Int = 0,
    val hasActiveWorkout: Boolean = false
)

@HiltViewModel
class TrainViewModel @Inject constructor(
    workoutDao: WorkoutDao,
    programDao: ProgramDao,
    userPreferences: UserPreferences,
    private val activeWorkoutHolder: ActiveWorkoutHolder
) : ViewModel() {

    val uiState: StateFlow<TrainUiState> = combine(
        workoutDao.getAllWorkouts(),
        programDao.getActiveProgram(),
        activeWorkoutHolder.state,
        userPreferences.weeklyGoal
    ) { workouts, activeProgram, activeState, weeklyGoal ->
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val localDates = workouts
            .map { Instant.ofEpochMilli(it.workout.dateEpochMillis).atZone(zone).toLocalDate() }
            .distinct()

        val doneThisWeek = localDates.count { !it.isBefore(weekStart) && !it.isAfter(today) }
        val streak = Formulas.calculateStreakFromDates(localDates, today)

        val sortedDays = activeProgram?.days?.sortedBy { it.day.orderIndex } ?: emptyList()
        val recommendedDayId = NextDayResolver.resolveNextDay(
            sortedDays = sortedDays.map { d ->
                PlanDayRef(
                    dayId = d.day.id,
                    name = d.day.name,
                    exerciseIds = d.exercises.map { it.exercise.id }.toSet()
                )
            },
            recentWorkoutsDesc = workouts.map { w ->
                PastWorkoutRef(
                    programDayId = w.workout.programDayId,
                    exerciseIds = w.exercises.map { it.exercise.id }.toSet()
                )
            }
        )?.dayId

        TrainUiState(
            activeProgramId = activeProgram?.program?.id,
            activeProgramTitle = activeProgram?.program?.title,
            days = sortedDays,
            recommendedDayId = recommendedDayId,
            doneThisWeek = doneThisWeek,
            weeklyGoal = weeklyGoal,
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
