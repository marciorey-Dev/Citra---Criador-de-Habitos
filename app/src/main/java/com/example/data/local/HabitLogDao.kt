package com.example.data.local

import androidx.room.*
import com.example.data.model.HabitLog
import kotlinx.coroutines.flow.Flow

@Dao
interface HabitLogDao {
    @Query("SELECT * FROM habit_logs ORDER BY dateStr DESC, updatedAt DESC")
    fun getAllLogs(): Flow<List<HabitLog>>

    @Query("SELECT * FROM habit_logs WHERE dateStr = :dateStr")
    fun getLogsForDate(dateStr: String): Flow<List<HabitLog>>

    @Query("SELECT * FROM habit_logs WHERE habitId = :habitId AND dateStr = :dateStr LIMIT 1")
    suspend fun getLog(habitId: Long, dateStr: String): HabitLog?

    @Query("SELECT * FROM habit_logs WHERE dateStr = :dateStr")
    suspend fun getLogsForDateSync(dateStr: String): List<HabitLog>

    @Query("SELECT * FROM habit_logs WHERE habitId = :habitId ORDER BY dateStr DESC")
    suspend fun getLogsForHabitSync(habitId: Long): List<HabitLog>

    @Query("SELECT * FROM habit_logs")
    suspend fun getAllLogsSync(): List<HabitLog>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLog(log: HabitLog)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLogs(logs: List<HabitLog>)

    @Query("DELETE FROM habit_logs WHERE habitId = :habitId")
    suspend fun deleteLogsForHabit(habitId: Long)

    @Query("DELETE FROM habit_logs WHERE habitId = :habitId AND dateStr = :dateStr")
    suspend fun deleteLog(habitId: Long, dateStr: String)

    @Query("DELETE FROM habit_logs")
    suspend fun deleteAllLogs()
}
