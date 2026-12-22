package com.example.gymtracker.ui.screens.workout

import android.util.Log
import androidx.room.withTransaction
import com.example.gymtracker.data.health.HealthConnectManager
import com.example.gymtracker.data.local.*
import com.example.gymtracker.data.model.ExerciseType
import com.example.gymtracker.domain.DraftExercisePayload
import com.example.gymtracker.domain.DraftSetPayload
import com.example.gymtracker.domain.DraftWorkoutPayload
import com.example.gymtracker.domain.Formulas
import com.example.gymtracker.domain.ProgressionEngine
import com.example.gymtracker.domain.ProgressionStatus
import com.example.gymtracker.domain.WorkoutDraftSerializer
import com.example.gymtracker.service.RestTimerManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

data class ActiveSet(
    val uid: String = UUID.randomUUID().toString(),
    val weight: String = "",
    val reps: String = "",
    val isCompleted: Boolean = false,
    val previousWeightKg: Float? = null,
    val previousReps: Int? = null
) {
    val hasInput: Boolean
        get() = (weight.toFloatOrNull() ?: 0f) > 0f || (reps.toIntOrNull() ?: 0) > 0
}

data class ActiveExercise(
    val uid: String = UUID.randomUUID().toString(),
    val exercise: ExerciseEntity,
    val sets: List<ActiveSet> = emptyList(),
    val allTimeMaxWeightKg: Float = 0f,
    val isWeighted: Boolean = false,
    val progressionHint: String? = null,
    val progressionStatus: ProgressionStatus? = null
)

data class ActiveWorkoutState(
    val isActive: Boolean = false,
    val dayId: Long? = null,
    val title: String = "",
    val startTimeEpochMillis: Long = 0L,
    val note: String = "",
    val exercises: List<ActiveExercise> = emptyList(),
    val isSaving: Boolean = false,
    val saveError: String? = null
) {
    val completedSetsCount: Int
        get() = exercises.sumOf { ex -> ex.sets.count { it.isCompleted && it.hasInput } }

    val filledUncheckedSetsCount: Int
        get() = exercises.sumOf { ex -> ex.sets.count { !it.isCompleted && it.hasInput } }

    val newPrCount: Int
        get() = exercises.count { ex ->
            ex.allTimeMaxWeightKg > 0f && ex.sets.any { s ->
                s.isCompleted && (s.weight.toFloatOrNull() ?: 0f) > ex.allTimeMaxWeightKg + 0.05f
            }
        }
}

