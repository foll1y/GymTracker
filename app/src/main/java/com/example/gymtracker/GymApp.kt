package com.example.gymtracker

import android.app.Application
import com.example.gymtracker.data.local.ExerciseCatalogSeeder
import com.example.gymtracker.data.local.UserPreferences
import com.example.gymtracker.service.WorkoutReminderScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class GymApp : Application() {

    @Inject
    lateinit var catalogSeeder: ExerciseCatalogSeeder

    @Inject
    lateinit var userPreferences: UserPreferences

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            catalogSeeder.seedIfEmpty()
        }
        WorkoutReminderScheduler.sync(
            context = this,
            enabled = userPreferences.reminderEnabled.value,
            hour = userPreferences.reminderHour.value
        )
    }
}
