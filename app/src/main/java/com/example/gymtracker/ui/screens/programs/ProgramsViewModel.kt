package com.example.gymtracker.ui.screens.programs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.example.gymtracker.data.local.*
import com.example.gymtracker.data.model.MuscleGroup
import com.example.gymtracker.data.model.ProgramDayWithExercises
import com.example.gymtracker.data.model.ProgramWithDays
import com.example.gymtracker.domain.ParsedProgramPlan
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProgramsViewModel @Inject constructor(
    private val database: AppDatabase,
    private val programDao: ProgramDao,
    private val exerciseDao: ExerciseDao
) : ViewModel() {

    val programs: StateFlow<List<ProgramWithDays>> = programDao.getAllProgramsWithDays()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allExercises: StateFlow<List<ExerciseEntity>> = exerciseDao.getAllExercises()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun observeProgram(programId: Long): Flow<ProgramWithDays?> = programDao.observeProgramById(programId)
    fun observeDay(dayId: Long): Flow<ProgramDayWithExercises?> = programDao.observeDayById(dayId)

    fun createProgram(title: String, description: String, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val isFirst = programs.value.isEmpty()
            val id = programDao.insertProgram(
                ProgramEntity(title = title.trim(), description = description.trim(), isActive = isFirst)
            )
            onCreated(id)
        }
    }

    fun updateProgram(program: ProgramEntity) {
        viewModelScope.launch { programDao.updateProgram(program) }
    }

    fun deleteProgram(program: ProgramEntity) {
        viewModelScope.launch { programDao.deleteProgram(program) }
    }

    fun setActiveProgram(programId: Long) {
        viewModelScope.launch { programDao.setActiveProgram(programId) }
    }

    fun addDay(programId: Long, name: String, onCreated: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val id = database.withTransaction {
                val nextOrder = programDao.getMaxDayOrderIndex(programId) + 1
                programDao.insertProgramDay(
                    ProgramDayEntity(programId = programId, name = name.trim(), orderIndex = nextOrder)
                )
            }
            onCreated(id)
        }
    }

    fun updateDay(day: ProgramDayEntity) {
        viewModelScope.launch { programDao.updateProgramDay(day) }
    }

    fun deleteDay(dayId: Long) {
        viewModelScope.launch { programDao.deleteProgramDayById(dayId) }
    }

    fun swapDays(orderedDays: List<ProgramDayEntity>, fromIndex: Int, toIndex: Int) {
        if (fromIndex !in orderedDays.indices || toIndex !in orderedDays.indices || fromIndex == toIndex) return
        val mutable = orderedDays.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        viewModelScope.launch {
            database.withTransaction {
                mutable.forEachIndexed { idx, day ->
                    programDao.updateDayOrder(day.id, idx)
                }
            }
        }
    }

    fun addExerciseToDay(dayId: Long, exercise: ExerciseEntity) {
        viewModelScope.launch {
            database.withTransaction {
                val nextOrder = programDao.getMaxPlanExerciseOrderIndex(dayId) + 1
                programDao.insertProgramDayExercise(
                    ProgramDayExerciseEntity(
                        dayId = dayId,
                        exerciseId = exercise.id,
                        orderIndex = nextOrder,
                        targetSets = 3,
                        targetReps = "8-12"
                    )
                )
            }
        }
    }

    fun createAndAddCustomExerciseToDay(dayId: Long, name: String, group: MuscleGroup) {
        viewModelScope.launch {
            database.withTransaction {
                val id = exerciseDao.insert(ExerciseEntity(name = name, muscleGroup = group, isCustom = true))
                val nextOrder = programDao.getMaxPlanExerciseOrderIndex(dayId) + 1
                programDao.insertProgramDayExercise(
                    ProgramDayExerciseEntity(
                        dayId = dayId,
                        exerciseId = id,
                        orderIndex = nextOrder
                    )
                )
            }
        }
    }

    fun updatePlanExercise(item: ProgramDayExerciseEntity) {
        viewModelScope.launch { programDao.updateProgramDayExercise(item) }
    }

    fun removePlanExercise(id: Long) {
        viewModelScope.launch { programDao.deleteProgramDayExerciseById(id) }
    }

    fun swapPlanExercises(orderedItems: List<ProgramDayExerciseEntity>, fromIndex: Int, toIndex: Int) {
        if (fromIndex !in orderedItems.indices || toIndex !in orderedItems.indices || fromIndex == toIndex) return
        val mutable = orderedItems.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        viewModelScope.launch {
            database.withTransaction {
                mutable.forEachIndexed { idx, item ->
                    programDao.updatePlanExerciseOrder(item.id, idx)
                }
            }
        }
    }

    fun toggleFavorite(exercise: ExerciseEntity) {
        viewModelScope.launch { exerciseDao.setFavorite(exercise.id, !exercise.isFavorite) }
    }

    fun importParsedProgram(plan: ParsedProgramPlan, setAsActive: Boolean, onDone: (Long) -> Unit) {
        viewModelScope.launch {
            val programId = database.withTransaction {
                val hasExisting = programDao.getAllProgramsWithDays().first().isNotEmpty()
                val newProgramId = programDao.insertProgram(
                    ProgramEntity(
                        title = plan.title.trim().ifBlank { "Импортированная программа" },
                        description = plan.description.trim(),
                        isActive = false
                    )
                )
                if (setAsActive || !hasExisting) {
                    programDao.setActiveProgram(newProgramId)
                }

                val resolvedByName = exerciseDao.getAllExercises().first()
                    .associate { it.name.lowercase().trim() to it.id }
                    .toMutableMap()

                plan.days.forEachIndexed { dayIdx, dayPlan ->
                    val dayId = programDao.insertProgramDay(
                        ProgramDayEntity(
                            programId = newProgramId,
                            name = dayPlan.name.trim().ifBlank { "День ${dayIdx + 1}" },
                            orderIndex = dayIdx
                        )
                    )
                    dayPlan.exercises.forEachIndexed { exIdx, item ->
                        val normalizedName = item.displayName.trim()
                        val key = normalizedName.lowercase()
                        val exerciseId = item.matchedExercise?.id
                            ?: resolvedByName[key]
                            ?: exerciseDao.insert(
                                ExerciseEntity(
                                    name = normalizedName,
                                    muscleGroup = item.muscleGroup,
                                    isCustom = true
                                )
                            ).also { createdId ->
                                resolvedByName[key] = createdId
                            }

                        programDao.insertProgramDayExercise(
                            ProgramDayExerciseEntity(
                                dayId = dayId,
                                exerciseId = exerciseId,
                                orderIndex = exIdx,
                                targetSets = item.targetSets.coerceIn(1, 15),
                                targetReps = item.targetReps.ifBlank { "8-12" },
                                targetWeightKg = item.targetWeightKg
                            )
                        )
                    }
                }
                newProgramId
            }
            onDone(programId)
        }
    }
}
