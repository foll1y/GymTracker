package com.example.gymtracker.ui.screens.workout

import com.example.gymtracker.data.health.HealthConnectManager
import com.example.gymtracker.data.local.*
import com.example.gymtracker.data.model.ExerciseType
import com.example.gymtracker.data.model.MuscleGroup
import com.example.gymtracker.domain.Formulas
import com.example.gymtracker.domain.ProgressionEngine
import com.example.gymtracker.domain.ProgressionStatus
import com.example.gymtracker.service.RestTimerManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONArray
import org.json.JSONObject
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
    val isSaving: Boolean = false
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

    fun discardWorkout() {
        draftSaveJob?.cancel()
        restTimerManager.stop()
        userPreferences.clearWorkoutDraft()
        _state.value = ActiveWorkoutState()
    }

    fun finishWorkout(includeUncheckedFilled: Boolean, onFinished: () -> Unit) {
        if (!savingLock.compareAndSet(false, true)) return
        _state.update { it.copy(isSaving = true) }

        scope.launch {
            try {
                val snapshot = _state.value
                val endEpoch = System.currentTimeMillis()
                val startEpoch = snapshot.startTimeEpochMillis.takeIf { it > 0L } ?: endEpoch
                val durationMin = ((endEpoch - startEpoch) / 60_000L).toInt().coerceAtLeast(1)

                val health = healthConnectManager.fetchWorkoutHealthData(startEpoch, endEpoch)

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
                        activeCalories = health.activeCalories
                    )
                )

                var exOrder = 0
                snapshot.exercises.forEach { exItem ->
                    val setsToSave = exItem.sets.filter { s ->
                        s.hasInput && (s.isCompleted || includeUncheckedFilled)
                    }
                    if (setsToSave.isNotEmpty()) {
                        val weId = workoutDao.insertWorkoutExercise(
                            WorkoutExerciseEntity(
                                workoutId = workoutId,
                                exerciseId = exItem.exercise.id,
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
                        exerciseDao.markUsed(exItem.exercise.id, endEpoch)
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
            } catch (_: Exception) {
                savingLock.set(false)
                _state.update { it.copy(isSaving = false) }
            }
        }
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
            val root = JSONObject().apply {
                s.dayId?.let { put("dayId", it) }
                put("title", s.title)
                put("startTimeEpochMillis", s.startTimeEpochMillis)
                put("note", s.note)
                val exArr = JSONArray()
                s.exercises.forEach { ex ->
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
                            put("exerciseId", ex.exercise.id)
                            put("exerciseName", ex.exercise.name)
                            put("muscleGroup", ex.exercise.muscleGroup.name)
                            put("exerciseType", ex.exercise.exerciseType.name)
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
            userPreferences.saveWorkoutDraft(root.toString())
        }
    }

    private suspend fun restoreDraftIfPresent() {
        val raw = userPreferences.loadWorkoutDraft() ?: return
        runCatching {
            val root = JSONObject(raw)
            val dayId = if (root.has("dayId") && !root.isNull("dayId")) root.getLong("dayId") else null
            val title = root.optString("title", "Тренировка")
            val startTime = root.optLong("startTimeEpochMillis", System.currentTimeMillis())
            val note = root.optString("note", "")
            val exArr = root.optJSONArray("exercises") ?: JSONArray()
            val exercises = mutableListOf<ActiveExercise>()

            for (i in 0 until exArr.length()) {
                val obj = exArr.getJSONObject(i)
                val exId = obj.getLong("exerciseId")
                val entity = exerciseDao.getById(exId) ?: ExerciseEntity(
                    id = exId,
                    name = obj.optString("exerciseName", "Упражнение"),
                    muscleGroup = runCatching { MuscleGroup.valueOf(obj.optString("muscleGroup", "CHEST")) }
                        .getOrDefault(MuscleGroup.CHEST),
                    exerciseType = runCatching { ExerciseType.valueOf(obj.optString("exerciseType", "WEIGHT_AND_REPS")) }
                        .getOrDefault(ExerciseType.WEIGHT_AND_REPS)
                )
                val setsArr = obj.optJSONArray("sets") ?: JSONArray()
                val sets = mutableListOf<ActiveSet>()
                for (j in 0 until setsArr.length()) {
                    val sObj = setsArr.getJSONObject(j)
                    sets.add(
                        ActiveSet(
                            weight = sObj.optString("weight", ""),
                            reps = sObj.optString("reps", ""),
                            isCompleted = sObj.optBoolean("isCompleted", false),
                            previousWeightKg = if (sObj.has("prevW")) sObj.getDouble("prevW").toFloat() else null,
                            previousReps = if (sObj.has("prevR")) sObj.getInt("prevR") else null
                        )
                    )
                }
                exercises.add(
                    ActiveExercise(
                        exercise = entity,
                        sets = sets,
                        allTimeMaxWeightKg = obj.optDouble("allTimeMaxWeightKg", 0.0).toFloat(),
                        isWeighted = obj.optBoolean("isWeighted", false),
                        progressionHint = obj.optString("progressionHint", "").takeIf { it.isNotBlank() },
                        progressionStatus = obj.optString("progressionStatus", "").takeIf { it.isNotBlank() }
                            ?.let { runCatching { ProgressionStatus.valueOf(it) }.getOrNull() }
                    )
                )
            }

            _state.value = ActiveWorkoutState(
                isActive = true,
                dayId = dayId,
                title = title,
                startTimeEpochMillis = startTime,
                note = note,
                exercises = exercises
            )
        }
    }
}
