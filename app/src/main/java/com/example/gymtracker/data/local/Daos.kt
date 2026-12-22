package com.example.gymtracker.data.local

import androidx.room.*
import com.example.gymtracker.data.model.ProgramDayWithExercises
import com.example.gymtracker.data.model.ProgramWithDays
import com.example.gymtracker.data.model.WorkoutWithDetails
import kotlinx.coroutines.flow.Flow

data class RawHistoryEntry(
    val dateEpochMillis: Long,
    val weightKg: Float,
    val reps: Int
)

data class WorkoutDateRow(
    val id: Long,
    val dateEpochMillis: Long,
    val programDayId: Long?
)

data class WorkoutExerciseLink(
    val workoutId: Long,
    val exerciseId: Long
)

@Dao
interface ExerciseDao {
    @Query("SELECT * FROM exercises ORDER BY isFavorite DESC, lastUsedAt DESC, name ASC")
    fun getAllExercises(): Flow<List<ExerciseEntity>>

    @Query("SELECT COUNT(*) FROM exercises")
    suspend fun getExerciseCount(): Int

    @Query("SELECT * FROM exercises WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ExerciseEntity?

    @Query("SELECT * FROM exercises WHERE LOWER(TRIM(name)) = LOWER(TRIM(:name)) LIMIT 1")
    suspend fun getByNameIgnoreCase(name: String): ExerciseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(exercise: ExerciseEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(exercises: List<ExerciseEntity>)

    @Query("UPDATE exercises SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun setFavorite(id: Long, isFavorite: Boolean)

    @Query("UPDATE exercises SET lastUsedAt = :timestamp WHERE id = :id")
    suspend fun markUsed(id: Long, timestamp: Long)
}

@Dao
interface WorkoutDao {
    @Transaction
    @Query("SELECT * FROM workouts ORDER BY dateEpochMillis DESC")
    fun getAllWorkouts(): Flow<List<WorkoutWithDetails>>

    @Transaction
    @Query("SELECT * FROM workouts WHERE id = :workoutId LIMIT 1")
    suspend fun getWorkoutById(workoutId: Long): WorkoutWithDetails?

    @Insert
    suspend fun insertWorkout(workout: WorkoutEntity): Long

    @Update
    suspend fun updateWorkout(workout: WorkoutEntity)

    @Delete
    suspend fun deleteWorkout(workout: WorkoutEntity)

    @Query("DELETE FROM workout_exercises WHERE workoutId = :workoutId")
    suspend fun deleteWorkoutExercises(workoutId: Long)

    @Insert
    suspend fun insertWorkoutExercise(item: WorkoutExerciseEntity): Long

    @Insert
    suspend fun insertSets(sets: List<SetEntryEntity>)

    @Query("SELECT id, dateEpochMillis, programDayId FROM workouts ORDER BY dateEpochMillis DESC")
    suspend fun getWorkoutDateRows(): List<WorkoutDateRow>

    @Query("SELECT workoutId, exerciseId FROM workout_exercises WHERE workoutId IN (:workoutIds)")
    suspend fun getExerciseLinksForWorkouts(workoutIds: List<Long>): List<WorkoutExerciseLink>

    @Query("UPDATE workouts SET note = :note WHERE id = :workoutId")
    suspend fun updateWorkoutNote(workoutId: Long, note: String)

    @Query("UPDATE workouts SET avgHeartRate = :avgHr, maxHeartRate = :maxHr, activeCalories = :calories WHERE id = :workoutId")
    suspend fun updateWorkoutHealthStats(workoutId: Long, avgHr: Int?, maxHr: Int?, calories: Int?)

    @Query(
        """
        SELECT s.* FROM set_entries s
        INNER JOIN workout_exercises we ON s.workoutExerciseId = we.id
        INNER JOIN workouts w ON we.workoutId = w.id
        WHERE we.exerciseId = :exerciseId
          AND w.id = (
            SELECT w2.id FROM workouts w2
            INNER JOIN workout_exercises we2 ON we2.workoutId = w2.id
            WHERE we2.exerciseId = :exerciseId
            ORDER BY w2.dateEpochMillis DESC
            LIMIT 1
          )
        ORDER BY s.orderIndex ASC
        """
    )
    suspend fun getLastSetsForExercise(exerciseId: Long): List<SetEntryEntity>

    @Query(
        """
        SELECT w.dateEpochMillis, s.weightKg, s.reps
        FROM set_entries s
        INNER JOIN workout_exercises we ON s.workoutExerciseId = we.id
        INNER JOIN workouts w ON we.workoutId = w.id
        WHERE we.exerciseId = :exerciseId AND s.isCompleted = 1
        ORDER BY w.dateEpochMillis ASC, s.orderIndex ASC
        """
    )
    fun getExerciseHistory(exerciseId: Long): Flow<List<RawHistoryEntry>>
}

@Dao
interface ProgramDao {
    @Transaction
    @Query("SELECT * FROM programs ORDER BY isActive DESC, id ASC")
    fun getAllProgramsWithDays(): Flow<List<ProgramWithDays>>

    @Transaction
    @Query("SELECT * FROM programs WHERE isActive = 1 LIMIT 1")
    fun getActiveProgram(): Flow<ProgramWithDays?>

    @Transaction
    @Query("SELECT * FROM programs WHERE id = :programId LIMIT 1")
    fun observeProgramById(programId: Long): Flow<ProgramWithDays?>

    @Transaction
    @Query("SELECT * FROM program_days WHERE id = :dayId LIMIT 1")
    fun observeDayById(dayId: Long): Flow<ProgramDayWithExercises?>

    @Transaction
    @Query("SELECT * FROM program_days WHERE id = :dayId LIMIT 1")
    suspend fun getDayWithExercisesById(dayId: Long): ProgramDayWithExercises?

    @Insert
    suspend fun insertProgram(program: ProgramEntity): Long

    @Update
    suspend fun updateProgram(program: ProgramEntity)

    @Delete
    suspend fun deleteProgram(program: ProgramEntity)

    @Query("UPDATE programs SET isActive = 0")
    suspend fun clearAllActive()

    @Query("UPDATE programs SET isActive = 1 WHERE id = :programId")
    suspend fun setActive(programId: Long)

    @Transaction
    suspend fun setActiveProgram(programId: Long) {
        clearAllActive()
        setActive(programId)
    }

    @Insert
    suspend fun insertProgramDay(day: ProgramDayEntity): Long

    @Update
    suspend fun updateProgramDay(day: ProgramDayEntity)

    @Query("DELETE FROM program_days WHERE id = :dayId")
    suspend fun deleteProgramDayById(dayId: Long)

    @Insert
    suspend fun insertProgramDayExercise(item: ProgramDayExerciseEntity): Long

    @Update
    suspend fun updateProgramDayExercise(item: ProgramDayExerciseEntity)

    @Query("DELETE FROM program_day_exercises WHERE id = :id")
    suspend fun deleteProgramDayExerciseById(id: Long)

    @Query("SELECT COALESCE(MAX(orderIndex), -1) FROM program_days WHERE programId = :programId")
    suspend fun getMaxDayOrderIndex(programId: Long): Int

    @Query("SELECT COALESCE(MAX(orderIndex), -1) FROM program_day_exercises WHERE dayId = :dayId")
    suspend fun getMaxPlanExerciseOrderIndex(dayId: Long): Int

    @Query("UPDATE program_day_exercises SET orderIndex = :orderIndex WHERE id = :id")
    suspend fun updatePlanExerciseOrder(id: Long, orderIndex: Int)

    @Query("UPDATE program_days SET orderIndex = :orderIndex WHERE id = :id")
    suspend fun updateDayOrder(id: Long, orderIndex: Int)
}
