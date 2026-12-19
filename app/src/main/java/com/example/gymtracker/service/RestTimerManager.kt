package com.example.gymtracker.service

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

data class RestTimerState(
    val isRunning: Boolean = false,
    val remainingSeconds: Int = 0,
    val totalSeconds: Int = 90,
    val endTimeElapsedRealtime: Long = 0L
)

@Singleton
class RestTimerManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val _state = MutableStateFlow(RestTimerState())
    val state: StateFlow<RestTimerState> = _state.asStateFlow()

    fun start(seconds: Int) {
        val total = seconds.coerceIn(5, 600)
        val endRealtime = SystemClock.elapsedRealtime() + total * 1000L
        _state.value = RestTimerState(
            isRunning = true,
            remainingSeconds = total,
            totalSeconds = total,
            endTimeElapsedRealtime = endRealtime
        )
        sendServiceAction(RestTimerService.ACTION_START, total)
    }

    fun adjust(deltaSeconds: Int) {
        val current = _state.value
        if (!current.isRunning) return
        val newRemaining = ((current.endTimeElapsedRealtime - SystemClock.elapsedRealtime()) / 1000L)
            .toInt() + deltaSeconds
        if (newRemaining <= 0) {
            stop()
            return
        }
        val clamped = newRemaining.coerceIn(1, 600)
        val newTotal = maxOf(current.totalSeconds, clamped)
        _state.value = RestTimerState(
            isRunning = true,
            remainingSeconds = clamped,
            totalSeconds = newTotal,
            endTimeElapsedRealtime = SystemClock.elapsedRealtime() + clamped * 1000L
        )
        sendServiceAction(RestTimerService.ACTION_UPDATE, clamped)
    }

    fun stop() {
        _state.value = RestTimerState()
        sendServiceAction(RestTimerService.ACTION_STOP, 0)
    }

    internal fun onTick(remainingSec: Int) {
        _state.update { it.copy(isRunning = true, remainingSeconds = remainingSec.coerceAtLeast(0)) }
    }

    internal fun onFinished() {
        _state.value = RestTimerState()
    }

    private fun sendServiceAction(action: String, seconds: Int) {
        val intent = Intent(context, RestTimerService::class.java).apply {
            this.action = action
            putExtra(RestTimerService.EXTRA_SECONDS, seconds)
        }
        try {
            if (action == RestTimerService.ACTION_START && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (_: Exception) {
            // Fallback: если ОС запретила FGS, состояние остаётся доступным
        }
    }
}
