package com.example.gymtracker.ui.screens.history

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.example.gymtracker.data.local.AppDatabase
import com.example.gymtracker.data.local.ExerciseDao
import com.example.gymtracker.data.local.ExerciseEntity
import com.example.gymtracker.data.local.SetEntryEntity
import com.example.gymtracker.data.local.WorkoutDao
import com.example.gymtracker.data.local.WorkoutEntity
import com.example.gymtracker.data.local.WorkoutExerciseEntity
import com.example.gymtracker.data.model.MuscleGroup
import com.example.gymtracker.domain.Formulas
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

data class EditablePastSet(
    val uid: String = UUID.randomUUID().toString(),
    val weight: String = "",
    val reps: String = ""
)

data class EditablePastExercise(
    val uid: String = UUID.randomUUID().toString(),
    val exercise: ExerciseEntity,
    val sets: List<EditablePastSet>
)

data class WorkoutEditState(
    val workoutId: Long = 0L,
    val title: String = "",
    val note: String = "",
    val durationMinutes: String = "60",
    val exercises: List<EditablePastExercise> = emptyList(),
    val isLoaded: Boolean = false,
    val isSaving: Boolean = false,
    val saveError: String? = null
)

@HiltViewModel
class WorkoutEditViewModel @Inject constructor(
    private val database: AppDatabase,
    private val workoutDao: WorkoutDao,
    private val exerciseDao: ExerciseDao
) : ViewModel() {

    val allExercises: StateFlow<List<ExerciseEntity>> = exerciseDao.getAllExercises()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _editState = MutableStateFlow(WorkoutEditState())
    val editState: StateFlow<WorkoutEditState> = _editState.asStateFlow()

    private var originalWorkout: WorkoutEntity? = null

    fun loadWorkoutForEdit(workoutId: Long) {
        viewModelScope.launch {
            val details = workoutDao.getWorkoutById(workoutId) ?: return@launch
            originalWorkout = details.workout
            val exList = details.exercises
                .sortedBy { it.workoutExercise.orderIndex }
                .map { ex ->
                    EditablePastExercise(
                        exercise = ex.exercise,
                        sets = ex.sets.sortedBy { it.orderIndex }.map { s ->
                            EditablePastSet(
                                weight = if (s.weightKg > 0f) Formulas.formatNumber(s.weightKg) else "",
                                reps = if (s.reps > 0) s.reps.toString() else ""
                            )
                        }
                    )
                }
            _editState.value = WorkoutEditState(
                workoutId = details.workout.id,
                title = details.workout.title,
                note = details.workout.note,
                durationMinutes = details.workout.durationMinutes.coerceAtLeast(1).toString(),
                exercises = exList,
                isLoaded = true
            )
        }
    }

    fun updateEditTitle(v: String) = _editState.update { it.copy(title = v) }
    fun updateEditNote(v: String) = _editState.update { it.copy(note = v) }
    fun updateEditDuration(v: String) {
        if (v.all { it.isDigit() } && v.length <= 4) _editState.update { it.copy(durationMinutes = v) }
    }

    fun updatePastSetWeight(exIdx: Int, sIdx: Int, weight: String) {
        val clean = weight.replace(',', '.')
        if (clean.isNotEmpty() && !clean.matches(Regex("^\\d{0,4}(\\.\\d{0,2})?$"))) return
        _editState.update { st ->
            st.copy(
                exercises = st.exercises.mapIndexed { i, ex ->
                    if (i == exIdx) ex.copy(
                        sets = ex.sets.mapIndexed { j, s -> if (j == sIdx) s.copy(weight = clean) else s }
                    ) else ex
                }
            )
        }
    }

    fun updatePastSetReps(exIdx: Int, sIdx: Int, reps: String) {
        if (reps.isNotEmpty() && !reps.matches(Regex("^\\d{0,3}$"))) return
        _editState.update { st ->
            st.copy(
                exercises = st.exercises.mapIndexed { i, ex ->
                    if (i == exIdx) ex.copy(
                        sets = ex.sets.mapIndexed { j, s -> if (j == sIdx) s.copy(reps = reps) else s }
                    ) else ex
                }
            )
        }
    }

    fun addPastSet(exIdx: Int) {
        _editState.update { st ->
            st.copy(
                exercises = st.exercises.mapIndexed { i, ex ->
                    if (i == exIdx) {
                        val last = ex.sets.lastOrNull()
                        ex.copy(sets = ex.sets + EditablePastSet(weight = last?.weight ?: "", reps = last?.reps ?: ""))
                    } else ex
                }
            )
        }
    }

    fun removePastSet(exIdx: Int, sIdx: Int) {
        _editState.update { st ->
            st.copy(
                exercises = st.exercises.mapIndexed { i, ex ->
                    if (i == exIdx && sIdx in ex.sets.indices) {
                        ex.copy(sets = ex.sets.toMutableList().also { it.removeAt(sIdx) })
                    } else ex
                }
            )
        }
    }

    fun addExerciseToPastWorkout(exercise: ExerciseEntity) {
        _editState.update { st ->
            st.copy(exercises = st.exercises + EditablePastExercise(exercise = exercise, sets = listOf(EditablePastSet())))
        }
    }

    fun createAndAddCustomExercise(name: String, group: MuscleGroup) {
        viewModelScope.launch {
            val entity = ExerciseEntity(name = name, muscleGroup = group, isCustom = true)
            val id = exerciseDao.insert(entity)
            addExerciseToPastWorkout(entity.copy(id = id))
        }
    }

    fun removeExerciseFromPastWorkout(exIdx: Int) {
        _editState.update { st ->
            if (exIdx !in st.exercises.indices) return@update st
            st.copy(exercises = st.exercises.toMutableList().also { it.removeAt(exIdx) })
        }
    }

    fun toggleFavorite(exercise: ExerciseEntity) {
        viewModelScope.launch { exerciseDao.setFavorite(exercise.id, !exercise.isFavorite) }
    }

    fun clearSaveError() {
        _editState.update { it.copy(saveError = null) }
    }

    fun saveEditedWorkout(onSaved: () -> Unit) {
        val base = originalWorkout ?: return
        val st = _editState.value
        _editState.update { it.copy(isSaving = true, saveError = null) }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                database.withTransaction {
                    workoutDao.updateWorkout(
                        base.copy(
                            title = st.title.trim(),
                            note = st.note.trim(),
                            durationMinutes = st.durationMinutes.toIntOrNull()?.coerceAtLeast(1) ?: base.durationMinutes
                        )
                    )
                    workoutDao.deleteWorkoutExercises(base.id)

                    var order = 0
                    st.exercises.forEach { exItem ->
                        val validSets = exItem.sets.filter {
                            (it.weight.toFloatOrNull() ?: 0f) > 0f || (it.reps.toIntOrNull() ?: 0) > 0
                        }
                        if (validSets.isNotEmpty()) {
                            val weId = workoutDao.insertWorkoutExercise(
                                WorkoutExerciseEntity(
                                    workoutId = base.id,
                                    exerciseId = exItem.exercise.id,
                                    orderIndex = order++
                                )
                            )
                            workoutDao.insertSets(
                                validSets.mapIndexed { idx, s ->
                                    SetEntryEntity(
                                        workoutExerciseId = weId,
                                        weightKg = s.weight.toFloatOrNull() ?: 0f,
                                        reps = s.reps.toIntOrNull() ?: 0,
                                        orderIndex = idx,
                                        isCompleted = true
                                    )
                                }
                            )
                        }
                    }
                }

                withContext(Dispatchers.Main) {
                    _editState.update { it.copy(isSaving = false) }
                    onSaved()
                }
            } catch (e: Exception) {
                Log.e("WorkoutEditViewModel", "Failed to update workout", e)
                _editState.update {
                    it.copy(
                        isSaving = false,
                        saveError = "Не удалось сохранить изменения: ${e.localizedMessage ?: "ошибка базы данных"}"
                    )
                }
            }
        }
    }
}
