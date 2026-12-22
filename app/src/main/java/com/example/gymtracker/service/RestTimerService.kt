package com.example.gymtracker.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.example.gymtracker.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@AndroidEntryPoint
class RestTimerService : Service() {

    @Inject
    lateinit var timerManager: RestTimerManager

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var tickJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START, ACTION_UPDATE -> {
                val secs = intent.getIntExtra(EXTRA_SECONDS, 90).coerceIn(1, 600)
                startCountdown(secs)
            }
            ACTION_ADJUST -> {
                val delta = intent.getIntExtra(EXTRA_DELTA, 0)
                timerManager.adjust(delta)
            }
            ACTION_STOP -> {
                timerManager.onFinished()
                stopTimerAndSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startCountdown(seconds: Int) {
        tickJob?.cancel()
        val nowRealtime = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val state = timerManager.state.value
        val endRealtime = state.endTimeElapsedRealtime.takeIf { it > nowRealtime }
            ?: (nowRealtime + seconds * 1000L)
        val endWallMillis = state.endTimeWallMillis.takeIf { it > nowWall }
            ?: (nowWall + (endRealtime - nowRealtime))

        startForeground(NOTIFICATION_ID_ONGOING, buildOngoingNotification(endWallMillis))

        tickJob = serviceScope.launch {
            while (isActive) {
                val remainingMs = endRealtime - SystemClock.elapsedRealtime()
                val remainingSec = ((remainingMs + 500L) / 1000L).toInt()
                if (remainingSec <= 0) {
                    timerManager.onFinished()
                    notifyFinished()
                    stopTimerAndSelf()
                    break
                }
                timerManager.onTick(remainingSec)
                delay(500L)
            }
        }
    }

    private fun stopTimerAndSelf() {
        tickJob?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private suspend fun notifyFinished() {
        // Вибрация
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 220, 120, 220), -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(400L)
            }
        }

        // Уведомление об окончании отдыха (дублируется на часы)
        runCatching {
            val openAppIntent = PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val doneNotif = NotificationCompat.Builder(this, CHANNEL_ID_DONE)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("Отдых завершён")
                .setContentText("Пора к следующему подходу!")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openAppIntent)
                .build()
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID_DONE, doneNotif)
        }

        // Ждём завершения звукового сигнала до вызова stopSelf() / serviceScope.cancel()
        withContext(Dispatchers.Default) {
            var tone: ToneGenerator? = null
            try {
                tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
                tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 350)
                delay(450L)
            } catch (_: Exception) {
            } finally {
                runCatching { tone?.release() }
            }
        }
    }

    private fun buildOngoingNotification(endTimeWallMillis: Long): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val add30Intent = PendingIntent.getService(
            this,
            2,
            Intent(this, RestTimerService::class.java).apply {
                action = ACTION_ADJUST
                putExtra(EXTRA_DELTA, 30)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, RestTimerService::class.java).apply {
                action = ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID_ONGOING)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Отдых между подходами")
            .setContentText("Нажмите, чтобы вернуться к тренировке")
            .setWhen(endTimeWallMillis)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "+30с", add30Intent)
            .addAction(0, "Пропустить", stopIntent)
            .build()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID_ONGOING,
                    "Таймер отдыха",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Обратный отсчёт отдыха между подходами"
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID_DONE,
                    "Окончание отдыха",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Уведомление о завершении таймера отдыха"
                }
            )
        }
    }

    override fun onDestroy() {
        tickJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.gymtracker.action.REST_START"
        const val ACTION_UPDATE = "com.example.gymtracker.action.REST_UPDATE"
        const val ACTION_ADJUST = "com.example.gymtracker.action.REST_ADJUST"
        const val ACTION_STOP = "com.example.gymtracker.action.REST_STOP"
        const val EXTRA_SECONDS = "extra_seconds"
        const val EXTRA_DELTA = "extra_delta"

        private const val CHANNEL_ID_ONGOING = "rest_timer_ongoing"
        private const val CHANNEL_ID_DONE = "rest_timer_done"
        private const val NOTIFICATION_ID_ONGOING = 4001
        private const val NOTIFICATION_ID_DONE = 4002
    }
}
