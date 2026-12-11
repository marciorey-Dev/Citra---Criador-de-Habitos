package com.example.calendar

import android.Manifest
import android.accounts.Account
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesManager
import com.example.data.model.DeviceCalendarInfo
import com.example.data.model.ExternalCalendarEvent
import com.example.data.model.Habit
import com.example.data.model.HabitVariant
import com.example.data.model.Task
import com.example.data.model.getEffectiveDueTimestamp
import com.example.data.model.getFrequencyLabel
import com.example.data.model.getVariantTargetSummary
import com.example.data.model.isScheduledForDate
import com.example.data.model.resolvedVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

object CalendarContractSyncEngine {

    /** Google Calendar Tangerine / Abóbora event color for Citra tasks (#F4511E). */
    const val DEFAULT_CITRA_EVENT_COLOR: Int = 0xFFF4511E.toInt()

    /** Google Calendar Mango / Manga event color for Citra habits (#F6BF26). */
    const val HABIT_CITRA_EVENT_COLOR: Int = 0xFFF6BF26.toInt()

    private const val NO_COLOR_KEY_SENTINEL = "__NONE__"
    private const val TARGET_CALENDAR_CACHE_TTL_MS = 60_000L

    private val syncMutex = Mutex()
    private val orangeColorKeyCache = ConcurrentHashMap<Long, String>()
    private val mangoColorKeyCache = ConcurrentHashMap<Long, String>()
    private val calendarAccountCache = ConcurrentHashMap<Long, CalendarAccountMeta>()

    @Volatile
    private var cachedTargetCalendarId: Long? = null

    @Volatile
    private var cachedTargetCalendarPrefId: Long? = null

    @Volatile
    private var cachedTargetCalendarAtMs: Long = 0L

    @Volatile
    private var lastInternalWriteAtMs: Long = 0L

    private data class CalendarAccountMeta(
        val accountName: String,
        val accountType: String
    )

    private data class ExistingEventMeta(
        val startMs: Long,
        val isDeleted: Boolean,
        val calendarId: Long
    )

    private data class ExistingEventSnapshot(
        val eventId: Long,
        val title: String,
        val startMs: Long,
        val endMs: Long,
        val duration: String,
        val rrule: String,
        val hasAlarm: Boolean,
        val isDeleted: Boolean,
        val calendarId: Long
    ) {
        fun toMeta(): ExistingEventMeta = ExistingEventMeta(
            startMs = startMs,
            isDeleted = isDeleted,
            calendarId = calendarId
        )
    }

    fun invalidateCaches() {
        cachedTargetCalendarId = null
        cachedTargetCalendarPrefId = null
        cachedTargetCalendarAtMs = 0L
        orangeColorKeyCache.clear()
        mangoColorKeyCache.clear()
        calendarAccountCache.clear()
    }

    fun wasRecentlyWrittenByCitra(windowMs: Long = 3_000L): Boolean {
        val writtenAt = lastInternalWriteAtMs
        return writtenAt > 0L && (System.currentTimeMillis() - writtenAt) in 0L..windowMs
    }

    private fun markInternalCalendarWrite() {
        lastInternalWriteAtMs = System.currentTimeMillis()
    }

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

    fun parseHabitReminderHourMinute(reminderTime: String): Pair<Int, Int>? {
        val parts = reminderTime.trim().split(":")
        if (parts.size != 2) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return hour to minute
    }

    fun shouldSyncHabitToCalendar(habit: Habit, syncEnabled: Boolean): Boolean {
        return syncEnabled &&
            habit.syncToCalendar &&
            parseHabitReminderHourMinute(habit.reminderTime) != null
    }

