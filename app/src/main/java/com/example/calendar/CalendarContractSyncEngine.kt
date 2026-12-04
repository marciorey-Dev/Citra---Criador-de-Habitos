package com.example.calendar

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesManager
import com.example.data.model.DeviceCalendarInfo
import com.example.data.model.ExternalCalendarEvent
import com.example.data.model.Task
import com.example.data.model.getEffectiveDueTimestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

object CalendarContractSyncEngine {

    /** Google Calendar Tangerine / Citra default orange event color (#F4511E). */
    const val DEFAULT_CITRA_EVENT_COLOR: Int = 0xFFF4511E.toInt()

    private val syncMutex = Mutex()
    private val orangeColorKeyCache = ConcurrentHashMap<Long, String>()

    private data class ExistingEventMeta(
        val startMs: Long,
        val isDeleted: Boolean,
        val calendarId: Long
    )

    fun hasCalendarPermissions(context: Context): Boolean {
        val readGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
        val writeGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
        return readGranted && writeGranted
    }

    fun hasReadCalendarPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun shouldSyncTaskToCalendar(task: Task, syncEnabled: Boolean): Boolean {
        return syncEnabled &&
            task.syncToCalendar &&
            !task.isWontDo &&
            task.getEffectiveDueTimestamp() != null
    }