@Singleton
class ActiveWorkoutHolder @Inject constructor(
    private val database: AppDatabase,
    private val catalogSeeder: ExerciseCatalogSeeder,
    private val exerciseDao: ExerciseDao,
    private val workoutDao: WorkoutDao,
    private val programDao: ProgramDao,
    private val healthConnectManager: HealthConnectManager,
    private val userPreferences: UserPreferences,
    private val restTimerManager: RestTimerManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var draftSaveJob: Job? = null
    private val savingLock = AtomicBoolean(false)

    private val _state = MutableStateFlow(ActiveWorkoutState())
    val state: StateFlow<ActiveWorkoutState> = _state.asStateFlow()

    init {
        scope.launch {
            restoreDraftIfPresent()
        }
    }

    fun startFreeWorkout() {
        if (_state.value.isActive) return
        _state.value = ActiveWorkoutState(
            isActive = true,
            dayId = null,
            title = "Свободная тренировка",
            startTimeEpochMillis = System.currentTimeMillis(),
            exercises = emptyList()
        )
        scheduleDraftSave()
    }

    fun startProgramDay(dayId: Long) {
        scope.launch {
            val current = _state.value
            if (current.isActive && current.dayId == dayId) return@launch

            val dayWithExercises = programDao.getDayWithExercisesById(dayId) ?: return@launch
            val sortedPlan = dayWithExercises.exercises.sortedBy { it.planExercise.orderIndex }
            val loaded = sortedPlan.map { planEx ->
                val ex = planEx.exercise
                val lastSets = workoutDao.getLastSetsForExercise(ex.id)
                val history = workoutDao.getExerciseHistory(ex.id).first()
                val maxHistWeight = history.maxOfOrNull { it.weightKg } ?: 0f

                val targetCount = planEx.planExercise.targetSets.coerceIn(1, 12)
                val rec = ProgressionEngine.recommend(
                    history = history,
                    targetRepsText = planEx.planExercise.targetReps,
                    equipment = ex.equipment,
                    muscleGroup = ex.muscleGroup,
                    exerciseType = ex.exerciseType
                )
                val targetReps = rec?.suggestedReps?.toString()
                    ?: Regex("\\d+").find(planEx.planExercise.targetReps)?.value
                    ?: lastSets.firstOrNull()?.reps?.takeIf { it > 0 }?.toString()
                    ?: "10"

                val planWeightKg = planEx.planExercise.targetWeightKg?.takeIf { it > 0f }
                val sets = (0 until targetCount).map { idx ->
                    val last = lastSets.getOrNull(idx) ?: lastSets.lastOrNull()
                    val weightKg = rec?.suggestedWeightKg ?: planWeightKg ?: last?.weightKg?.takeIf { it > 0f }
                    ActiveSet(
                        weight = weightKg?.let { Formulas.formatNumber(it) } ?: "",
                        reps = targetReps,
                        isCompleted = false,
                        previousWeightKg = last?.weightKg,
                        previousReps = last?.reps
                    )
                }

                ActiveExercise(
                    exercise = ex,
                    sets = sets,
                    allTimeMaxWeightKg = maxHistWeight,
                    isWeighted = ex.exerciseType == ExerciseType.WEIGHTED_BODYWEIGHT &&
                        sets.any { (it.weight.toFloatOrNull() ?: 0f) > 0f },
                    progressionHint = rec?.hintText,
                    progressionStatus = rec?.status
                )
            }

            _state.value = ActiveWorkoutState(
                isActive = true,
                dayId = dayId,
                title = dayWithExercises.day.name,
                startTimeEpochMillis = System.currentTimeMillis(),
                exercises = loaded
            )
            scheduleDraftSave()
        }
    }

    fun addExercise(exercise: ExerciseEntity) {
        scope.launch {
            val built = buildActiveExercise(exercise)
            _state.update { it.copy(isActive = true, exercises = it.exercises + built) }
            exerciseDao.markUsed(exercise.id, System.currentTimeMillis())
            scheduleDraftSave()
        }
    }

    fun replaceExercise(exerciseIndex: Int, newExercise: ExerciseEntity) {
        scope.launch {
            val built = buildActiveExercise(newExercise)
            _state.update { s ->
                if (exerciseIndex !in s.exercises.indices) return@update s
                val list = s.exercises.toMutableList()
                list[exerciseIndex] = built
                s.copy(exercises = list)
            }
            exerciseDao.markUsed(newExercise.id, System.currentTimeMillis())
            scheduleDraftSave()
        }
    }

    private suspend fun buildActiveExercise(exercise: ExerciseEntity): ActiveExercise {
        val lastSets = workoutDao.getLastSetsForExercise(exercise.id)
        val history = workoutDao.getExerciseHistory(exercise.id).first()
        val maxHistWeight = history.maxOfOrNull { it.weightKg } ?: 0f
        val rec = ProgressionEngine.recommend(
            history = history,
            targetRepsText = "8-12",
            equipment = exercise.equipment,
            muscleGroup = exercise.muscleGroup,
            exerciseType = exercise.exerciseType
        )

        val sets = if (lastSets.isNotEmpty()) {
            lastSets.map { last ->
                val suggestedW = rec?.suggestedWeightKg ?: last.weightKg.takeIf { it > 0f }
                val suggestedR = rec?.suggestedReps ?: last.reps.takeIf { it > 0 }
                ActiveSet(
                    weight = suggestedW?.let { Formulas.formatNumber(it) } ?: "",
                    reps = suggestedR?.toString() ?: "",
                    isCompleted = false,
                    previousWeightKg = last.weightKg,
                    previousReps = last.reps
                )
            }
        } else {
            listOf(ActiveSet(), ActiveSet(), ActiveSet())
        }

        return ActiveExercise(
            exercise = exercise,
            sets = sets,
            allTimeMaxWeightKg = maxHistWeight,
            isWeighted = exercise.exerciseType == ExerciseType.WEIGHTED_BODYWEIGHT &&
                (lastSets.firstOrNull()?.weightKg ?: 0f) > 0f,
            progressionHint = rec?.hintText,
            progressionStatus = rec?.status
        )
    }

    fun removeExercise(index: Int) {
        _state.update { s ->
            if (index !in s.exercises.indices) return@update s
            s.copy(exercises = s.exercises.toMutableList().also { it.removeAt(index) })
        }
        scheduleDraftSave()
    }

    fun moveExercise(from: Int, to: Int) {
        _state.update { s ->
            if (from !in s.exercises.indices || to !in s.exercises.indices || from == to) return@update s
            val list = s.exercises.toMutableList()
            val item = list.removeAt(from)
            list.add(to, item)
            s.copy(exercises = list)
        }
        scheduleDraftSave()
    }

    fun toggleWeighted(exerciseIndex: Int) {
        _state.update { s ->
            s.copy(
                exercises = s.exercises.mapIndexed { idx, ex ->
                    if (idx == exerciseIndex) ex.copy(isWeighted = !ex.isWeighted) else ex
                }
            )
        }
        scheduleDraftSave()
    }

    fun addSet(exerciseIndex: Int) {
        _state.update { s ->
            s.copy(
                exercises = s.exercises.mapIndexed { idx, ex ->
                    if (idx == exerciseIndex) {
                        val last = ex.sets.lastOrNull()
                        val newSet = ActiveSet(
                            weight = last?.weight ?: "",
                            reps = last?.reps ?: "",
                            isCompleted = false,
                            previousWeightKg = last?.previousWeightKg,
                            previousReps = last?.previousReps
                        )
                        ex.copy(sets = ex.sets + newSet)
                    } else ex
                }
            )
        }
        scheduleDraftSave()
    }

    fun removeSet(exerciseIndex: Int, setUid: String) {
        _state.update { s ->
            s.copy(
                exercises = s.exercises.mapIndexed { idx, ex ->
                    if (idx == exerciseIndex) {
                        ex.copy(sets = ex.sets.filterNot { it.uid == setUid })
                    } else ex
                }
            )
        }
        scheduleDraftSave()
    }

    fun updateSetWeight(exerciseIndex: Int, setIndex: Int, weight: String) {
        val sanitized = weight.replace(',', '.')
        if (sanitized.isNotEmpty() && !sanitized.matches(Regex("^\\d{0,4}(\\.\\d{0,2})?$"))) return
        _state.update { s ->
            s.copy(
                exercises = s.exercises.mapIndexed { exIdx, ex ->
                    if (exIdx == exerciseIndex) {
                        ex.copy(
                            sets = ex.sets.mapIndexed { sIdx, set ->
                                if (sIdx == setIndex) set.copy(weight = sanitized) else set
                            }
                        )
                    } else ex
                }
            )
        }
        scheduleDraftSave()
    }

    fun updateSetReps(exerciseIndex: Int, setIndex: Int, reps: String) {
        if (reps.isNotEmpty() && !reps.matches(Regex("^\\d{0,3}$"))) return
        _state.update { s ->
            s.copy(
                exercises = s.exercises.mapIndexed { exIdx, ex ->
                    if (exIdx == exerciseIndex) {
                        ex.copy(
                            sets = ex.sets.mapIndexed { sIdx, set ->
                                if (sIdx == setIndex) set.copy(reps = reps) else set
                            }
                        )
                    } else ex
                }
            )
        }
        scheduleDraftSave()
    }

    fun copyPreviousToSet(exerciseIndex: Int, setIndex: Int) {
        _state.update { s ->
            s.copy(
                exercises = s.exercises.mapIndexed { exIdx, ex ->
                    if (exIdx == exerciseIndex) {
                        ex.copy(
                            sets = ex.sets.mapIndexed { sIdx, set ->
                                if (sIdx == setIndex) {
                                    set.copy(
                                        weight = set.previousWeightKg?.takeIf { it > 0f }
                                            ?.let { Formulas.formatNumber(it) } ?: set.weight,
                                        reps = set.previousReps?.takeIf { it > 0 }?.toString() ?: set.reps
                                    )
                                } else set
                            }
                        )
                    } else ex
                }
            )
        }
        scheduleDraftSave()
    }

    fun toggleSetCompleted(exerciseIndex: Int, setIndex: Int) {
        var nowCompleted = false
        _state.update { s ->
            s.copy(
                exercises = s.exercises.mapIndexed { exIdx, ex ->
                    if (exIdx == exerciseIndex) {
                        ex.copy(
                            sets = ex.sets.mapIndexed { sIdx, set ->
                                if (sIdx == setIndex) {
                                    nowCompleted = !set.isCompleted
                                    val filledWeight = if (nowCompleted && set.weight.isBlank() && (set.previousWeightKg ?: 0f) > 0f) {
                                        Formulas.formatNumber(set.previousWeightKg!!)
                                    } else set.weight
                                    val filledReps = if (nowCompleted && set.reps.isBlank() && (set.previousReps ?: 0) > 0) {
                                        set.previousReps!!.toString()
                                    } else set.reps
                                    set.copy(
                                        weight = filledWeight,
                                        reps = filledReps,
                                        isCompleted = nowCompleted
                                    )
                                } else set
                            }
                        )
                    } else ex
                }
            )
        }
        scheduleDraftSave()
        if (nowCompleted && userPreferences.autoStartRestTimer.value) {
            restTimerManager.start(userPreferences.defaultRestSeconds.value)
        }
    }

    fun updateNote(note: String) {
        _state.update { it.copy(note = note) }
        scheduleDraftSave()
    }

    fun clearSaveError() {
        _state.update { it.copy(saveError = null) }
    }

    fun discardWorkout() {
        draftSaveJob?.cancel()
        restTimerManager.stop()
        userPreferences.clearWorkoutDraft()
        _state.value = ActiveWorkoutState()
    }

    fun finishWorkout(includeUncheckedFilled: Boolean, onFinished: () -> Unit) {
        if (!savingLock.compareAndSet(false, true)) return
        _state.update { it.copy(isSaving = true, saveError = null) }

        scope.launch {
            try {
                val snapshot = _state.value
                val endEpoch = System.currentTimeMillis()
                val startEpoch = snapshot.startTimeEpochMillis.takeIf { it > 0L } ?: endEpoch
                val durationMin = ((endEpoch - startEpoch) / 60_000L).toInt().coerceAtLeast(1)

                val health = healthConnectManager.fetchWorkoutHealthData(startEpoch, endEpoch)

                database.withTransaction {
                    val workoutId = workoutDao.insertWorkout(
                        WorkoutEntity(
                            title = snapshot.title.trim(),
                            dateEpochMillis = endEpoch,
                            durationMinutes = durationMin,
                            note = snapshot.note.trim(),
                            startTimeEpochMillis = startEpoch,
                            endTimeEpochMillis = endEpoch,
                            avgHeartRate = health.avgHeartRate,
                            maxHeartRate = health.maxHeartRate,
                            activeCalories = health.activeCalories,
                            programDayId = snapshot.dayId
                        )
                    )

                    var exOrder = 0
                    snapshot.exercises.forEach { exItem ->
                        val setsToSave = exItem.sets.filter { s ->
                            s.hasInput && (s.isCompleted || includeUncheckedFilled)
                        }
                        if (setsToSave.isNotEmpty()) {
                            val persistedExercise = resolveOrInsertExercise(exItem.exercise)
                            val weId = workoutDao.insertWorkoutExercise(
                                WorkoutExerciseEntity(
                                    workoutId = workoutId,
                                    exerciseId = persistedExercise.id,
                                    orderIndex = exOrder++
                                )
                            )
                            workoutDao.insertSets(
                                setsToSave.mapIndexed { idx, s ->
                                    SetEntryEntity(
                                        workoutExerciseId = weId,
                                        weightKg = s.weight.toFloatOrNull() ?: 0f,
                                        reps = s.reps.toIntOrNull() ?: 0,
                                        orderIndex = idx,
                                        isCompleted = true
                                    )
                                }
                            )
                            exerciseDao.markUsed(persistedExercise.id, endEpoch)
                        }
                    }
                }

                draftSaveJob?.cancel()
                restTimerManager.stop()
                userPreferences.clearWorkoutDraft()
                _state.value = ActiveWorkoutState()

                withContext(Dispatchers.Main) {
                    savingLock.set(false)
                    onFinished()
                }
            } catch (e: Exception) {
                Log.e("ActiveWorkoutHolder", "Failed to save workout", e)
                savingLock.set(false)
                _state.update {
                    it.copy(
                        isSaving = false,
                        saveError = "Не удалось сохранить тренировку: ${e.localizedMessage ?: "ошибка базы данных"}"
                    )
                }
            }
        }
    }

    private suspend fun resolveOrInsertExercise(candidate: ExerciseEntity): ExerciseEntity {
        if (candidate.id > 0L) {
            exerciseDao.getById(candidate.id)?.let { return it }
        }
        exerciseDao.getByNameIgnoreCase(candidate.name)?.let { return it }
        val toInsert = candidate.copy(id = 0L, isCustom = true)
        val newId = exerciseDao.insert(toInsert)
        return toInsert.copy(id = newId)
    }

    private fun scheduleDraftSave() {
        draftSaveJob?.cancel()
        draftSaveJob = scope.launch {
            delay(400L)
            persistDraftNow(_state.value)
        }
    }

    private fun persistDraftNow(s: ActiveWorkoutState) {
        if (!s.isActive) {
            userPreferences.clearWorkoutDraft()
            return
        }
        runCatching {
            val payload = DraftWorkoutPayload(
                dayId = s.dayId,
                title = s.title,
                startTimeEpochMillis = s.startTimeEpochMillis,
                note = s.note,
                exercises = s.exercises.map { ex ->
                    DraftExercisePayload(
                        exerciseId = ex.exercise.id,
                        exerciseName = ex.exercise.name,
                        muscleGroup = ex.exercise.muscleGroup,
                        exerciseType = ex.exercise.exerciseType,
                        allTimeMaxWeightKg = ex.allTimeMaxWeightKg,
                        isWeighted = ex.isWeighted,
                        progressionHint = ex.progressionHint,
                        progressionStatus = ex.progressionStatus,
                        sets = ex.sets.map { set ->
                            DraftSetPayload(
                                weight = set.weight,
                                reps = set.reps,
                                isCompleted = set.isCompleted,
                                previousWeightKg = set.previousWeightKg,
                                previousReps = set.previousReps
                            )
                        }
                    )
                }
            )
            userPreferences.saveWorkoutDraft(WorkoutDraftSerializer.serialize(payload))
        }
    }

    private suspend fun restoreDraftIfPresent() {
        val raw = userPreferences.loadWorkoutDraft() ?: return
        runCatching {
            catalogSeeder.seedIfEmpty()
            val payload = WorkoutDraftSerializer.deserialize(raw) ?: return
            val exercises = payload.exercises.map { ex ->
                val entity = resolveOrInsertExercise(
                    ExerciseEntity(
                        id = ex.exerciseId,
                        name = ex.exerciseName,
                        muscleGroup = ex.muscleGroup,
                        exerciseType = ex.exerciseType,
                        isCustom = true
                    )
                )
                ActiveExercise(
                    exercise = entity,
                    sets = ex.sets.map { s ->
                        ActiveSet(
                            weight = s.weight,
                            reps = s.reps,
                            isCompleted = s.isCompleted,
                            previousWeightKg = s.previousWeightKg,
                            previousReps = s.previousReps
                        )
                    },
                    allTimeMaxWeightKg = ex.allTimeMaxWeightKg,
                    isWeighted = ex.isWeighted,
                    progressionHint = ex.progressionHint,
                    progressionStatus = ex.progressionStatus
                )
            }

            _state.value = ActiveWorkoutState(
                isActive = true,
                dayId = payload.dayId,
                title = payload.title,
                startTimeEpochMillis = payload.startTimeEpochMillis,
                note = payload.note,
                exercises = exercises
            )
        }.onFailure { e ->
            Log.e("ActiveWorkoutHolder", "Failed to restore workout draft", e)
        }
    }
}
