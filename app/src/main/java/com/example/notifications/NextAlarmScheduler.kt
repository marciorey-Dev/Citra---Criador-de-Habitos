package com.example.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.data.local.AppDatabase
import com.example.data.local.PendingSnoozeEntry
import com.example.data.local.PreferencesManager
import com.example.data.model.Habit
import com.example.data.model.Task
import com.example.data.model.getEffectiveDueTimestamp
import com.example.data.model.isScheduledForDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Multi-Slot Calendar & Clock Alarm Scheduler.
 *
 * Pre-arms up to [MAX_PRE_ARMED_SLOTS] independent `AlarmManager.setAlarmClock` slots
 * for BOTH Tasks and Habits (in addition to [NotificationHelper.REQUEST_CODE_TIMER_END] = 90002),
 * eliminating single-slot chain fragility so upcoming alarms remain armed directly inside
 * the OS AlarmManager even if the process is removed from Recents or idle for days.
 *
 * Slot request codes:
 *  - Task Slot 0: [REQUEST_CODE_NEXT_TASK] (90001); Slots 1..7: 90101..90107
 *  - Timer End: [NotificationHelper.REQUEST_CODE_TIMER_END] (90002)
 *  - Habit Slot 0: [REQUEST_CODE_NEXT_HABIT] (90003); Slots 1..7: 90201..90207
 */
object NextAlarmScheduler {
    const val REQUEST_CODE_NEXT_REMINDER = 90001 // Legacy alias for Task slot 0
    const val REQUEST_CODE_NEXT_TASK = 90001
    const val REQUEST_CODE_NEXT_HABIT = 90003

    const val MAX_PRE_ARMED_SLOTS = 8
    private const val REQUEST_CODE_TASK_EXTRA_BASE = 90100
    private const val REQUEST_CODE_HABIT_EXTRA_BASE = 90200

    const val ACTION_TRIGGER_SCHEDULED_REMINDER = "com.example.citra.TRIGGER_SCHEDULED_REMINDER"
    const val ACTION_TRIGGER_SCHEDULED_TASK = "com.example.citra.TRIGGER_SCHEDULED_TASK"
    const val ACTION_TRIGGER_SCHEDULED_HABIT = "com.example.citra.TRIGGER_SCHEDULED_HABIT"

    const val TYPE_TASK_ADVANCE = "task_advance"
    const val TYPE_TASK_71H = "task_71h"
    const val TYPE_TASK_EXACT = "task_exact"
    const val TYPE_TASK_SNOOZE = "task_snooze"
    const val TYPE_HABIT_ADVANCE = "habit_advance"
    const val TYPE_HABIT_EXACT = "habit_exact"
    const val TYPE_HABIT_MISSED = "habit_missed"
    const val TYPE_HABIT_SNOOZE = "habit_snooze"

    private val schedulerMutex = Mutex()
    private val asyncScope = CoroutineScope(Dispatchers.IO)
    @Volatile
    private var pendingDebounceJob: Job? = null

    data class ScheduledReminderCandidate(
        val triggerTime: Long,
        val type: String,
        val entityId: Long,
        val title: String,
        val message: String,
        val soundUri: String,
        val loopAlarm: Boolean = false,
        val isDisruptive: Boolean = false
    )

    fun taskRequestCodeForSlot(slotIndex: Int): Int =
        if (slotIndex == 0) REQUEST_CODE_NEXT_TASK else REQUEST_CODE_TASK_EXTRA_BASE + slotIndex

    fun habitRequestCodeForSlot(slotIndex: Int): Int =
        if (slotIndex == 0) REQUEST_CODE_NEXT_HABIT else REQUEST_CODE_HABIT_EXTRA_BASE + slotIndex

    fun scheduleNextAlarm(context: Context) {
        val appCtx = context.applicationContext ?: context
        pendingDebounceJob?.cancel()
        pendingDebounceJob = asyncScope.launch {
            delay(80L)
            scheduleNextAlarmSync(appCtx)
        }
    }

