package com.example.gymtracker.ui.screens.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gymtracker.data.local.ExerciseDao
import com.example.gymtracker.data.local.ExerciseEntity
import com.example.gymtracker.data.local.RawHistoryEntry
import com.example.gymtracker.data.local.WorkoutDao
import com.example.gymtracker.data.model.MuscleGroup
import com.example.gymtracker.domain.Formulas
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import javax.inject.Inject

enum class ProgressPeriod(val label: String, val days: Long?) {
    WEEK("7 дней", 7L),
    MONTH("30 дней", 30L),
    QUARTER("3 месяца", 90L),
    ALL("Всё время", null)
}

data class ExerciseRecordStat(
    val exerciseId: Long,
    val name: String,
    val best1RmKg: Float,
    val bestWeightKg: Float,
    val totalSets: Int
)

data class MuscleLoadStat(
    val group: MuscleGroup,
    val totalSets: Int,
    val share: Float,
    val exercises: List<ExerciseRecordStat>
)

data class ProgressUiState(
    val totalWorkouts: Int = 0,
    val currentStreak: Int = 0,
    val avgDurationMin: Int = 0,
    val avgHeartRate: Int? = null,
    val totalCalories: Int = 0,
    val workoutDates: Set<LocalDate> = emptySet(),
    val muscleStats: List<MuscleLoadStat> = emptyList()
)

@HiltViewModel
class ProgressViewModel @Inject constructor(
    private val workoutDao: WorkoutDao,
    private val exerciseDao: ExerciseDao
) : ViewModel() {

    private val _period = MutableStateFlow(ProgressPeriod.MONTH)
    val period: StateFlow<ProgressPeriod> = _period.asStateFlow()

    val uiState: StateFlow<ProgressUiState> = combine(
        workoutDao.getAllWorkouts(),
        _period
    ) { allWorkouts, selectedPeriod ->
        val zone = ZoneId.systemDefault()
        val allDates = allWorkouts.map {
            Instant.ofEpochMilli(it.workout.dateEpochMillis).atZone(zone).toLocalDate()
        }.toSet()

        val streak = Formulas.calculateStreak(
            allWorkouts.map { TimeUnit.MILLISECONDS.toDays(it.workout.dateEpochMillis) }
        )

        val now = System.currentTimeMillis()
        val filtered = if (selectedPeriod.days != null) {
            val cutoff = now - TimeUnit.DAYS.toMillis(selectedPeriod.days)
            allWorkouts.filter { it.workout.dateEpochMillis >= cutoff }
        } else allWorkouts

        val avgDuration = filtered.map { it.workout.durationMinutes }.filter { it > 0 }
            .takeIf { it.isNotEmpty() }?.average()?.toInt() ?: 0
        val hrValues = filtered.mapNotNull { it.workout.avgHeartRate }.filter { it > 0 }
        val avgHr = hrValues.takeIf { it.isNotEmpty() }?.average()?.toInt()
        val totalCal = filtered.sumOf { it.workout.activeCalories ?: 0 }

        // Group sets by muscle group and exercise
        val setsByGroup = mutableMapOf<MuscleGroup, Int>()
        val exStatsMap = mutableMapOf<Long, MutableList<Pair<Float, Int>>>()
        val exMeta = mutableMapOf<Long, Pair<String, MuscleGroup>>()

        filtered.forEach { wd ->
            wd.exercises.forEach { exWithSets ->
                val group = exWithSets.exercise.muscleGroup
                val validSets = exWithSets.sets.filter { it.isCompleted && (it.weightKg > 0f || it.reps > 0) }
                if (validSets.isNotEmpty()) {
                    setsByGroup[group] = (setsByGroup[group] ?: 0) + validSets.size
                    exMeta[exWithSets.exercise.id] = exWithSets.exercise.name to group
                    val list = exStatsMap.getOrPut(exWithSets.exercise.id) { mutableListOf() }
                    validSets.forEach { list.add(it.weightKg to it.reps) }
                }
            }
        }

        val totalSetsAll = setsByGroup.values.sum().coerceAtLeast(1)
        val muscleStats = MuscleGroup.values().map { group ->
            val groupSets = setsByGroup[group] ?: 0
            val groupExercises = exMeta.entries
                .filter { it.value.second == group }
                .map { (exId, meta) ->
                    val list = exStatsMap[exId].orEmpty()
                    val best1Rm = list.maxOfOrNull { (w, r) -> Formulas.calculate1RM(w, r) } ?: 0f
                    val bestW = list.maxOfOrNull { it.first } ?: 0f
                    ExerciseRecordStat(
                        exerciseId = exId,
                        name = meta.first,
                        best1RmKg = best1Rm,
                        bestWeightKg = bestW,
                        totalSets = list.size
                    )
                }
                .sortedByDescending { it.totalSets }

            MuscleLoadStat(
                group = group,
                totalSets = groupSets,
                share = if (groupSets > 0) groupSets.toFloat() / totalSetsAll.toFloat() else 0f,
                exercises = groupExercises
            )
        }.sortedByDescending { it.totalSets }

        ProgressUiState(
            totalWorkouts = filtered.size,
            currentStreak = streak,
            avgDurationMin = avgDuration,
            avgHeartRate = avgHr,
            totalCalories = totalCal,
            workoutDates = allDates,
            muscleStats = muscleStats
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ProgressUiState())

    fun selectPeriod(p: ProgressPeriod) {
        _period.value = p
    }

    suspend fun getExerciseById(id: Long): ExerciseEntity? = exerciseDao.getById(id)

    fun getExerciseHistory(exerciseId: Long): Flow<List<RawHistoryEntry>> =
        workoutDao.getExerciseHistory(exerciseId)
}
