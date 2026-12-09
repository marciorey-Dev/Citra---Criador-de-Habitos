package com.example.data.local

import androidx.room.*
import com.example.data.model.Note
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes WHERE isDeleted = 0 AND pendingPermanentDelete = 0 AND isArchived = 0 ORDER BY isPinned DESC, updatedAt DESC")
    fun getAllNotes(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE isDeleted = 0 AND pendingPermanentDelete = 0 AND isArchived = 1 ORDER BY updatedAt DESC")
    fun getArchivedNotes(): Flow<List<Note>>

    @Query("UPDATE notes SET isArchived = :isArchived, updatedAt = :updatedAt WHERE id = :id AND pendingPermanentDelete = 0")
    suspend fun setArchived(id: Long, isArchived: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("SELECT * FROM notes WHERE isDeleted = 1 AND pendingPermanentDelete = 0 ORDER BY deletedAt DESC")
    fun getTrashNotes(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE isDeleted = 0 AND pendingPermanentDelete = 0 AND isArchived = 0 AND (title LIKE '%' || :query || '%' OR content LIKE '%' || :query || '%') ORDER BY isPinned DESC, updatedAt DESC")
    fun searchNotes(query: String): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE isDeleted = 0 AND pendingPermanentDelete = 0 AND category = :category ORDER BY isPinned DESC, updatedAt DESC")
    fun getNotesByCategory(category: String): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE isDeleted = 0 AND pendingPermanentDelete = 0 AND associatedDate = :dateStr ORDER BY isPinned DESC, updatedAt DESC")
    fun getNotesByDate(dateStr: String): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE isDeleted = 0 AND pendingPermanentDelete = 0 AND associatedDate = :dateStr ORDER BY isPinned DESC, updatedAt DESC")
    suspend fun getNotesByDateSync(dateStr: String): List<Note>

    @Query("SELECT * FROM notes WHERE id = :id AND pendingPermanentDelete = 0 LIMIT 1")
    suspend fun getNoteById(id: Long): Note?

    @Query("SELECT * FROM notes WHERE uuid = :uuid AND pendingPermanentDelete = 0 LIMIT 1")
    suspend fun getNoteByUuid(uuid: String): Note?

    @Query("SELECT * FROM notes WHERE title = :title AND isDeleted = 0 AND pendingPermanentDelete = 0 LIMIT 1")
    suspend fun getNoteByTitle(title: String): Note?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: Note): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotes(notes: List<Note>)

    @Update
    suspend fun updateNote(note: Note)

    @Query("UPDATE notes SET isDeleted = 1, deletedAt = :timestamp WHERE id = :id AND pendingPermanentDelete = 0")
    suspend fun moveToTrash(id: Long, timestamp: Long)

    @Query("UPDATE notes SET isDeleted = 0, deletedAt = NULL WHERE id = :id AND pendingPermanentDelete = 0")
    suspend fun restoreFromTrash(id: Long)

    @Query("UPDATE notes SET pendingPermanentDelete = 1, isDeleted = 1 WHERE isDeleted = 1 AND pendingPermanentDelete = 0")
    suspend fun markTrashPendingPermanentDelete(): Int

    @Query("UPDATE notes SET pendingPermanentDelete = 1, isDeleted = 1 WHERE id IN (:ids)")
    suspend fun markNotesPendingPermanentDelete(ids: List<Long>): Int

    @Query("UPDATE notes SET pendingPermanentDelete = 1, isDeleted = 1 WHERE isDeleted = 1 AND pendingPermanentDelete = 0 AND deletedAt IS NOT NULL AND deletedAt < :cutoffTimestamp")
    suspend fun markExpiredTrashPendingPermanentDelete(cutoffTimestamp: Long): Int

    @Query("SELECT * FROM notes WHERE pendingPermanentDelete = 1")
    suspend fun getPendingPermanentDeleteNotesSync(): List<Note>

    @Query("SELECT COUNT(*) FROM notes WHERE pendingPermanentDelete = 1")
    suspend fun countPendingPermanentDeleteNotesSync(): Int

    @Delete
    suspend fun deleteNote(note: Note)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun permanentlyDelete(id: Long)

    @Query("DELETE FROM notes WHERE id IN (:ids)")
    suspend fun deleteNotesByIds(ids: List<Long>): Int

    @Query("DELETE FROM notes WHERE isDeleted = 1 AND deletedAt < :cutoffTimestamp")
    suspend fun cleanOldTrash(cutoffTimestamp: Long)

    @Query("SELECT * FROM notes WHERE isDeleted = 0 AND pendingPermanentDelete = 0")
    suspend fun getAllNotesSync(): List<Note>

    @Query("SELECT * FROM notes WHERE pendingPermanentDelete = 0")
    suspend fun getAllNotesIncludingDeletedSync(): List<Note>

    @Query("DELETE FROM notes")
    suspend fun deleteAllNotes()
}