    suspend fun scheduleNextAlarmSync(
        context: Context,
        nowMs: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        schedulerMutex.withLock {
            try {
                val db = AppDatabase.getInstance(appCtx)
                val prefs = PreferencesManager(appCtx)
                val settings = prefs.settings.value

                val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                    ?: return@withLock

                val tasks = db.taskDao().getAllTasksSync().filter { !it.isCompleted && !it.isWontDo }
                val habits = db.habitDao().getAllHabitsSync().filter { it.reminderTime.isNotBlank() }
                val snoozes = prefs.getPendingSnoozes()

                val defaultTaskSound = if (settings.taskSoundUri.isNotBlank()) settings.taskSoundUri else settings.taskSound
                val defaultHabitSound = if (settings.habitSoundUri.isNotBlank()) settings.habitSoundUri else settings.habitSound

                val nextTasks = findUpcomingTaskCandidates(
                    tasks = tasks,
                    snoozes = snoozes,
                    defaultTaskSound = defaultTaskSound,
                    nowMs = nowMs,
                    limit = MAX_PRE_ARMED_SLOTS
                )
                val nextHabits = findUpcomingHabitCandidates(
                    habits = habits,
                    snoozes = snoozes,
                    defaultHabitSound = defaultHabitSound,
                    notifyMissedHabits = settings.notifyMissedHabits,
                    nowMs = nowMs,
                    limit = MAX_PRE_ARMED_SLOTS
                )

                applyTaskSlots(appCtx, alarmManager, nextTasks)
                applyHabitSlots(appCtx, alarmManager, nextHabits)
            } catch (_: Exception) {}
        }
    }

    fun findNextTaskCandidate(
        tasks: List<Task>,
        snoozes: List<PendingSnoozeEntry>,
        defaultTaskSound: String,
        nowMs: Long = System.currentTimeMillis()
    ): ScheduledReminderCandidate? = findUpcomingTaskCandidates(
        tasks = tasks,
        snoozes = snoozes,
        defaultTaskSound = defaultTaskSound,
        nowMs = nowMs,
        limit = 1
    ).firstOrNull()

    fun findUpcomingTaskCandidates(
        tasks: List<Task>,
        snoozes: List<PendingSnoozeEntry>,
        defaultTaskSound: String,
        nowMs: Long = System.currentTimeMillis(),
        limit: Int = MAX_PRE_ARMED_SLOTS
    ): List<ScheduledReminderCandidate> {
        val candidates = mutableListOf<ScheduledReminderCandidate>()
        val minThreshold = nowMs + 1000L

        tasks.forEach { task ->
            val due = task.getEffectiveDueTimestamp() ?: return@forEach
            val sound = if (task.customSoundUri.isNotBlank()) task.customSoundUri else defaultTaskSound

            // 71 hours before reminder (unlimited lookahead: works +365 days ahead)
            val trigger71h = due - (71L * 60L * 60L * 1000L)
            if (trigger71h > minThreshold) {
                candidates.add(
                    ScheduledReminderCandidate(
                        triggerTime = trigger71h,
                        type = TYPE_TASK_71H,
                        entityId = task.id,
                        title = "Aviso (71h): ${task.title}",
                        message = "Faltam 71 horas para o prazo da sua tarefa!",
                        soundUri = sound,
                        loopAlarm = false
                    )
                )
            }

            // Custom advance reminder
            if (task.reminderMinutesBefore > 0) {
                val advTime = due - (task.reminderMinutesBefore * 60L * 1000L)
                if (advTime > minThreshold) {
                    candidates.add(
                        ScheduledReminderCandidate(
                            triggerTime = advTime,
                            type = TYPE_TASK_ADVANCE,
                            entityId = task.id,
                            title = "Tarefa em Breve: ${task.title}",
                            message = "Vence em ${task.reminderMinutesBefore} minutos!",
                            soundUri = sound,
                            loopAlarm = false
                        )
                    )
                }
            }

            // Exact due reminder
            if (due > minThreshold) {
                candidates.add(
                    ScheduledReminderCandidate(
                        triggerTime = due,
                        type = TYPE_TASK_EXACT,
                        entityId = task.id,
                        title = "Prazo da Tarefa: ${task.title}",
                        message = "Prazo final agora! Conclua sua tarefa.",
                        soundUri = sound,
                        loopAlarm = task.loopAlarm,
                        isDisruptive = task.isDisruptive
                    )
                )
            }
        }

        // Include active snoozes for tasks
        snoozes.filter { it.type == NotificationHelper.TYPE_TASK && it.triggerTime > minThreshold }
            .forEach { snooze ->
                candidates.add(
                    ScheduledReminderCandidate(
                        triggerTime = snooze.triggerTime,
                        type = TYPE_TASK_SNOOZE,
                        entityId = snooze.entityId,
                        title = snooze.title.ifBlank { "Lembrete Adiado" },
                        message = "Alarme adiado por 10 minutos.",
                        soundUri = snooze.soundUri.ifBlank { defaultTaskSound },
                        loopAlarm = true,
                        isDisruptive = false
                    )
                )
            }

        return candidates
            .sortedBy { it.triggerTime }
            .distinctBy { Triple(it.type, it.entityId, it.triggerTime) }
            .take(limit.coerceAtLeast(1))
    }

