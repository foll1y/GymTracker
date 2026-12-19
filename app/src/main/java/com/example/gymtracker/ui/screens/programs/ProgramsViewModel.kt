package com.example.gymtracker.ui.screens.programs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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

    fun addDay(programId: Long, name: String, orderIndex: Int, onCreated: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val id = programDao.insertProgramDay(
                ProgramDayEntity(programId = programId, name = name.trim(), orderIndex = orderIndex)
            )
            onCreated(id)
        }
    }

    fun updateDay(day: ProgramDayEntity) {
        viewModelScope.launch { programDao.updateProgramDay(day) }
    }

    fun deleteDay(dayId: Long) {
        viewModelScope.launch { programDao.deleteProgramDayById(dayId) }
    }

    fun swapDays(day1: ProgramDayEntity, day2: ProgramDayEntity) {
        viewModelScope.launch {
            programDao.updateDayOrder(day1.id, day2.orderIndex)
            programDao.updateDayOrder(day2.id, day1.orderIndex)
        }
    }

    fun addExerciseToDay(dayId: Long, exercise: ExerciseEntity, orderIndex: Int) {
        viewModelScope.launch {
            programDao.insertProgramDayExercise(
                ProgramDayExerciseEntity(
                    dayId = dayId,
                    exerciseId = exercise.id,
                    orderIndex = orderIndex,
                    targetSets = 3,
                    targetReps = "8-12"
                )
            )
        }
    }

    fun createAndAddCustomExerciseToDay(dayId: Long, name: String, group: MuscleGroup, orderIndex: Int) {
        viewModelScope.launch {
            val id = exerciseDao.insert(ExerciseEntity(name = name, muscleGroup = group, isCustom = true))
            programDao.insertProgramDayExercise(
                ProgramDayExerciseEntity(
                    dayId = dayId,
                    exerciseId = id,
                    orderIndex = orderIndex
                )
            )
        }
    }

    fun updatePlanExercise(item: ProgramDayExerciseEntity) {
        viewModelScope.launch { programDao.updateProgramDayExercise(item) }
    }

    fun removePlanExercise(id: Long) {
        viewModelScope.launch { programDao.deleteProgramDayExerciseById(id) }
    }

    fun swapPlanExercises(a: ProgramDayExerciseEntity, b: ProgramDayExerciseEntity) {
        viewModelScope.launch {
            programDao.updatePlanExerciseOrder(a.id, b.orderIndex)
            programDao.updatePlanExerciseOrder(b.id, a.orderIndex)
        }
    }

    fun toggleFavorite(exercise: ExerciseEntity) {
        viewModelScope.launch { exerciseDao.setFavorite(exercise.id, !exercise.isFavorite) }
    }

    fun importParsedProgram(plan: ParsedProgramPlan, setAsActive: Boolean, onDone: (Long) -> Unit) {
        viewModelScope.launch {
            val programId = programDao.insertProgram(
                ProgramEntity(
                    title = plan.title.trim().ifBlank { "Импортированная программа" },
                    description = plan.description.trim(),
                    isActive = false
                )
            )
            if (setAsActive || programs.value.isEmpty()) {
                programDao.setActiveProgram(programId)
            }

            plan.days.forEachIndexed { dayIdx, dayPlan ->
                val dayId = programDao.insertProgramDay(
                    ProgramDayEntity(
                        programId = programId,
                        name = dayPlan.name.trim().ifBlank { "День ${dayIdx + 1}" },
                        orderIndex = dayIdx
                    )
                )
                dayPlan.exercises.forEachIndexed { exIdx, item ->
                    val exerciseId = item.matchedExercise?.id ?: exerciseDao.insert(
                        ExerciseEntity(
                            name = item.displayName.trim(),
                            muscleGroup = item.muscleGroup,
                            isCustom = true
                        )
                    )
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
            onDone(programId)
        }
    }
}
