package com.example.gymtracker.data.local

import android.content.Context
import com.example.gymtracker.data.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UserPreferences @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences("gym_tracker_v3_prefs", Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(loadThemeMode())
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _defaultRestSeconds = MutableStateFlow(prefs.getInt(KEY_REST_SECONDS, 90))
    val defaultRestSeconds: StateFlow<Int> = _defaultRestSeconds.asStateFlow()

    private val _autoStartRestTimer = MutableStateFlow(prefs.getBoolean(KEY_AUTO_REST, true))
    val autoStartRestTimer: StateFlow<Boolean> = _autoStartRestTimer.asStateFlow()

    private val _hasWorkoutDraft = MutableStateFlow(prefs.contains(KEY_WORKOUT_DRAFT))
    val hasWorkoutDraft: StateFlow<Boolean> = _hasWorkoutDraft.asStateFlow()

    private val _weeklyGoal = MutableStateFlow(prefs.getInt(KEY_WEEKLY_GOAL, 3))
    val weeklyGoal: StateFlow<Int> = _weeklyGoal.asStateFlow()

    private val _reminderEnabled = MutableStateFlow(prefs.getBoolean(KEY_REMINDER_ENABLED, false))
    val reminderEnabled: StateFlow<Boolean> = _reminderEnabled.asStateFlow()

    private val _reminderHour = MutableStateFlow(prefs.getInt(KEY_REMINDER_HOUR, 18))
    val reminderHour: StateFlow<Int> = _reminderHour.asStateFlow()

    private fun loadThemeMode(): ThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, ThemeMode.DARK.name) ?: ThemeMode.DARK.name
        return runCatching { ThemeMode.valueOf(raw) }.getOrDefault(ThemeMode.DARK)
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _themeMode.value = mode
    }

    fun setDefaultRestSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(15, 300)
        prefs.edit().putInt(KEY_REST_SECONDS, clamped).apply()
        _defaultRestSeconds.value = clamped
    }

    fun setAutoStartRestTimer(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_REST, enabled).apply()
        _autoStartRestTimer.value = enabled
    }

    fun saveWorkoutDraft(json: String) {
        prefs.edit().putString(KEY_WORKOUT_DRAFT, json).apply()
        _hasWorkoutDraft.value = true
    }

    fun loadWorkoutDraft(): String? = prefs.getString(KEY_WORKOUT_DRAFT, null)

    fun clearWorkoutDraft() {
        prefs.edit().remove(KEY_WORKOUT_DRAFT).apply()
        _hasWorkoutDraft.value = false
    }

    fun setWeeklyGoal(goal: Int) {
        val clamped = goal.coerceIn(1, 7)
        prefs.edit().putInt(KEY_WEEKLY_GOAL, clamped).apply()
        _weeklyGoal.value = clamped
    }

    fun setReminderEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REMINDER_ENABLED, enabled).apply()
        _reminderEnabled.value = enabled
    }

    fun setReminderHour(hour: Int) {
        val clamped = hour.coerceIn(7, 22)
        prefs.edit().putInt(KEY_REMINDER_HOUR, clamped).apply()
        _reminderHour.value = clamped
    }

    companion object {
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_REST_SECONDS = "default_rest_seconds"
        private const val KEY_AUTO_REST = "auto_start_rest_timer"
        private const val KEY_WORKOUT_DRAFT = "active_workout_draft_json"
        private const val KEY_WEEKLY_GOAL = "weekly_workout_goal"
        private const val KEY_REMINDER_ENABLED = "workout_reminder_enabled"
        private const val KEY_REMINDER_HOUR = "workout_reminder_hour"
    }
}