    fun buildHabitRecurrenceRule(habit: Habit): String {
        val cleanFreq = habit.frequencyDays.trim()
        return when {
            cleanFreq.equals("ALL", ignoreCase = true) ||
                cleanFreq.isBlank() ||
                cleanFreq.equals("Todos os dias", ignoreCase = true) -> {
                "FREQ=DAILY;INTERVAL=1"
            }
            cleanFreq.equals("ALTERNATE", ignoreCase = true) ||
                cleanFreq.equals("ALTERNADO", ignoreCase = true) -> {
                "FREQ=DAILY;INTERVAL=2"
            }
            else -> {
                val rruleDayMap = mapOf(
                    Calendar.SUNDAY to "SU",
                    Calendar.MONDAY to "MO",
                    Calendar.TUESDAY to "TU",
                    Calendar.WEDNESDAY to "WE",
                    Calendar.THURSDAY to "TH",
                    Calendar.FRIDAY to "FR",
                    Calendar.SATURDAY to "SA"
                )
                val byDay = cleanFreq.split(",")
                    .mapNotNull { it.trim().toIntOrNull() }
                    .distinct()
                    .sorted()
                    .mapNotNull { rruleDayMap[it] }
                if (byDay.isEmpty()) "FREQ=DAILY;INTERVAL=1"
                else "FREQ=WEEKLY;BYDAY=${byDay.joinToString(",")}"
            }
        }
    }

    fun computeHabitAnchorStartMs(habit: Habit): Long? {
        val (hour, minute) = parseHabitReminderHourMinute(habit.reminderTime) ?: return null
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val anchorCal = Calendar.getInstance().apply {
            if (habit.createdAt > 0L) {
                timeInMillis = habit.createdAt
            }
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        for (offset in 0..14) {
            val checkCal = (anchorCal.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, offset)
            }
            val dateStr = sdf.format(checkCal.time)
            if (habit.isScheduledForDate(dateStr, checkCal)) {
                return checkCal.timeInMillis
            }
        }
        return anchorCal.timeInMillis
    }

