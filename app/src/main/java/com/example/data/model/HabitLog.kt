package com.example.data.model

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "habit_logs",
    primaryKeys = ["habitId", "dateStr"],
    indices = [
        Index(value = ["habitId"]),
        Index(value = ["dateStr"])
    ]
)
data class HabitLog(
    val habitId: Long,
    val dateStr: String, // "YYYY-MM-DD"
    val progressValue: Int = 0,
    val focusedMinutes: Int = 0,
    val status: String = STATUS_PENDING, // PENDING, COMPLETED, CLEAN, RELAPSED
    val dailyNoteSnippet: String = "",
    val updatedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_COMPLETED = "COMPLETED"
        const val STATUS_CLEAN = "CLEAN"
        const val STATUS_RELAPSED = "RELAPSED"
    }
}
