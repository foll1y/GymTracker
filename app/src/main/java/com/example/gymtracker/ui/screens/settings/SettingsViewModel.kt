package com.example.gymtracker.ui.screens.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gymtracker.data.backup.BackupManager
import com.example.gymtracker.data.health.HealthConnectManager
import com.example.gymtracker.data.local.UserPreferences
import com.example.gymtracker.data.model.ThemeMode
import com.example.gymtracker.service.WorkoutReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val userPreferences: UserPreferences,
    private val backupManager: BackupManager,
    val healthConnectManager: HealthConnectManager
) : ViewModel() {

    val themeMode: StateFlow<ThemeMode> = userPreferences.themeMode
    val defaultRestSeconds: StateFlow<Int> = userPreferences.defaultRestSeconds
    val autoStartRestTimer: StateFlow<Boolean> = userPreferences.autoStartRestTimer
    val weeklyGoal: StateFlow<Int> = userPreferences.weeklyGoal
    val reminderEnabled: StateFlow<Boolean> = userPreferences.reminderEnabled
    val reminderHour: StateFlow<Int> = userPreferences.reminderHour

    private val _isHealthConnected = MutableStateFlow(false)
    val isHealthConnected: StateFlow<Boolean> = _isHealthConnected.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        refreshHealthPermissions()
    }

    fun setThemeMode(mode: ThemeMode) = userPreferences.setThemeMode(mode)
    fun setDefaultRestSeconds(seconds: Int) = userPreferences.setDefaultRestSeconds(seconds)
    fun setAutoStartRestTimer(enabled: Boolean) = userPreferences.setAutoStartRestTimer(enabled)

    fun setWeeklyGoal(goal: Int) {
        userPreferences.setWeeklyGoal(goal)
    }

    fun setReminderEnabled(enabled: Boolean) {
        userPreferences.setReminderEnabled(enabled)
        WorkoutReminderScheduler.sync(appContext, enabled, userPreferences.reminderHour.value)
    }

    fun setReminderHour(hour: Int) {
        userPreferences.setReminderHour(hour)
        if (userPreferences.reminderEnabled.value) {
            WorkoutReminderScheduler.sync(appContext, true, hour)
        }
    }

    fun refreshHealthPermissions() {
        viewModelScope.launch {
            _isHealthConnected.value = healthConnectManager.hasAllPermissions()
        }
    }

    fun exportBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            backupManager.exportBackup(context, uri)
                .onSuccess { count -> _statusMessage.value = "Бэкап сохранён (тренировок: $count)" }
                .onFailure { err -> _statusMessage.value = "Ошибка экспорта: ${err.localizedMessage}" }
        }
    }

    fun importBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            backupManager.importBackup(context, uri)
                .onSuccess { s ->
                    _statusMessage.value = "Импортировано: ${s.importedWorkouts} трен., ${s.importedPrograms} прогр."
                }
                .onFailure { err ->
                    _statusMessage.value = "Ошибка импорта: ${err.localizedMessage}"
                }
        }
    }

    fun clearStatus() {
        _statusMessage.value = null
    }
}
