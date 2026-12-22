package com.example.gymtracker.service

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class RestTimerState(
    val isRunning: Boolean = false,
    val remainingSeconds: Int = 0,
    val totalSeconds: Int = 90,
    val endTimeElapsedRealtime: Long = 0L,
    val endTimeWallMillis: Long = 0L
)

@Singleton
class RestTimerManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var fallbackTickJob: Job? = null

    private val _state = MutableStateFlow(RestTimerState())
    val state: StateFlow<RestTimerState> = _state.asStateFlow()

    fun start(seconds: Int) {
        val total = seconds.coerceIn(5, 600)
        val endRealtime = SystemClock.elapsedRealtime() + total * 1000L
        val endWall = System.currentTimeMillis() + total * 1000L
        fallbackTickJob?.cancel()
        _state.value = RestTimerState(
            isRunning = true,
            remainingSeconds = total,
            totalSeconds = total,
            endTimeElapsedRealtime = endRealtime,
            endTimeWallMillis = endWall
        )
        if (!sendServiceAction(RestTimerService.ACTION_START, total)) {
            startFallbackTicker()
        }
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
        val endRealtime = SystemClock.elapsedRealtime() + clamped * 1000L
        val endWall = System.currentTimeMillis() + clamped * 1000L
        fallbackTickJob?.cancel()
        _state.value = RestTimerState(
            isRunning = true,
            remainingSeconds = clamped,
            totalSeconds = newTotal,
            endTimeElapsedRealtime = endRealtime,
            endTimeWallMillis = endWall
        )
        if (!sendServiceAction(RestTimerService.ACTION_UPDATE, clamped)) {
            startFallbackTicker()
        }
    }

    fun stop() {
        fallbackTickJob?.cancel()
        _state.value = RestTimerState()
        sendServiceAction(RestTimerService.ACTION_STOP, 0)
    }

    internal fun onTick(remainingSec: Int) {
        fallbackTickJob?.cancel()
        _state.update { it.copy(isRunning = true, remainingSeconds = remainingSec.coerceAtLeast(0)) }
    }

    internal fun onFinished() {
        fallbackTickJob?.cancel()
        _state.value = RestTimerState()
    }

    private fun startFallbackTicker() {
        fallbackTickJob?.cancel()
        fallbackTickJob = scope.launch {
            while (isActive) {
                val endRealtime = _state.value.endTimeElapsedRealtime
                val remainingSec = ((endRealtime - SystemClock.elapsedRealtime() + 500L) / 1000L).toInt()
                if (remainingSec <= 0) {
                    onFinished()
                    break
                }
                _state.update { it.copy(isRunning = true, remainingSeconds = remainingSec) }
                delay(500L)
            }
        }
    }

    private fun sendServiceAction(action: String, seconds: Int): Boolean {
        val intent = Intent(context, RestTimerService::class.java).apply {
            this.action = action
            putExtra(RestTimerService.EXTRA_SECONDS, seconds)
        }
        return try {
            if (action == RestTimerService.ACTION_START && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}
