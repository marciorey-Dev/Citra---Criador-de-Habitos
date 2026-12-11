package com.example.data.local

import androidx.room.*
import com.example.data.model.Task
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Query(
        """
        SELECT * FROM tasks
        ORDER BY
            CASE WHEN isCompleted = 0 AND isWontDo = 0 THEN 0 ELSE 1 END ASC,
            CASE WHEN isCompleted = 0 AND isWontDo = 0 THEN priority ELSE 0 END ASC,
            CASE
                WHEN isCompleted = 1 THEN COALESCE(completedAt, 0)
                WHEN isWontDo = 1 THEN COALESCE(wontDoAt, 0)
                ELSE 0
            END DESC,
            createdAt DESC,
            id DESC
        """
    )
    fun getAllTasks(): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE isCompleted = 0 AND isWontDo = 0 ORDER BY priority ASC, createdAt DESC")
    fun getPendingTasks(): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun getTaskById(id: Long): Task?

    @Query("SELECT * FROM tasks WHERE dueDateText = :dateStr")
    fun getTasksByDate(dateStr: String): Flow<List<Task>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: Task): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTasks(tasks: List<Task>)

    @Update
    suspend fun updateTask(task: Task)

    @Query("UPDATE tasks SET calendarEventId = :calendarEventId, lastCalendarSyncAt = :lastCalendarSyncAt WHERE id = :taskId")
    suspend fun updateCalendarSyncMeta(taskId: Long, calendarEventId: Long?, lastCalendarSyncAt: Long?)

    @Delete
    suspend fun deleteTask(task: Task)

    @Query("DELETE FROM tasks")
    suspend fun deleteAllTasks()

    @Query("SELECT * FROM tasks")
    suspend fun getAllTasksSync(): List<Task>
}