    fun findNextHabitCandidate(
        habits: List<Habit>,
        snoozes: List<PendingSnoozeEntry>,
        defaultHabitSound: String,
        notifyMissedHabits: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): ScheduledReminderCandidate? = findUpcomingHabitCandidates(
        habits = habits,
        snoozes = snoozes,
        defaultHabitSound = defaultHabitSound,
        notifyMissedHabits = notifyMissedHabits,
        nowMs = nowMs,
        limit = 1
    ).firstOrNull()

    fun findUpcomingHabitCandidates(
        habits: List<Habit>,
        snoozes: List<PendingSnoozeEntry>,
        defaultHabitSound: String,
        notifyMissedHabits: Boolean,
        nowMs: Long = System.currentTimeMillis(),
        limit: Int = MAX_PRE_ARMED_SLOTS
    ): List<ScheduledReminderCandidate> {
        val candidates = mutableListOf<ScheduledReminderCandidate>()
        val minThreshold = nowMs + 1000L
        val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

        habits.forEach { habit ->
            val parts = habit.reminderTime.split(":")
            if (parts.size != 2) return@forEach
            val h = parts[0].toIntOrNull() ?: return@forEach
            val m = parts[1].toIntOrNull() ?: return@forEach
            val sound = if (habit.customSoundUri.isNotBlank()) habit.customSoundUri else defaultHabitSound
            val completedDates = habit.completedDatesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()

            val calToday = Calendar.getInstance().apply {
                timeInMillis = nowMs
                set(Calendar.HOUR_OF_DAY, h)
                set(Calendar.MINUTE, m)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }

            var scheduledDaysCollected = 0
            // Scan up to 366 days, collecting up to 2 upcoming occurrences per habit so multi-slot has redundancy
            for (dayOffset in 0..366) {
                val checkCal = (calToday.clone() as Calendar).apply {
                    add(Calendar.DAY_OF_YEAR, dayOffset)
                }
                val dateStr = dayFormat.format(checkCal.time)
                val alreadyDone = completedDates.contains(dateStr)
                if (alreadyDone) continue
                if (!habit.isScheduledForDate(dateStr, checkCal)) continue

                var foundFutureForDay = false

                // 1. Advance reminder
                if (habit.reminderLeadMinutes > 0) {
                    val advTime = checkCal.timeInMillis - (habit.reminderLeadMinutes * 60L * 1000L)
                    if (advTime > minThreshold) {
                        candidates.add(
                            ScheduledReminderCandidate(
                                triggerTime = advTime,
                                type = TYPE_HABIT_ADVANCE,
                                entityId = habit.id,
                                title = "Hábito em ${habit.reminderLeadMinutes} min: ${habit.title}",
                                message = "Horário programado: ${habit.reminderTime}. Prepare-se!",
                                soundUri = sound,
                                loopAlarm = false
                            )
                        )
                        foundFutureForDay = true
                    }
                }

                // 2. Exact time reminder
                if (checkCal.timeInMillis > minThreshold) {
                    candidates.add(
                        ScheduledReminderCandidate(
                            triggerTime = checkCal.timeInMillis,
                            type = TYPE_HABIT_EXACT,
                            entityId = habit.id,
                            title = "Hora do Hábito: ${habit.title}",
                            message = "Hora de praticar seu hábito! Mantenha a constância hoje.",
                            soundUri = sound,
                            loopAlarm = habit.loopAlarm
                        )
                    )
                    foundFutureForDay = true
                }

                // 3. Missed-habit reminder (+5 min after deadline if enabled)
                if (notifyMissedHabits) {
                    val missedTime = checkCal.timeInMillis + (5L * 60L * 1000L)
                    if (missedTime > minThreshold) {
                        candidates.add(
                            ScheduledReminderCandidate(
                                triggerTime = missedTime,
                                type = TYPE_HABIT_MISSED,
                                entityId = habit.id,
                                title = "Hábito não realizado: ${habit.title}",
                                message = "Já passaram 5 minutos do horário. Ainda dá tempo de completar hoje!",
                                soundUri = sound,
                                loopAlarm = false
                            )
                        )
                        foundFutureForDay = true
                    }
                }

                if (foundFutureForDay) {
                    scheduledDaysCollected++
                    if (scheduledDaysCollected >= 2) break
                }
            }
        }

        // Include active habit snoozes
        snoozes.filter {
            (it.type == NotificationHelper.TYPE_HABIT || it.type == NotificationHelper.TYPE_HABIT_MISSED) &&
                it.triggerTime > minThreshold
        }.forEach { snooze ->
            candidates.add(
                ScheduledReminderCandidate(
                    triggerTime = snooze.triggerTime,
                    type = TYPE_HABIT_SNOOZE,
                    entityId = snooze.entityId,
                    title = snooze.title.ifBlank { "Hábito Adiado" },
                    message = "Lembrete adiado por 10 minutos.",
                    soundUri = snooze.soundUri.ifBlank { defaultHabitSound },
                    loopAlarm = false
                )
            )
        }

        return candidates
            .sortedBy { it.triggerTime }
            .distinctBy { Triple(it.type, it.entityId, it.triggerTime) }
            .take(limit.coerceAtLeast(1))
    }