    fun buildFallbackCalendarInsertIntent(task: Task, durationMinutes: Int = 30): Intent {
        val startMs = task.getEffectiveDueTimestamp() ?: System.currentTimeMillis()
        val endMs = startMs + durationMinutes.coerceIn(10, 240) * 60_000L
        return Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, task.title)
            putExtra(
                CalendarContract.Events.DESCRIPTION,
                "Categoria: ${task.category} · Prioridade: ${task.priority.label}\nCriado no Citra"
            )
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
            putExtra(CalendarContract.Events.EVENT_COLOR, DEFAULT_CITRA_EVENT_COLOR)
            putExtra(CalendarContract.Events.HAS_ALARM, 1)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun queryDeviceCalendars(context: Context): List<DeviceCalendarInfo> {
        if (!hasReadCalendarPermission(context)) return emptyList()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.OWNER_ACCOUNT,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.VISIBLE
        )
        val result = mutableListOf<DeviceCalendarInfo>()
        try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                "${CalendarContract.Calendars.VISIBLE} = 1",
                null,
                "${CalendarContract.Calendars.IS_PRIMARY} DESC, ${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(CalendarContract.Calendars._ID)
                val nameIdx = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                val accountIdx = cursor.getColumnIndex(CalendarContract.Calendars.ACCOUNT_NAME)
                val ownerIdx = cursor.getColumnIndex(CalendarContract.Calendars.OWNER_ACCOUNT)
                val colorIdx = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_COLOR)
                val primaryIdx = cursor.getColumnIndex(CalendarContract.Calendars.IS_PRIMARY)
                val accessIdx = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    val displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val accountName = if (accountIdx >= 0) cursor.getString(accountIdx).orEmpty() else ""
                    val ownerAccount = if (ownerIdx >= 0) cursor.getString(ownerIdx).orEmpty() else ""
                    val color = if (colorIdx >= 0) cursor.getInt(colorIdx) else 0xFF4285F4.toInt()
                    val isPrimary = if (primaryIdx >= 0) cursor.getInt(primaryIdx) == 1 else false
                    val accessLevel = if (accessIdx >= 0) cursor.getInt(accessIdx) else 0
                    result.add(
                        DeviceCalendarInfo(
                            id = id,
                            displayName = displayName.ifBlank { accountName.ifBlank { "Calendário $id" } },
                            accountName = accountName,
                            ownerAccount = ownerAccount,
                            color = color,
                            isPrimary = isPrimary,
                            accessLevel = accessLevel
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
            return emptyList()
        } catch (_: Exception) {
            return emptyList()
        }
        return result.sortedWith(
            compareByDescending<DeviceCalendarInfo> { it.isPrimary }
                .thenByDescending { it.accountName.contains("@gmail.com", ignoreCase = true) }
                .thenBy { it.displayName.lowercase() }
        )
    }

    fun resolveTargetCalendarId(context: Context, prefs: PreferencesManager): Long? {
        val calendars = queryDeviceCalendars(context)
        val writable = calendars.filter { it.accessLevel >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR }
        if (writable.isEmpty()) return null
        val configuredId = prefs.targetCalendarId.value
        if (configuredId != null) {
            writable.firstOrNull { it.id == configuredId }?.let { return it.id }
        }
        return writable.firstOrNull { it.isPrimary }?.id ?: writable.first().id
    }

    fun queryExternalEvents(
        context: Context,
        startMs: Long,
        endMs: Long,
        hiddenCalendarIds: Set<Long>,
        trackedCitraEventIds: Set<Long>
    ): List<ExternalCalendarEvent> {
        if (!hasReadCalendarPermission(context)) return emptyList()
        val calendarsById = queryDeviceCalendars(context).associateBy { it.id }
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.DESCRIPTION,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
            CalendarContract.Instances.OWNER_ACCOUNT,
            CalendarContract.Instances.DISPLAY_COLOR,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.CUSTOM_APP_PACKAGE
        )
        val result = mutableListOf<ExternalCalendarEvent>()
        val localDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val utcDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        val ownPackage = context.packageName

        try {
            CalendarContract.Instances.query(
                context.contentResolver,
                projection,
                startMs,
                endMs
            )?.use { cursor ->
                val eventIdIdx = cursor.getColumnIndex(CalendarContract.Instances.EVENT_ID)
                val beginIdx = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                val endIdx = cursor.getColumnIndex(CalendarContract.Instances.END)
                val titleIdx = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                val descIdx = cursor.getColumnIndex(CalendarContract.Instances.DESCRIPTION)
                val locIdx = cursor.getColumnIndex(CalendarContract.Instances.EVENT_LOCATION)
                val calIdIdx = cursor.getColumnIndex(CalendarContract.Instances.CALENDAR_ID)
                val calNameIdx = cursor.getColumnIndex(CalendarContract.Instances.CALENDAR_DISPLAY_NAME)
                val ownerIdx = cursor.getColumnIndex(CalendarContract.Instances.OWNER_ACCOUNT)
                val colorIdx = cursor.getColumnIndex(CalendarContract.Instances.DISPLAY_COLOR)
                val allDayIdx = cursor.getColumnIndex(CalendarContract.Instances.ALL_DAY)
                val appPkgIdx = cursor.getColumnIndex(CalendarContract.Instances.CUSTOM_APP_PACKAGE)

                while (cursor.moveToNext()) {
                    val eventId = if (eventIdIdx >= 0) cursor.getLong(eventIdIdx) else continue
                    val calendarId = if (calIdIdx >= 0) cursor.getLong(calIdIdx) else -1L
                    val appPkg = if (appPkgIdx >= 0) cursor.getString(appPkgIdx).orEmpty() else ""

                    if (appPkg == ownPackage) continue
                    if (trackedCitraEventIds.contains(eventId)) continue
                    if (hiddenCalendarIds.contains(calendarId)) continue

                    val beginMs = if (beginIdx >= 0) cursor.getLong(beginIdx) else 0L
                    val instanceEndMs = if (endIdx >= 0) cursor.getLong(endIdx) else beginMs
                    val title = (if (titleIdx >= 0) cursor.getString(titleIdx) else null)?.takeIf { it.isNotBlank() }
                        ?: "Evento da Agenda"
                    val description = if (descIdx >= 0) cursor.getString(descIdx).orEmpty() else ""
                    val location = if (locIdx >= 0) cursor.getString(locIdx).orEmpty() else ""
                    val calName = if (calNameIdx >= 0) cursor.getString(calNameIdx).orEmpty() else "Google Agenda"
                    val ownerAccount = if (ownerIdx >= 0) cursor.getString(ownerIdx).orEmpty() else ""
                    val accountName = calendarsById[calendarId]?.accountName?.ifBlank { ownerAccount } ?: ownerAccount
                    val color = if (colorIdx >= 0) cursor.getInt(colorIdx) else 0xFF4285F4.toInt()
                    val allDay = if (allDayIdx >= 0) cursor.getInt(allDayIdx) == 1 else false

                    val dateStr = if (allDay) {
                        utcDateFormat.format(Date(beginMs))
                    } else {
                        localDateFormat.format(Date(beginMs))
                    }
                    val startTimeStr = if (allDay) "Dia inteiro" else timeFormat.format(Date(beginMs))
                    val endTimeStr = if (allDay) "" else timeFormat.format(Date(instanceEndMs))

                    result.add(
                        ExternalCalendarEvent(
                            eventId = eventId,
                            instanceBeginMs = beginMs,
                            instanceEndMs = instanceEndMs,
                            title = title,
                            description = description,
                            location = location,
                            calendarId = calendarId,
                            calendarDisplayName = calName,
                            accountName = accountName,
                            calendarColor = color,
                            allDay = allDay,
                            dateStr = dateStr,
                            startTimeStr = startTimeStr,
                            endTimeStr = endTimeStr
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
            return emptyList()
        } catch (_: Exception) {
            return emptyList()
        }

        return result.sortedWith(
            compareBy<ExternalCalendarEvent> { !it.allDay }
                .thenBy { it.instanceBeginMs }
                .thenBy { it.title.lowercase() }
        )
    }

    suspend fun upsertTaskEvent(
        context: Context,
        task: Task,
        prefs: PreferencesManager
    ): Task = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            upsertTaskEventLocked(context, task, prefs)
        }
    }

    private suspend fun upsertTaskEventLocked(
        context: Context,
        task: Task,
        prefs: PreferencesManager
    ): Task {
        if (!hasCalendarPermissions(context)) return task

        if (!shouldSyncTaskToCalendar(task, prefs.calendarSyncEnabled.value)) {
            if (task.calendarEventId != null) {
                deleteTaskEventInternal(context, task.calendarEventId)
                return task.copy(
                    calendarEventId = null,
                    lastCalendarSyncAt = System.currentTimeMillis()
                )
            }
            return task
        }

        val startMs = task.getEffectiveDueTimestamp() ?: return task
        val durationMinutes = prefs.calendarDefaultDurationMinutes.value.coerceIn(10, 240)
        val endMs = startMs + durationMinutes * 60_000L
        val eventTitle = if (task.isCompleted && prefs.calendarMarkCompletedInTitle.value) {
            "[✓] ${task.title}"
        } else {
            task.title
        }
        val description = "Categoria: ${task.category} · Prioridade: ${task.priority.label}\nSincronizado pelo Citra"
        val now = System.currentTimeMillis()

        val shouldAlertInCalendar = !task.isCompleted && !task.isWontDo
        val values = ContentValues().apply {
            put(CalendarContract.Events.TITLE, eventTitle)
            put(CalendarContract.Events.DESCRIPTION, description)
            put(CalendarContract.Events.DTSTART, startMs)
            put(CalendarContract.Events.DTEND, endMs)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(CalendarContract.Events.CUSTOM_APP_PACKAGE, context.packageName)
            put(CalendarContract.Events.EVENT_COLOR, DEFAULT_CITRA_EVENT_COLOR)
            put(CalendarContract.Events.HAS_ALARM, if (shouldAlertInCalendar) 1 else 0)
        }

        try {
            val existingId = task.calendarEventId
            if (existingId != null && existingId > 0L) {
                val meta = querySingleEventMeta(context, existingId)
                if (meta != null && !meta.isDeleted) {
                    val calIdForColor = meta.calendarId.takeIf { it > 0L } ?: resolveTargetCalendarId(context, prefs)
                    if (calIdForColor != null) {
                        resolveOrangeColorKeyForCalendar(context, calIdForColor)?.let { colorKey ->
                            values.put(CalendarContract.Events.EVENT_COLOR_KEY, colorKey)
                        }
                    }
                    val updateUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existingId)
                    val updatedRows = context.contentResolver.update(updateUri, values, null, null)
                    if (updatedRows > 0) {
                        syncEventReminders(context, existingId, task)
                        return task.copy(lastCalendarSyncAt = now)
                    }
                }
            }

            val targetCalendarId = resolveTargetCalendarId(context, prefs) ?: return task
            values.put(CalendarContract.Events.CALENDAR_ID, targetCalendarId)
            resolveOrangeColorKeyForCalendar(context, targetCalendarId)?.let { colorKey ->
                values.put(CalendarContract.Events.EVENT_COLOR_KEY, colorKey)
            }
            val insertedUri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            val newId = insertedUri?.lastPathSegment?.toLongOrNull()
            return if (newId != null && newId > 0L) {
                syncEventReminders(context, newId, task)
                task.copy(calendarEventId = newId, lastCalendarSyncAt = now)
            } else {
                task
            }
        } catch (_: SecurityException) {
            return task
        } catch (_: Exception) {
            return task
        }
    }

    internal fun findClosestOrangeColorKey(candidates: List<Pair<String, Int>>): String? {
        if (candidates.isEmpty()) return null
        val targetR = (DEFAULT_CITRA_EVENT_COLOR shr 16) and 0xFF
        val targetG = (DEFAULT_CITRA_EVENT_COLOR shr 8) and 0xFF
        val targetB = DEFAULT_CITRA_EVENT_COLOR and 0xFF

        var bestKey: String? = null
        var bestDistance = Long.MAX_VALUE
        for ((key, colorInt) in candidates) {
            if (key.isBlank()) continue
            val r = (colorInt shr 16) and 0xFF
            val g = (colorInt shr 8) and 0xFF
            val b = colorInt and 0xFF
            // Only accept warm orange/amber shades (high red, lower blue)
            if (r < 160 || b > 140 || r <= b) continue
            val dr = (r - targetR).toLong()
            val dg = (g - targetG).toLong()
            val db = (b - targetB).toLong()
            val dist = dr * dr + dg * dg + db * db
            if (dist < bestDistance) {
                bestDistance = dist
                bestKey = key
            }
        }
        return bestKey
    }

    private fun resolveOrangeColorKeyForCalendar(context: Context, calendarId: Long): String? {
        if (calendarId <= 0L || !hasReadCalendarPermission(context)) return null
        orangeColorKeyCache[calendarId]?.let { return it }

        return try {
            var accountName = ""
            var accountType = ""
            context.contentResolver.query(
                ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calendarId),
                arrayOf(CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.ACCOUNT_TYPE),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(CalendarContract.Calendars.ACCOUNT_NAME)
                    val typeIdx = c.getColumnIndex(CalendarContract.Calendars.ACCOUNT_TYPE)
                    if (nameIdx >= 0) accountName = c.getString(nameIdx).orEmpty()
                    if (typeIdx >= 0) accountType = c.getString(typeIdx).orEmpty()
                }
            }
            if (accountName.isBlank() || accountType.isBlank()) return null

            val candidates = mutableListOf<Pair<String, Int>>()
            context.contentResolver.query(
                CalendarContract.Colors.CONTENT_URI,
                arrayOf(CalendarContract.Colors.COLOR_KEY, CalendarContract.Colors.COLOR),
                "${CalendarContract.Colors.COLOR_TYPE} = ? AND ${CalendarContract.Colors.ACCOUNT_NAME} = ? AND ${CalendarContract.Colors.ACCOUNT_TYPE} = ?",
                arrayOf(CalendarContract.Colors.TYPE_EVENT.toString(), accountName, accountType),
                null
            )?.use { c ->
                val keyIdx = c.getColumnIndex(CalendarContract.Colors.COLOR_KEY)
                val colorIdx = c.getColumnIndex(CalendarContract.Colors.COLOR)
                while (c.moveToNext()) {
                    val k = if (keyIdx >= 0) c.getString(keyIdx).orEmpty() else ""
                    val col = if (colorIdx >= 0) c.getInt(colorIdx) else 0
                    if (k.isNotBlank()) candidates.add(k to col)
                }
            }

            findClosestOrangeColorKey(candidates)?.also { resolved ->
                orangeColorKeyCache[calendarId] = resolved
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun buildReminderMinutesForTask(task: Task): List<Int> {
        if (task.isCompleted || task.isWontDo) return emptyList()
        val minutes = linkedSetOf(0)
        if (task.reminderMinutesBefore > 0) {
            minutes.add(task.reminderMinutesBefore.coerceIn(1, 10_080))
        }
        return minutes.toList()
    }

    private fun syncEventReminders(context: Context, eventId: Long, task: Task) {
        if (eventId <= 0L) return
        try {
            context.contentResolver.delete(
                CalendarContract.Reminders.CONTENT_URI,
                "${CalendarContract.Reminders.EVENT_ID} = ?",
                arrayOf(eventId.toString())
            )
            val reminderMinutes = buildReminderMinutesForTask(task)
            for (mins in reminderMinutes) {
                val rValues = ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, eventId)
                    put(CalendarContract.Reminders.MINUTES, mins)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                }
                context.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, rValues)
            }
        } catch (_: SecurityException) {
        } catch (_: Exception) {}
    }

    suspend fun deleteTaskEvent(
        context: Context,
        calendarEventId: Long?,
        fallbackTitle: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        deleteTaskEventInternal(context, calendarEventId, fallbackTitle)
    }

    private fun deleteTaskEventInternal(
        context: Context,
        calendarEventId: Long?,
        fallbackTitle: String? = null
    ): Boolean {
        if (!hasCalendarPermissions(context)) {
            return false
        }
        var deleted = false
        if (calendarEventId != null && calendarEventId > 0L) {
            try {
                val deleteUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, calendarEventId)
                if (context.contentResolver.delete(deleteUri, null, null) > 0) {
                    deleted = true
                } else {
                    val rows = context.contentResolver.delete(
                        CalendarContract.Events.CONTENT_URI,
                        "${CalendarContract.Events._ID} = ?",
                        arrayOf(calendarEventId.toString())
                    )
                    if (rows > 0) deleted = true
                }
            } catch (_: SecurityException) {
            } catch (_: Exception) {}
        }
        if (!deleted && !fallbackTitle.isNullOrBlank()) {
            try {
                val rows = context.contentResolver.delete(
                    CalendarContract.Events.CONTENT_URI,
                    "${CalendarContract.Events.CUSTOM_APP_PACKAGE} = ? AND (${CalendarContract.Events.TITLE} = ? OR ${CalendarContract.Events.TITLE} = ?)",
                    arrayOf(context.packageName, fallbackTitle, "[✓] $fallbackTitle")
                )
                if (rows > 0) deleted = true
            } catch (_: SecurityException) {
            } catch (_: Exception) {}
        }
        return deleted
    }

    suspend fun syncAllPendingAndTrackedTasks(
        context: Context,
        database: AppDatabase,
        prefs: PreferencesManager
    ): Int = withContext(Dispatchers.IO) {
        if (!hasCalendarPermissions(context) || !prefs.calendarSyncEnabled.value) {
            return@withContext 0
        }

        syncMutex.withLock {
            val taskDao = database.taskDao()
            val allTasks = taskDao.getAllTasksSync()
            var syncedCount = 0
            val isoDateTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

            for (rawTask in allTasks) {
                var currentTask = rawTask

                // 1. Check if externally edited time in Google Calendar needs to be pulled back into Citra
                val evId = currentTask.calendarEventId
                if (evId != null && evId > 0L && currentTask.syncToCalendar && !currentTask.isWontDo) {
                    val externalInfo = querySingleEventMeta(context, evId)
                    if (externalInfo != null) {
                        if (externalInfo.isDeleted) {
                            currentTask = currentTask.copy(calendarEventId = null, lastCalendarSyncAt = System.currentTimeMillis())
                            taskDao.updateTask(currentTask)
                            continue
                        }
                        val extStartMs = externalInfo.startMs
                        val localStartMs = currentTask.getEffectiveDueTimestamp()
                        if (extStartMs > 0L && localStartMs != null && kotlin.math.abs(extStartMs - localStartMs) > 60_000L) {
                            val newDueText = isoDateTimeFormat.format(Date(extStartMs))
                            currentTask = currentTask.copy(
                                dueDateTimestamp = extStartMs,
                                dueDateText = newDueText,
                                lastCalendarSyncAt = System.currentTimeMillis()
                            )
                            taskDao.updateTask(currentTask)
                            syncedCount++
                            continue
                        }
                    }
                }

                // 2. Push/clean up Citra -> Calendar
                val needsPushOrCleanup =
                    (shouldSyncTaskToCalendar(currentTask, true) && (currentTask.calendarEventId == null || currentTask.lastCalendarSyncAt == null)) ||
                        (!shouldSyncTaskToCalendar(currentTask, true) && currentTask.calendarEventId != null)

                if (needsPushOrCleanup || currentTask.calendarEventId != null) {
                    val updated = upsertTaskEventLocked(context, currentTask, prefs)
                    if (updated != currentTask) {
                        taskDao.updateTask(updated)
                        syncedCount++
                    }
                }
            }

            prefs.markCalendarSyncedNow()
            syncedCount
        }
    }

    private fun querySingleEventMeta(context: Context, eventId: Long): ExistingEventMeta? {
        val projection = arrayOf(
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DELETED,
            CalendarContract.Events.CALENDAR_ID
        )
        return try {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val startIdx = cursor.getColumnIndex(CalendarContract.Events.DTSTART)
                    val deletedIdx = cursor.getColumnIndex(CalendarContract.Events.DELETED)
                    val calIdIdx = cursor.getColumnIndex(CalendarContract.Events.CALENDAR_ID)
                    val startMs = if (startIdx >= 0) cursor.getLong(startIdx) else 0L
                    val deleted = if (deletedIdx >= 0) cursor.getInt(deletedIdx) == 1 else false
                    val calId = if (calIdIdx >= 0) cursor.getLong(calIdIdx) else -1L
                    ExistingEventMeta(startMs = startMs, isDeleted = deleted, calendarId = calId)
                } else {
                    ExistingEventMeta(startMs = 0L, isDeleted = true, calendarId = -1L)
                }
            }
        } catch (_: Exception) {
            null
        }
    }
}
