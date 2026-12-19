package com.example.gymtracker.domain

import com.example.gymtracker.data.local.RawHistoryEntry
import com.example.gymtracker.data.model.ExerciseType
import com.example.gymtracker.data.model.MuscleGroup
import kotlin.math.floor
import kotlin.math.roundToInt

enum class ProgressionStatus {
    INCREASE,       // 2+ consecutive sessions hit top of range -> +step
    CONSOLIDATE,    // 1st session hit top of range -> hold weight to confirm (1/2)
    BUILD_REPS,     // below top of range -> keep weight, push reps
    DELOAD,         // 2+ consecutive sessions below min of range -> -step
    REP_RANGE_SHIFT // target rep range shifted -> recalc from average 1RM
}

data class ProgressionRecommendation(
    val suggestedWeightKg: Float,
    val suggestedReps: Int,
    val deltaKg: Float,
    val status: ProgressionStatus,
    val hintText: String
)

object ProgressionEngine {

    /**
     * Парсит строку диапазона повторений ("8-12", "10", "6–8") в пару (minReps, maxReps).
     */
    fun parseRepRange(targetReps: String): Pair<Int, Int> {
        val nums = Regex("\\d+").findAll(targetReps).mapNotNull { it.value.toIntOrNull() }.toList()
        return when {
            nums.size >= 2 -> {
                val a = nums[0].coerceIn(1, 50)
                val b = nums[1].coerceIn(1, 50)
                minOf(a, b) to maxOf(a, b)
            }
            nums.size == 1 -> {
                val v = nums[0].coerceIn(1, 50)
                v to v
            }
            else -> 8 to 12
        }
    }

    /**
     * Мягкий шаг веса в зависимости от снаряда и группы мышц.
     */
    fun weightStepKg(equipment: String, muscleGroup: MuscleGroup): Float {
        val eq = equipment.trim().lowercase()
        return when {
            eq == "гантели" && (muscleGroup == MuscleGroup.ARMS || muscleGroup == MuscleGroup.SHOULDERS) -> 1f
            eq == "гантели" || eq == "гиря" -> 2f
            else -> 2.5f
        }
    }

    /**
     * Расчёт рекомендуемого веса и повторений на следующую тренировку
     * по окну последних 2–3 тренировок (без резких скачков).
     */
    fun recommend(
        history: List<RawHistoryEntry>,
        targetRepsText: String,
        equipment: String,
        muscleGroup: MuscleGroup,
        exerciseType: ExerciseType
    ): ProgressionRecommendation? {
        if (exerciseType == ExerciseType.BODYWEIGHT_ONLY) return null

        val sessions = history
            .filter { it.weightKg > 0f && it.reps > 0 }
            .groupBy { it.dateEpochMillis }
            .entries
            .sortedByDescending { it.key }
            .take(3)
            .map { it.value }

        if (sessions.isEmpty()) return null

        val (minReps, maxReps) = parseRepRange(targetRepsText)
        val step = weightStepKg(equipment, muscleGroup)

        val lastSession = sessions.first()
        val lastWeight = mostCommonOrMaxWeight(lastSession)
        val lastAvgReps = lastSession.map { it.reps }.average().toFloat()

        // 1. Если целевой диапазон сильно отличается от привычных повторений (>= 4 повт. разница)
        if (lastAvgReps > maxReps + 4f || lastAvgReps < minReps - 4f) {
            val avg1Rm = sessions.map { sets ->
                sets.maxOf { Formulas.calculate1RM(it.weightKg, it.reps) }
            }.average().toFloat()
            val targetMidReps = ((minReps + maxReps) / 2f).roundToInt().coerceAtLeast(1)
            val rawTarget = if (targetMidReps == 1) avg1Rm else avg1Rm / (1f + targetMidReps / 30f)
            val rounded = roundDownToStep(rawTarget, step).coerceAtLeast(step)
            return ProgressionRecommendation(
                suggestedWeightKg = rounded,
                suggestedReps = minReps,
                deltaKg = Formulas.roundOneDecimal(rounded - lastWeight),
                status = ProgressionStatus.REP_RANGE_SHIFT,
                hintText = "${Formulas.formatWeightKg(rounded)} × $minReps • пересчёт под новый диапазон"
            )
        }

        // Проверяем, сколько последних тренировок подряд закрыли верх диапазона на этом же (или большем) весе
        val consecutiveTopHits = sessions.takeWhile { sets ->
            val w = mostCommonOrMaxWeight(sets)
            val allHitTop = sets.all { it.reps >= maxReps }
            w >= lastWeight - 0.1f && allHitTop
        }.size

        if (consecutiveTopHits >= 2) {
            val nextWeight = Formulas.roundOneDecimal(lastWeight + step)
            return ProgressionRecommendation(
                suggestedWeightKg = nextWeight,
                suggestedReps = minReps,
                deltaKg = step,
                status = ProgressionStatus.INCREASE,
                hintText = "${Formulas.formatWeightKg(nextWeight)} × $minReps • +${Formulas.formatNumber(step)} кг (вес закреплён)"
            )
        }

        if (consecutiveTopHits == 1) {
            return ProgressionRecommendation(
                suggestedWeightKg = lastWeight,
                suggestedReps = maxReps,
                deltaKg = 0f,
                status = ProgressionStatus.CONSOLIDATE,
                hintText = "${Formulas.formatWeightKg(lastWeight)} × $maxReps • закрепи вес (1/2)"
            )
        }

        // Проверяем системный спад: 2+ тренировки подряд все/средние повторения ниже нижней границы
        val consecutiveMisses = sessions.takeWhile { sets ->
            val w = mostCommonOrMaxWeight(sets)
            val avgReps = sets.map { it.reps }.average()
            w >= lastWeight - 0.1f && avgReps < minReps
        }.size

        if (consecutiveMisses >= 2 && lastWeight > step) {
            val deloadWeight = Formulas.roundOneDecimal((lastWeight - step).coerceAtLeast(step))
            return ProgressionRecommendation(
                suggestedWeightKg = deloadWeight,
                suggestedReps = minReps,
                deltaKg = -step,
                status = ProgressionStatus.DELOAD,
                hintText = "${Formulas.formatWeightKg(deloadWeight)} × $minReps • лёгкий откат после 2 тяжёлых сессий"
            )
        }

        // Обычный рабочий прогресс: добираем повторения на том же весе
        val nextReps = (lastSession.minOf { it.reps } + 1).coerceIn(minReps, maxReps)
        return ProgressionRecommendation(
            suggestedWeightKg = lastWeight,
            suggestedReps = nextReps,
            deltaKg = 0f,
            status = ProgressionStatus.BUILD_REPS,
            hintText = "${Formulas.formatWeightKg(lastWeight)} × $nextReps • добирай повторения до $maxReps"
        )
    }

    private fun mostCommonOrMaxWeight(sets: List<RawHistoryEntry>): Float {
        return sets.groupingBy { it.weightKg }.eachCount()
            .maxWithOrNull(compareBy<Map.Entry<Float, Int>> { it.value }.thenBy { it.key })
            ?.key ?: sets.maxOf { it.weightKg }
    }

    private fun roundDownToStep(value: Float, step: Float): Float {
        if (step <= 0f) return Formulas.roundOneDecimal(value)
        return Formulas.roundOneDecimal(floor((value / step).toDouble()).toFloat() * step)
    }
}
