package com.example.gymtracker.domain

data class PlanDayRef(
    val dayId: Long,
    val name: String,
    val exerciseIds: Set<Long>
)

data class PastWorkoutRef(
    val programDayId: Long?,
    val exerciseIds: Set<Long>
)

object NextDayResolver {

    /**
     * Определяет следующий тренировочный день программы:
     * 1) Проходит по последним тренировкам (от новых к старым).
     * 2) Сначала ищет точное совпадение по programDayId.
     * 3) Если programDayId не задан (старые тренировки), ищет совпадение >= 50% упражнений дня.
     * 4) Свободные тренировки пропускает, чтобы не сбрасывать ротацию обратно на День 1.
     */
    fun resolveNextDay(
        sortedDays: List<PlanDayRef>,
        recentWorkoutsDesc: List<PastWorkoutRef>
    ): PlanDayRef? {
        if (sortedDays.isEmpty()) return null
        if (sortedDays.size == 1) return sortedDays.first()

        for (workout in recentWorkoutsDesc) {
            if (workout.programDayId != null) {
                val matchedIdx = sortedDays.indexOfFirst { it.dayId == workout.programDayId }
                if (matchedIdx >= 0) {
                    return sortedDays[(matchedIdx + 1) % sortedDays.size]
                }
            } else {
                val matchedIdx = sortedDays.indexOfFirst { d ->
                    d.exerciseIds.isNotEmpty() &&
                        d.exerciseIds.intersect(workout.exerciseIds).size >= (d.exerciseIds.size + 1) / 2
                }
                if (matchedIdx >= 0) {
                    return sortedDays[(matchedIdx + 1) % sortedDays.size]
                }
            }
        }

        return sortedDays.first()
    }
}