    private fun applyTaskSlots(
        context: Context,
        alarmManager: AlarmManager,
        candidates: List<ScheduledReminderCandidate>
    ) {
        val records = candidates.mapIndexed { idx, candidate ->
            DirectBootSlotRecord(
                slotKey = "task_$idx",
                triggerTime = candidate.triggerTime,
                type = candidate.type,
                entityId = candidate.entityId,
                title = candidate.title,
                message = candidate.message,
                soundUri = candidate.soundUri,
                loopAlarm = candidate.loopAlarm,
                isDisruptive = candidate.isDisruptive
            )
        }
        DirectBootAlarmStore.saveTaskSlots(context, records)

        for (slotIndex in 0 until MAX_PRE_ARMED_SLOTS) {
            val reqCode = taskRequestCodeForSlot(slotIndex)
            val record = records.getOrNull(slotIndex)
            if (record != null) {
                val pending = buildSlotPendingIntent(
                    context = context,
                    requestCode = reqCode,
                    action = "${ACTION_TRIGGER_SCHEDULED_TASK}_$slotIndex",
                    slot = record,
                    isHabitSlot = false
                )
                NotificationHelper.tryScheduleExact(context, alarmManager, record.triggerTime, pending)
            } else {
                cancelSlot(context, alarmManager, reqCode, "${ACTION_TRIGGER_SCHEDULED_TASK}_$slotIndex")
                if (slotIndex == 0) {
                    cancelSlot(context, alarmManager, reqCode, ACTION_TRIGGER_SCHEDULED_TASK)
                }
            }
        }
    }

    private fun applyHabitSlots(
        context: Context,
        alarmManager: AlarmManager,
        candidates: List<ScheduledReminderCandidate>
    ) {
        val records = candidates.mapIndexed { idx, candidate ->
            DirectBootSlotRecord(
                slotKey = "habit_$idx",
                triggerTime = candidate.triggerTime,
                type = candidate.type,
                entityId = candidate.entityId,
                title = candidate.title,
                message = candidate.message,
                soundUri = candidate.soundUri,
                loopAlarm = candidate.loopAlarm,
                isDisruptive = false
            )
        }
        DirectBootAlarmStore.saveHabitSlots(context, records)

        for (slotIndex in 0 until MAX_PRE_ARMED_SLOTS) {
            val reqCode = habitRequestCodeForSlot(slotIndex)
            val record = records.getOrNull(slotIndex)
            if (record != null) {
                val pending = buildSlotPendingIntent(
                    context = context,
                    requestCode = reqCode,
                    action = "${ACTION_TRIGGER_SCHEDULED_HABIT}_$slotIndex",
                    slot = record,
                    isHabitSlot = true
                )
                NotificationHelper.tryScheduleExact(context, alarmManager, record.triggerTime, pending)
            } else {
                cancelSlot(context, alarmManager, reqCode, "${ACTION_TRIGGER_SCHEDULED_HABIT}_$slotIndex")
                if (slotIndex == 0) {
                    cancelSlot(context, alarmManager, reqCode, ACTION_TRIGGER_SCHEDULED_HABIT)
                }
            }
        }
    }

