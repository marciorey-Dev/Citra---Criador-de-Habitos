package com.example.data.backup

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesManager
import com.example.data.model.isExternalDocument
import com.example.util.CitraDocsFileManager
import com.example.util.CitraPersistenceQueue
import com.example.util.ExternalDocumentUriHelper
import com.example.util.MediaStorageHelper
import com.example.widget.CitraWidgetHelper

/**
 * Durable background worker that permanently deletes notes previously marked with
 * [com.example.data.model.Note.pendingPermanentDelete] = true.
 *
 * Separating instant UI hiding (a single indexed SQLite UPDATE) from slow storage/MediaStore/file
 * cleanup makes emptying the trash feel instantaneous while surviving app exits, task swipes,
 * and process kills without corrupting data or crashing the app.
 */
class EmptyTrashWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val db = AppDatabase.getInstance(applicationContext)
            val purgedCount = executePurgePass(applicationContext, db)
            if (purgedCount > 0) {
                try {
                    CitraWidgetHelper.updateAllWidgets(applicationContext)
                } catch (_: Throwable) {}
            }
            Result.success()
        } catch (t: Throwable) {
            Log.e(TAG, "Error during background trash purge, scheduling retry", t)
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val TAG = "EmptyTrashWorker"
        private const val WORK_NAME = "citra_empty_trash_purge"
        private const val CHUNK_SIZE = 50
        private const val MAX_PASSES = 20
        private const val MAX_RETRY_ATTEMPTS = 5

        fun enqueue(context: Context) {
            val appCtx = context.applicationContext
            val request = OneTimeWorkRequestBuilder<EmptyTrashWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(appCtx).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request
            )
        }

        suspend fun enqueueIfPending(context: Context) {
            try {
                val db = AppDatabase.getInstance(context.applicationContext)
                if (db.noteDao().countPendingPermanentDeleteNotesSync() > 0) {
                    enqueue(context.applicationContext)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed checking pending permanent delete count", t)
            }
        }

        /**
         * Executes bounded batch cleanup of all notes marked with `pendingPermanentDelete = 1`.
         * Exposed for deterministic Robolectric verification as well as [doWork].
         */
        suspend fun executePurgePass(context: Context, db: AppDatabase): Int {
            val appCtx = context.applicationContext
            val noteDao = db.noteDao()
            val noteVersionDao = db.noteVersionDao()
            val prefs = PreferencesManager(appCtx)
            val protectedUris = listOfNotNull(
                prefs.appBgUri.value?.takeIf { it.isNotBlank() },
                prefs.userPhotoPath.value?.takeIf { it.isNotBlank() }
            ).toSet()

            var totalDeleted = 0
            var pass = 0

            while (pass < MAX_PASSES) {
                pass++
                val pendingNotes = noteDao.getPendingPermanentDeleteNotesSync()
                if (pendingNotes.isEmpty()) break

                // Cancel any debounced markdown writes before removing physical files
                for (note in pendingNotes) {
                    try {
                        CitraPersistenceQueue.cancelPendingMarkdownSave(note.uuid, note.title)
                    } catch (_: Throwable) {}
                }

                // Surviving notes snapshot (excludes pendingPermanentDelete = 1 automatically)
                val survivingNotes = noteDao.getAllNotesIncludingDeletedSync()

                for (chunk in pendingNotes.chunked(CHUNK_SIZE)) {
                    val externalDocs = chunk.filter { it.isExternalDocument }
                    val markdownNotes = chunk.filter { !it.isExternalDocument }

                    // 1. Clean external document URIs / internal imported copies
                    for (doc in externalDocs) {
                        try {
                            ExternalDocumentUriHelper.releasePersistableReadPermissionIfUnused(
                                appCtx,
                                doc.externalUri,
                                survivingNotes
                            )
                            ExternalDocumentUriHelper.deleteInternalImportedDocumentIfUnused(
                                appCtx,
                                doc.externalUri,
                                survivingNotes
                            )
                        } catch (t: Throwable) {
                            Log.w(TAG, "Failed cleaning external document ${doc.id}", t)
                        }
                    }

                    // 2. Single-pass batch deletion for .md files + media cleanup
                    if (markdownNotes.isNotEmpty()) {
                        try {
                            CitraDocsFileManager.deleteNotesMarkdownBatch(
                                appCtx,
                                markdownNotes.map { it.title to it.uuid }
                            )
                        } catch (t: Throwable) {
                            Log.w(TAG, "Batch markdown delete partial failure", t)
                        }

                        val candidateMedia = mutableSetOf<String>()
                        for (note in markdownNotes) {
                            try {
                                candidateMedia.addAll(
                                    MediaStorageHelper.extractAllReferencedLocalMediaPaths(note)
                                )
                            } catch (_: Throwable) {}
                        }
                        if (candidateMedia.isNotEmpty()) {
                            try {
                                MediaStorageHelper.deleteUnreferencedMediaFiles(
                                    context = appCtx,
                                    candidatePaths = candidateMedia,
                                    survivingNotes = survivingNotes,
                                    protectedUris = protectedUris
                                )
                            } catch (t: Throwable) {
                                Log.w(TAG, "Batch media cleanup partial failure", t)
                            }
                        }
                    }

                    // 3. Delete DB rows atomically in chunked transaction
                    val chunkIds = chunk.map { it.id }
                    db.withTransaction {
                        noteVersionDao.deleteVersionsForNotes(chunkIds)
                        totalDeleted += noteDao.deleteNotesByIds(chunkIds)
                    }
                }
            }
            return totalDeleted
        }
    }
}
