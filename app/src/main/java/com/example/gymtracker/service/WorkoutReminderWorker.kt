package com.example.gymtracker.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.example.gymtracker.MainActivity
import com.example.gymtracker.data.local.AppDatabase
import com.example.gymtracker.data.local.UserPreferences
import com.example.gymtracker.domain.NextDayResolver
import com.example.gymtracker.domain.PastWorkoutRef
import com.example.gymtracker.domain.PlanDayRef
import com.example.gymtracker.domain.ReminderDecisionEngine
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReminderWorkerEntryPoint {
    fun database(): AppDatabase
    fun userPreferences(): UserPreferences
}

class WorkoutReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val ep = EntryPointAccessors.fromApplication(applicationContext, ReminderWorkerEntryPoint::class.java)
        val prefs = ep.userPreferences()
        if (!prefs.reminderEnabled.value) return Result.success()

        val db = ep.database()
        val rows = db.workoutDao().getWorkoutDateRows()
        val activeProgram = db.programDao().getActiveProgram().first()

        val zone = ZoneId.systemDefault()
        val workoutDates = rows.map {
            Instant.ofEpochMilli(it.dateEpochMillis).atZone(zone).toLocalDate()
        }.toSet()

        val recentRows = rows.take(10)
        val exerciseIdsByWorkoutId = if (recentRows.isNotEmpty()) {
            db.workoutDao().getExerciseLinksForWorkouts(recentRows.map { it.id })
                .groupBy({ it.workoutId }, { it.exerciseId })
                .mapValues { it.value.toSet() }
        } else {
            emptyMap()
        }

        val sortedDays = activeProgram?.days?.sortedBy { it.day.orderIndex } ?: emptyList()
        val nextDayName = NextDayResolver.resolveNextDay(
            sortedDays = sortedDays.map { d ->
                PlanDayRef(
                    dayId = d.day.id,
                    name = d.day.name,
                    exerciseIds = d.exercises.map { it.exercise.id }.toSet()
                )
            },
            recentWorkoutsDesc = recentRows.map { r ->
                PastWorkoutRef(
                    programDayId = r.programDayId,
                    exerciseIds = exerciseIdsByWorkoutId[r.id].orEmpty()
                )
            }
        )?.name

        val decision = ReminderDecisionEngine.evaluate(
            workoutDates = workoutDates,
            today = LocalDate.now(),
            weeklyGoal = prefs.weeklyGoal.value,
            nextDayName = nextDayName
        )

        if (decision.shouldNotify) {
            postNotification(decision.title, decision.body)
        }

        // Планируем следующую проверку на завтра в тот же час
        WorkoutReminderScheduler.scheduleNext(applicationContext, prefs.reminderHour.value, forceTomorrow = true)
        return Result.success()
    }

    private fun postNotification(title: String, body: String) {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Напоминания о тренировках",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Умные напоминания по вашей недельной цели"
                }
            )
        }

        val openIntent = PendingIntent.getActivity(
            applicationContext,
            10,
            Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()

        runCatching { nm.notify(NOTIFICATION_ID, notif) }
    }

    companion object {
        private const val CHANNEL_ID = "workout_reminders"
        private const val NOTIFICATION_ID = 4010
    }
}

object WorkoutReminderScheduler {
    private const val WORK_NAME = "gym_tracker_weekly_reminder"

    fun sync(context: Context, enabled: Boolean, hour: Int) {
        if (!enabled) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        } else {
            scheduleNext(context, hour, forceTomorrow = false)
        }
    }

    fun scheduleNext(context: Context, hour: Int, forceTomorrow: Boolean) {
        val now = LocalDateTime.now()
        var target = now.withHour(hour.coerceIn(7, 22)).withMinute(0).withSecond(0).withNano(0)
        if (forceTomorrow || !target.isAfter(now)) {
            target = target.plusDays(1)
        }
        val delayMinutes = Duration.between(now, target).toMinutes().coerceAtLeast(1L)

        val request = OneTimeWorkRequestBuilder<WorkoutReminderWorker>()
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }
}
