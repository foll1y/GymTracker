package com.example.gymtracker.data.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

data class WorkoutHealthData(
    val avgHeartRate: Int? = null,
    val maxHeartRate: Int? = null,
    val activeCalories: Int? = null
)

@Singleton
class HealthConnectManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val client: HealthConnectClient? by lazy {
        runCatching {
            if (HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE) {
                HealthConnectClient.getOrCreate(context)
            } else null
        }.getOrNull()
    }

    val permissions = setOf(
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(ExerciseSessionRecord::class)
    )

    fun isAvailable(): Boolean = client != null

    suspend fun hasAllPermissions(): Boolean {
        return runCatching {
            val c = client ?: return false
            c.permissionController.getGrantedPermissions().containsAll(permissions)
        }.getOrDefault(false)
    }

    suspend fun fetchWorkoutHealthData(startEpochMillis: Long, endEpochMillis: Long): WorkoutHealthData {
        val c = client ?: return WorkoutHealthData()
        if (!hasAllPermissions()) return WorkoutHealthData()

        val startInstant = Instant.ofEpochMilli(startEpochMillis)
        val endInstant = Instant.ofEpochMilli(endEpochMillis)
        if (!endInstant.isAfter(startInstant)) return WorkoutHealthData()

        var avgHr: Int? = null
        var maxHr: Int? = null
        var calories: Int? = null

        runCatching {
            val sessionResponse = c.readRecords(
                ReadRecordsRequest(
                    recordType = ExerciseSessionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(
                        startInstant.minusSeconds(600),
                        endInstant.plusSeconds(300)
                    )
                )
            )
            val matchingSession = sessionResponse.records.firstOrNull()
            val effectiveStart = matchingSession?.startTime ?: startInstant
            val effectiveEnd = matchingSession?.endTime ?: endInstant

            val hrResponse = c.readRecords(
                ReadRecordsRequest(
                    recordType = HeartRateRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(effectiveStart, effectiveEnd)
                )
            )
            val samples = hrResponse.records.flatMap { it.samples }
            if (samples.isNotEmpty()) {
                val bpm = samples.map { it.beatsPerMinute }
                avgHr = bpm.average().toInt()
                maxHr = bpm.maxOrNull()?.toInt()
            }

            val activeCalResponse = c.readRecords(
                ReadRecordsRequest(
                    recordType = ActiveCaloriesBurnedRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(effectiveStart, effectiveEnd)
                )
            )
            val activeCal = activeCalResponse.records.sumOf { it.energy.inKilocalories }
            if (activeCal > 0) {
                calories = activeCal.toInt()
            } else {
                val totalCalResponse = c.readRecords(
                    ReadRecordsRequest(
                        recordType = TotalCaloriesBurnedRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(effectiveStart, effectiveEnd)
                    )
                )
                val totalCal = totalCalResponse.records.sumOf { it.energy.inKilocalories }
                if (totalCal > 0) calories = totalCal.toInt()
            }
        }

        return WorkoutHealthData(avgHr, maxHr, calories)
    }
}
