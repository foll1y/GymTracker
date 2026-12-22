package com.example.gymtracker.data.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Duration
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
            val matchingSession = selectBestSession(sessionResponse.records, startInstant, endInstant)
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

            val agg = c.aggregate(
                AggregateRequest(
                    metrics = setOf(
                        ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL,
                        TotalCaloriesBurnedRecord.ENERGY_TOTAL
                    ),
                    timeRangeFilter = TimeRangeFilter.between(effectiveStart, effectiveEnd)
                )
            )
            val activeCal = agg[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories ?: 0.0
            if (activeCal > 0.0) {
                calories = activeCal.toInt()
            } else {
                val totalCal = agg[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories ?: 0.0
                if (totalCal > 0.0) calories = totalCal.toInt()
            }
        }

        return WorkoutHealthData(avgHr, maxHr, calories)
    }

    private fun selectBestSession(
        records: List<ExerciseSessionRecord>,
        windowStart: Instant,
        windowEnd: Instant
    ): ExerciseSessionRecord? {
        if (records.isEmpty()) return null
        val overlapping = records.mapNotNull { rec ->
            val overlapStart = maxOf(rec.startTime, windowStart)
            val overlapEnd = minOf(rec.endTime, windowEnd)
            val overlapSec = Duration.between(overlapStart, overlapEnd).seconds
            if (overlapSec > 0L) rec to overlapSec else null
        }
        if (overlapping.isEmpty()) return null

        val gymTypes = setOf(
            ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
            ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING,
            ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS,
            ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT
        )

        return overlapping.maxWithOrNull(
            compareBy<Pair<ExerciseSessionRecord, Long>>(
                { if (it.first.exerciseType in gymTypes) 1 else 0 },
                { it.second }
            )
        )?.first
    }
}
