package com.example.calendar

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesManager
import java.util.concurrent.TimeUnit

class CalendarSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = PreferencesManager(applicationContext)
        if (!prefs.calendarSyncEnabled.value || !CalendarContractSyncEngine.hasCalendarPermissions(applicationContext)) {
            return Result.success()
        }
        return try {
            val db = AppDatabase.getInstance(applicationContext)
            CalendarContractSyncEngine.syncAllPendingAndTrackedTasks(applicationContext, db, prefs)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_PERIODIC_NAME = "citra_calendar_sync_periodic"
        private const val UNIQUE_IMMEDIATE_NAME = "citra_calendar_sync_immediate"

        fun syncSchedule(context: Context, enabled: Boolean) {
            runCatching {
                val wm = WorkManager.getInstance(context.applicationContext)
                if (!enabled) {
                    wm.cancelUniqueWork(UNIQUE_PERIODIC_NAME)
                    return
                }
                val request = PeriodicWorkRequestBuilder<CalendarSyncWorker>(
                    6, TimeUnit.HOURS
                ).build()
                wm.enqueueUniquePeriodicWork(
                    UNIQUE_PERIODIC_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }
        }

        fun triggerImmediateSync(context: Context) {
            runCatching {
                val wm = WorkManager.getInstance(context.applicationContext)
                val request = OneTimeWorkRequestBuilder<CalendarSyncWorker>().build()
                wm.enqueueUniqueWork(
                    UNIQUE_IMMEDIATE_NAME,
                    ExistingWorkPolicy.REPLACE,
                    request
                )
            }
        }
    }
}
