package com.example.gymtracker.ui.navigation

object Routes {
    const val TRAIN = "train"
    const val HISTORY = "history"
    const val PROGRESS = "progress"
    const val WORKOUT = "workout"
    const val PROGRAMS = "programs"
    const val PROGRAM_EDITOR = "program_editor/{programId}"
    const val DAY_EDITOR = "day_editor/{dayId}"
    const val LLM_IMPORT = "llm_import"
    const val WORKOUT_EDIT = "workout_edit/{workoutId}"
    const val SETTINGS = "settings"

    fun programEditor(programId: Long) = "program_editor/$programId"
    fun dayEditor(dayId: Long) = "day_editor/$dayId"
    fun workoutEdit(workoutId: Long) = "workout_edit/$workoutId"
}