    /**
     * Used during `LOCKED_BOOT_COMPLETED` (Direct Boot before PIN unlock) when Room & regular
     * SharedPreferences in Credential Encrypted storage are not yet accessible.
     */
    fun scheduleSlotsFromDirectBootStore(context: Context) {
        val appCtx = context.applicationContext ?: context
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val now = System.currentTimeMillis()

        DirectBootAlarmStore.loadTaskSlots(appCtx).forEachIndexed { idx, taskSlot ->
            if (idx < MAX_PRE_ARMED_SLOTS && taskSlot.triggerTime > now) {
                val p = buildSlotPendingIntent(
                    context = appCtx,
                    requestCode = taskRequestCodeForSlot(idx),
                    action = "${ACTION_TRIGGER_SCHEDULED_TASK}_$idx",
                    slot = taskSlot,
                    isHabitSlot = false
                )
                NotificationHelper.tryScheduleExact(appCtx, alarmManager, taskSlot.triggerTime, p)
            }
        }

        DirectBootAlarmStore.loadHabitSlots(appCtx).forEachIndexed { idx, habitSlot ->
            if (idx < MAX_PRE_ARMED_SLOTS && habitSlot.triggerTime > now) {
                val p = buildSlotPendingIntent(
                    context = appCtx,
                    requestCode = habitRequestCodeForSlot(idx),
                    action = "${ACTION_TRIGGER_SCHEDULED_HABIT}_$idx",
                    slot = habitSlot,
                    isHabitSlot = true
                )
                NotificationHelper.tryScheduleExact(appCtx, alarmManager, habitSlot.triggerTime, p)
            }
        }

        val (timerRunning, timerEndMs, timerPhase) = DirectBootAlarmStore.loadTimerSlot(appCtx)
        if (timerRunning && timerEndMs > now) {
            NotificationHelper.scheduleTimerEndAlarm(
                context = appCtx,
                triggerTimeMillis = timerEndMs,
                phaseLabel = if (timerPhase == "BREAK") "Pausa" else "Foco"
            )
        }
    }

    private fun buildSlotPendingIntent(
        context: Context,
        requestCode: Int,
        action: String,
        slot: DirectBootSlotRecord,
        isHabitSlot: Boolean
    ): PendingIntent {
        val notificationType = when {
            slot.type == TYPE_HABIT_MISSED -> NotificationHelper.TYPE_HABIT_MISSED
            isHabitSlot -> NotificationHelper.TYPE_HABIT
            else -> NotificationHelper.TYPE_TASK
        }
        val intent = Intent(context, CitraNotificationReceiver::class.java).apply {
            this.action = action
            putExtra(NotificationHelper.EXTRA_TYPE, notificationType)
            putExtra(NotificationHelper.EXTRA_TITLE, slot.title)
            putExtra(NotificationHelper.EXTRA_MESSAGE, slot.message)
            putExtra(
                NotificationHelper.EXTRA_ID,
                if (isHabitSlot) 20000 + (slot.entityId % 10000).toInt() else (slot.entityId % 10000).toInt()
            )
            putExtra(NotificationHelper.EXTRA_SOUND_URI, slot.soundUri)
            putExtra(NotificationHelper.EXTRA_LOOP_ALARM, slot.loopAlarm)
            putExtra(NotificationHelper.EXTRA_IS_DISRUPTIVE, slot.isDisruptive)
            if (isHabitSlot) {
                putExtra(NotificationHelper.EXTRA_HABIT_ID, slot.entityId)
            } else {
                putExtra(NotificationHelper.EXTRA_TASK_ID, slot.entityId)
            }
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun cancelSlot(
        context: Context,
        alarmManager: AlarmManager,
        requestCode: Int,
        action: String
    ) {
        try {
            val intent = Intent(context, CitraNotificationReceiver::class.java).apply {
                this.action = action
            }
            val p = PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.cancel(p)
        } catch (_: Exception) {}
    }
}