    fun resolveHabitDurationMinutes(habit: Habit, defaultDurationMinutes: Int): Int {
        return if (habit.resolvedVariant == HabitVariant.TIMED && habit.targetValue in 10..240) {
            habit.targetValue
        } else {
            defaultDurationMinutes.coerceIn(10, 240)
        }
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

    fun buildFallbackCalendarInsertIntent(habit: Habit, durationMinutes: Int = 30): Intent {
        val startMs = computeHabitAnchorStartMs(habit) ?: System.currentTimeMillis()
        val effectiveDuration = resolveHabitDurationMinutes(habit, durationMinutes)
        val endMs = startMs + effectiveDuration * 60_000L
        return Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, habit.title)
            putExtra(
                CalendarContract.Events.DESCRIPTION,
                "Hábito Citra · Categoria: ${habit.category} · ${habit.getFrequencyLabel()} · ${habit.getVariantTargetSummary()}\nCriado no Citra"
            )
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
            putExtra(CalendarContract.Events.RRULE, buildHabitRecurrenceRule(habit))
            putExtra(CalendarContract.Events.EVENT_COLOR, HABIT_CITRA_EVENT_COLOR)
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
        val configuredId = prefs.targetCalendarId.value
        val now = System.currentTimeMillis()
        val cached = cachedTargetCalendarId
        if (cached != null &&
            cachedTargetCalendarPrefId == configuredId &&
            (now - cachedTargetCalendarAtMs) < TARGET_CALENDAR_CACHE_TTL_MS
        ) {
            return cached
        }
        val calendars = queryDeviceCalendars(context)
        val writable = calendars.filter { it.accessLevel >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR }
        if (writable.isEmpty()) {
            cachedTargetCalendarId = null
            cachedTargetCalendarPrefId = configuredId
            cachedTargetCalendarAtMs = 0L
            return null
        }
        val resolved = if (configuredId != null) {
            writable.firstOrNull { it.id == configuredId }?.id
                ?: writable.firstOrNull { it.isPrimary }?.id
                ?: writable.first().id
        } else {
            writable.firstOrNull { it.isPrimary }?.id ?: writable.first().id
        }
        cachedTargetCalendarId = resolved
        cachedTargetCalendarPrefId = configuredId
        cachedTargetCalendarAtMs = now
        return resolved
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
            upsertTaskEventLocked(context, task, prefs, requestSyncImmediately = true)
        }
    }

    private suspend fun upsertTaskEventLocked(
        context: Context,
        task: Task,
        prefs: PreferencesManager,
        requestSyncImmediately: Boolean = true,
        touchedCalendarIds: MutableSet<Long>? = null
    ): Task {
        if (!hasCalendarPermissions(context)) return task

        val shouldSync = shouldSyncTaskToCalendar(task, prefs.calendarSyncEnabled.value) &&
            prefs.isCategoryCalendarSyncEnabled(task.category)
        if (!shouldSync) {
            if (task.calendarEventId != null) {
                val calId = querySingleEventMeta(context, task.calendarEventId)?.calendarId
                deleteTaskEventInternal(context, task.calendarEventId)
                if (calId != null && calId > 0L) {
                    touchedCalendarIds?.add(calId)
                    if (requestSyncImmediately) requestExpeditedCalendarSync(context, calId)
                }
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
                    markInternalCalendarWrite()
                    val updateUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existingId)
                    val updatedRows = context.contentResolver.update(updateUri, values, null, null)
                    if (updatedRows > 0) {
                        syncEventReminders(context, existingId, task)
                        markInternalCalendarWrite()
                        if (calIdForColor != null && calIdForColor > 0L) {
                            touchedCalendarIds?.add(calIdForColor)
                            if (requestSyncImmediately) requestExpeditedCalendarSync(context, calIdForColor)
                        }
                        return task.copy(lastCalendarSyncAt = now)
                    }
                }
            }

            val targetCalendarId = resolveTargetCalendarId(context, prefs) ?: return task
            values.put(CalendarContract.Events.CALENDAR_ID, targetCalendarId)
            resolveOrangeColorKeyForCalendar(context, targetCalendarId)?.let { colorKey ->
                values.put(CalendarContract.Events.EVENT_COLOR_KEY, colorKey)
            }
            markInternalCalendarWrite()
            val insertedUri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            val newId = insertedUri?.lastPathSegment?.toLongOrNull()
            return if (newId != null && newId > 0L) {
                syncEventReminders(context, newId, task)
                markInternalCalendarWrite()
                touchedCalendarIds?.add(targetCalendarId)
                if (requestSyncImmediately) requestExpeditedCalendarSync(context, targetCalendarId)
                task.copy(calendarEventId = newId, lastCalendarSyncAt = now)
            } else {
                cachedTargetCalendarId = null
                task
            }
        } catch (_: SecurityException) {
            return task
        } catch (_: Exception) {
            cachedTargetCalendarId = null
            return task
        }
    }

    suspend fun upsertHabitEvent(
        context: Context,
        habit: Habit,
        prefs: PreferencesManager
    ): Habit = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            upsertHabitEventLocked(context, habit, prefs, requestSyncImmediately = true)
        }
    }

    private suspend fun upsertHabitEventLocked(
        context: Context,
        habit: Habit,
        prefs: PreferencesManager,
        requestSyncImmediately: Boolean = true,
        touchedCalendarIds: MutableSet<Long>? = null
    ): Habit {
        if (!hasCalendarPermissions(context)) return habit

        val shouldSync = shouldSyncHabitToCalendar(habit, prefs.calendarSyncEnabled.value) &&
            prefs.isCategoryCalendarSyncEnabled(habit.category)
        if (!shouldSync) {
            if (habit.calendarEventId != null) {
                val calId = querySingleEventMeta(context, habit.calendarEventId)?.calendarId
                deleteTaskEventInternal(context, habit.calendarEventId)
                if (calId != null && calId > 0L) {
                    touchedCalendarIds?.add(calId)
                    if (requestSyncImmediately) requestExpeditedCalendarSync(context, calId)
                }
                return habit.copy(
                    calendarEventId = null,
                    lastCalendarSyncAt = System.currentTimeMillis()
                )
            }
            return habit
        }

        val startMs = computeHabitAnchorStartMs(habit) ?: return habit
        val durationMinutes = resolveHabitDurationMinutes(habit, prefs.calendarDefaultDurationMinutes.value)
        val rrule = buildHabitRecurrenceRule(habit)
        val description = "Hábito Citra · Categoria: ${habit.category} · ${habit.getFrequencyLabel()} · ${habit.getVariantTargetSummary()}\n" +
            "Sequência atual: ${habit.currentStreak}d (recorde: ${habit.bestStreak}d)\nSincronizado pelo Citra"
        val now = System.currentTimeMillis()

        val values = ContentValues().apply {
            put(CalendarContract.Events.TITLE, habit.title)
            put(CalendarContract.Events.DESCRIPTION, description)
            put(CalendarContract.Events.DTSTART, startMs)
            putNull(CalendarContract.Events.DTEND)
            put(CalendarContract.Events.DURATION, "PT${durationMinutes}M")
            put(CalendarContract.Events.RRULE, rrule)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(CalendarContract.Events.CUSTOM_APP_PACKAGE, context.packageName)
            put(CalendarContract.Events.EVENT_COLOR, HABIT_CITRA_EVENT_COLOR)
            put(CalendarContract.Events.HAS_ALARM, 1)
        }

        try {
            val existingId = habit.calendarEventId
            if (existingId != null && existingId > 0L) {
                val meta = querySingleEventMeta(context, existingId)
                if (meta != null && !meta.isDeleted) {
                    val calIdForColor = meta.calendarId.takeIf { it > 0L } ?: resolveTargetCalendarId(context, prefs)
                    if (calIdForColor != null) {
                        resolveMangoColorKeyForCalendar(context, calIdForColor)?.let { colorKey ->
                            values.put(CalendarContract.Events.EVENT_COLOR_KEY, colorKey)
                        }
                    }
                    markInternalCalendarWrite()
                    val updateUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existingId)
                    val updatedRows = context.contentResolver.update(updateUri, values, null, null)
                    if (updatedRows > 0) {
                        syncHabitEventReminders(context, existingId, habit)
                        markInternalCalendarWrite()
                        if (calIdForColor != null && calIdForColor > 0L) {
                            touchedCalendarIds?.add(calIdForColor)
                            if (requestSyncImmediately) requestExpeditedCalendarSync(context, calIdForColor)
                        }
                        return habit.copy(lastCalendarSyncAt = now)
                    }
                }
            }

            val targetCalendarId = resolveTargetCalendarId(context, prefs) ?: return habit
            values.put(CalendarContract.Events.CALENDAR_ID, targetCalendarId)
            resolveMangoColorKeyForCalendar(context, targetCalendarId)?.let { colorKey ->
                values.put(CalendarContract.Events.EVENT_COLOR_KEY, colorKey)
            }
            markInternalCalendarWrite()
            val insertedUri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            val newId = insertedUri?.lastPathSegment?.toLongOrNull()
            return if (newId != null && newId > 0L) {
                syncHabitEventReminders(context, newId, habit)
                markInternalCalendarWrite()
                touchedCalendarIds?.add(targetCalendarId)
                if (requestSyncImmediately) requestExpeditedCalendarSync(context, targetCalendarId)
                habit.copy(calendarEventId = newId, lastCalendarSyncAt = now)
            } else {
                cachedTargetCalendarId = null
                habit
            }
        } catch (_: SecurityException) {
            return habit
        } catch (_: Exception) {
            cachedTargetCalendarId = null
            return habit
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

    internal fun findClosestMangoColorKey(candidates: List<Pair<String, Int>>): String? {
        if (candidates.isEmpty()) return null
        val targetR = (HABIT_CITRA_EVENT_COLOR shr 16) and 0xFF
        val targetG = (HABIT_CITRA_EVENT_COLOR shr 8) and 0xFF
        val targetB = HABIT_CITRA_EVENT_COLOR and 0xFF

        fun findBest(minGreen: Int): String? {
            var bestKey: String? = null
            var bestDistance = Long.MAX_VALUE
            for ((key, colorInt) in candidates) {
                if (key.isBlank()) continue
                val r = (colorInt shr 16) and 0xFF
                val g = (colorInt shr 8) and 0xFF
                val b = colorInt and 0xFF
                // Mango / warm golden yellow-amber (high red + medium-high green, low blue)
                if (r < 180 || g < minGreen || b > 140 || r <= b || g <= b) continue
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

        return findBest(minGreen = 130) ?: findBest(minGreen = 100)
    }

    private fun resolveCalendarAccountMeta(context: Context, calendarId: Long): CalendarAccountMeta? {
        if (calendarId <= 0L || !hasReadCalendarPermission(context)) return null
        calendarAccountCache[calendarId]?.let { return it }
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
            if (accountName.isBlank() || accountType.isBlank()) {
                null
            } else {
                CalendarAccountMeta(accountName, accountType).also {
                    calendarAccountCache[calendarId] = it
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun shouldRequestExpeditedSyncForAccount(accountType: String): Boolean {
        val clean = accountType.trim()
        if (clean.isBlank()) return false
        return !clean.equals("LOCAL", ignoreCase = true) &&
            !clean.equals("com.android.local", ignoreCase = true)
    }

    fun requestExpeditedCalendarSync(context: Context, calendarId: Long?) {
        if (calendarId == null || calendarId <= 0L) return
        val meta = resolveCalendarAccountMeta(context, calendarId) ?: return
        if (!shouldRequestExpeditedSyncForAccount(meta.accountType)) return
        try {
            val account = Account(meta.accountName, meta.accountType)
            val extras = Bundle().apply {
                putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
                putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
            }
            ContentResolver.requestSync(account, CalendarContract.AUTHORITY, extras)
        } catch (_: Exception) {
        }
    }

    private fun queryCalendarEventColors(context: Context, calendarId: Long): List<Pair<String, Int>> {
        if (calendarId <= 0L || !hasReadCalendarPermission(context)) return emptyList()
        val meta = resolveCalendarAccountMeta(context, calendarId) ?: return emptyList()
        return try {
            val candidates = mutableListOf<Pair<String, Int>>()
            context.contentResolver.query(
                CalendarContract.Colors.CONTENT_URI,
                arrayOf(CalendarContract.Colors.COLOR_KEY, CalendarContract.Colors.COLOR),
                "${CalendarContract.Colors.COLOR_TYPE} = ? AND ${CalendarContract.Colors.ACCOUNT_NAME} = ? AND ${CalendarContract.Colors.ACCOUNT_TYPE} = ?",
                arrayOf(CalendarContract.Colors.TYPE_EVENT.toString(), meta.accountName, meta.accountType),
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
            candidates
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun resolveOrangeColorKeyForCalendar(context: Context, calendarId: Long): String? {
        if (calendarId <= 0L || !hasReadCalendarPermission(context)) return null
        orangeColorKeyCache[calendarId]?.let { cached ->
            return if (cached == NO_COLOR_KEY_SENTINEL) null else cached
        }
        val candidates = queryCalendarEventColors(context, calendarId)
        val resolved = findClosestOrangeColorKey(candidates)
        orangeColorKeyCache[calendarId] = resolved ?: NO_COLOR_KEY_SENTINEL
        return resolved
    }

    private fun resolveMangoColorKeyForCalendar(context: Context, calendarId: Long): String? {
        if (calendarId <= 0L || !hasReadCalendarPermission(context)) return null
        mangoColorKeyCache[calendarId]?.let { cached ->
            return if (cached == NO_COLOR_KEY_SENTINEL) null else cached
        }
        val candidates = queryCalendarEventColors(context, calendarId)
        val resolved = findClosestMangoColorKey(candidates)
        mangoColorKeyCache[calendarId] = resolved ?: NO_COLOR_KEY_SENTINEL
        return resolved
    }

    internal fun buildReminderMinutesForTask(task: Task): List<Int> {
        if (task.isCompleted || task.isWontDo) return emptyList()
        val minutes = linkedSetOf(0)
        if (task.reminderMinutesBefore > 0) {
            minutes.add(task.reminderMinutesBefore.coerceIn(1, 10_080))
        }
        return minutes.toList()
    }

    internal fun buildReminderMinutesForHabit(habit: Habit): List<Int> {
        if (parseHabitReminderHourMinute(habit.reminderTime) == null) return emptyList()
        val minutes = linkedSetOf(0)
        if (habit.reminderLeadMinutes > 0) {
            minutes.add(habit.reminderLeadMinutes.coerceIn(1, 10_080))
        }
        return minutes.toList()
    }

    private fun syncEventReminders(context: Context, eventId: Long, task: Task) {
        replaceEventReminders(context, eventId, buildReminderMinutesForTask(task))
    }

    private fun syncHabitEventReminders(context: Context, eventId: Long, habit: Habit) {
        replaceEventReminders(context, eventId, buildReminderMinutesForHabit(habit))
    }

    private fun replaceEventReminders(context: Context, eventId: Long, reminderMinutes: List<Int>) {
        if (eventId <= 0L) return
        try {
            context.contentResolver.delete(
                CalendarContract.Reminders.CONTENT_URI,
                "${CalendarContract.Reminders.EVENT_ID} = ?",
                arrayOf(eventId.toString())
            )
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
        val calId = if (calendarEventId != null && calendarEventId > 0L) {
            querySingleEventMeta(context, calendarEventId)?.calendarId
        } else {
            null
        }
        val deleted = deleteTaskEventInternal(context, calendarEventId, fallbackTitle)
        if (deleted && calId != null && calId > 0L) {
            requestExpeditedCalendarSync(context, calId)
        }
        deleted
    }

    suspend fun deleteHabitEvent(
        context: Context,
        calendarEventId: Long?,
        fallbackTitle: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val calId = if (calendarEventId != null && calendarEventId > 0L) {
            querySingleEventMeta(context, calendarEventId)?.calendarId
        } else {
            null
        }
        val deleted = deleteTaskEventInternal(context, calendarEventId, fallbackTitle)
        if (deleted && calId != null && calId > 0L) {
            requestExpeditedCalendarSync(context, calId)
        }
        deleted
    }

    private fun deleteTaskEventInternal(
        context: Context,
        calendarEventId: Long?,
        fallbackTitle: String? = null
    ): Boolean {
        if (!hasCalendarPermissions(context)) {
            return false
        }
        markInternalCalendarWrite()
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
        if (deleted) {
            markInternalCalendarWrite()
        }
        return deleted
    }

    suspend fun syncAllPendingAndTrackedTasks(
        context: Context,
        database: AppDatabase,
        prefs: PreferencesManager,
        forceReconcile: Boolean = true
    ): Int = withContext(Dispatchers.IO) {
        if (!hasCalendarPermissions(context) || !prefs.calendarSyncEnabled.value) {
            return@withContext 0
        }

        syncMutex.withLock {
            val taskDao = database.taskDao()
            val allTasks = taskDao.getAllTasksSync()
            val snapshotsById = queryAllCitraEventsSnapshot(context)
            val touchedCalendarIds = mutableSetOf<Long>()
            var syncedCount = 0
            val isoDateTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
            val defaultDurationMinutes = prefs.calendarDefaultDurationMinutes.value.coerceIn(10, 240)
            val markCompletedInTitle = prefs.calendarMarkCompletedInTitle.value

            for (rawTask in allTasks) {
                var currentTask = rawTask
                val shouldSync = shouldSyncTaskToCalendar(currentTask, true) &&
                    prefs.isCategoryCalendarSyncEnabled(currentTask.category)

                // 1. Check if externally edited/deleted in Google Calendar
                val evId = currentTask.calendarEventId
                val snapshot = if (evId != null && evId > 0L) snapshotsById[evId] else null
                val externalInfo = if (evId != null && evId > 0L) {
                    snapshot?.toMeta() ?: querySingleEventMeta(context, evId)
                } else {
                    null
                }

                if (evId != null && evId > 0L && shouldSync && externalInfo != null) {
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

                // 2. Push/clean up Citra -> Calendar (Abóbora) only when needed or mismatched
                val needsInitialPushOrCleanup =
                    (shouldSync && (currentTask.calendarEventId == null || currentTask.lastCalendarSyncAt == null)) ||
                        (!shouldSync && currentTask.calendarEventId != null)

                val needsReconcileUpdate = if (!needsInitialPushOrCleanup && shouldSync && forceReconcile) {
                    val expectedStartMs = currentTask.getEffectiveDueTimestamp()
                    val expectedTitle = if (currentTask.isCompleted && markCompletedInTitle) {
                        "[✓] ${currentTask.title}"
                    } else {
                        currentTask.title
                    }
                    val expectedAlert = !currentTask.isCompleted && !currentTask.isWontDo
                    snapshot == null ||
                        snapshot.title != expectedTitle ||
                        expectedStartMs == null ||
                        kotlin.math.abs(snapshot.startMs - expectedStartMs) > 60_000L ||
                        snapshot.hasAlarm != expectedAlert
                } else {
                    false
                }

                if (needsInitialPushOrCleanup || needsReconcileUpdate) {
                    val updated = upsertTaskEventLocked(
                        context = context,
                        task = currentTask,
                        prefs = prefs,
                        requestSyncImmediately = false,
                        touchedCalendarIds = touchedCalendarIds
                    )
                    if (updated != currentTask) {
                        taskDao.updateTask(updated)
                        syncedCount++
                    }
                }
            }

            // 3. Sync Citra Habits -> Google Calendar (Manga)
            val habitDao = database.habitDao()
            val allHabits = habitDao.getAllHabitsSync()
            val hhmmFormat = SimpleDateFormat("HH:mm", Locale.US)

            for (rawHabit in allHabits) {
                var currentHabit = rawHabit
                val shouldSync = shouldSyncHabitToCalendar(currentHabit, true) &&
                    prefs.isCategoryCalendarSyncEnabled(currentHabit.category)

                val evId = currentHabit.calendarEventId
                val snapshot = if (evId != null && evId > 0L) snapshotsById[evId] else null
                val externalInfo = if (evId != null && evId > 0L) {
                    snapshot?.toMeta() ?: querySingleEventMeta(context, evId)
                } else {
                    null
                }

                if (evId != null && evId > 0L && shouldSync && externalInfo != null) {
                    if (externalInfo.isDeleted) {
                        currentHabit = currentHabit.copy(calendarEventId = null, lastCalendarSyncAt = System.currentTimeMillis())
                        habitDao.updateHabit(currentHabit)
                        continue
                    }
                    val extStartMs = externalInfo.startMs
                    val extHm = if (extStartMs > 0L) hhmmFormat.format(Date(extStartMs)) else null
                    val localHm = parseHabitReminderHourMinute(currentHabit.reminderTime)?.let { (h, m) ->
                        String.format(Locale.US, "%02d:%02d", h, m)
                    }
                    if (extHm != null && localHm != null && extHm != localHm) {
                        currentHabit = currentHabit.copy(
                            reminderTime = extHm,
                            lastCalendarSyncAt = System.currentTimeMillis()
                        )
                        habitDao.updateHabit(currentHabit)
                        syncedCount++
                        continue
                    }
                }

                val needsInitialPushOrCleanup =
                    (shouldSync && (currentHabit.calendarEventId == null || currentHabit.lastCalendarSyncAt == null)) ||
                        (!shouldSync && currentHabit.calendarEventId != null)

                val needsReconcileUpdate = if (!needsInitialPushOrCleanup && shouldSync && forceReconcile) {
                    val expectedRrule = buildHabitRecurrenceRule(currentHabit)
                    val expectedDuration = "PT${resolveHabitDurationMinutes(currentHabit, defaultDurationMinutes)}M"
                    snapshot == null ||
                        snapshot.title != currentHabit.title ||
                        snapshot.rrule != expectedRrule ||
                        snapshot.duration != expectedDuration
                } else {
                    false
                }

                if (needsInitialPushOrCleanup || needsReconcileUpdate) {
                    val updated = upsertHabitEventLocked(
                        context = context,
                        habit = currentHabit,
                        prefs = prefs,
                        requestSyncImmediately = false,
                        touchedCalendarIds = touchedCalendarIds
                    )
                    if (updated != currentHabit) {
                        habitDao.updateHabit(updated)
                        syncedCount++
                    }
                }
            }

            touchedCalendarIds.forEach { calId ->
                requestExpeditedCalendarSync(context, calId)
            }
            prefs.markCalendarSyncedNow()
            syncedCount
        }
    }

    private fun queryAllCitraEventsSnapshot(context: Context): Map<Long, ExistingEventSnapshot> {
        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND,
            CalendarContract.Events.DURATION,
            CalendarContract.Events.RRULE,
            CalendarContract.Events.HAS_ALARM,
            CalendarContract.Events.DELETED,
            CalendarContract.Events.CALENDAR_ID
        )
        val result = HashMap<Long, ExistingEventSnapshot>()
        try {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                projection,
                "${CalendarContract.Events.CUSTOM_APP_PACKAGE} = ?",
                arrayOf(context.packageName),
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(CalendarContract.Events._ID)
                val titleIdx = cursor.getColumnIndex(CalendarContract.Events.TITLE)
                val startIdx = cursor.getColumnIndex(CalendarContract.Events.DTSTART)
                val endIdx = cursor.getColumnIndex(CalendarContract.Events.DTEND)
                val durationIdx = cursor.getColumnIndex(CalendarContract.Events.DURATION)
                val rruleIdx = cursor.getColumnIndex(CalendarContract.Events.RRULE)
                val alarmIdx = cursor.getColumnIndex(CalendarContract.Events.HAS_ALARM)
                val deletedIdx = cursor.getColumnIndex(CalendarContract.Events.DELETED)
                val calIdIdx = cursor.getColumnIndex(CalendarContract.Events.CALENDAR_ID)

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    result[id] = ExistingEventSnapshot(
                        eventId = id,
                        title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty() else "",
                        startMs = if (startIdx >= 0) cursor.getLong(startIdx) else 0L,
                        endMs = if (endIdx >= 0) cursor.getLong(endIdx) else 0L,
                        duration = if (durationIdx >= 0) cursor.getString(durationIdx).orEmpty() else "",
                        rrule = if (rruleIdx >= 0) cursor.getString(rruleIdx).orEmpty() else "",
                        hasAlarm = if (alarmIdx >= 0) cursor.getInt(alarmIdx) == 1 else false,
                        isDeleted = if (deletedIdx >= 0) cursor.getInt(deletedIdx) == 1 else false,
                        calendarId = if (calIdIdx >= 0) cursor.getLong(calIdIdx) else -1L
                    )
                }
            }
        } catch (_: Exception) {
        }
        return result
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
