package com.example.util

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.model.ExternalCalendarEvent
import com.example.data.model.Habit
import com.example.data.model.HabitJournalMode
import com.example.data.model.HabitLog
import com.example.data.model.HabitVariant
import com.example.data.model.Note
import com.example.data.model.getVariantTargetSummary
import com.example.data.model.isExternalDocument
import com.example.data.model.resolvedJournalMode
import com.example.data.model.resolvedVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

object HabitJournalNoteEngine {

    const val START_MARKER = "<!-- citra:habit-journal:start -->"
    const val END_MARKER = "<!-- citra:habit-journal:end -->"

    private val writeMutex = Mutex()

    fun formatHabitEntryLine(
        habit: Habit,
        log: HabitLog,
        useDateAsKeyLabel: Boolean,
        timeFormatted: String
    ): String {
        val label = if (useDateAsKeyLabel) {
            "**${log.dateStr}**"
        } else {
            "${habit.iconEmoji} **${habit.title}**"
        }

        val progressSummary = when (habit.resolvedVariant) {
            HabitVariant.CHECK -> {
                if (log.status == HabitLog.STATUS_COMPLETED) "Concluído" else "Pendente"
            }
            HabitVariant.NUMERIC -> {
                val safeTarget = habit.targetValue.coerceAtLeast(1)
                val unitStr = habit.unit.trim().ifBlank { "un." }
                val doneTag = if (log.progressValue >= safeTarget || log.status == HabitLog.STATUS_COMPLETED) "Concluído" else "Em andamento"
                "${log.progressValue}/$safeTarget $unitStr ($doneTag)"
            }
            HabitVariant.TIMED -> {
                val safeTarget = habit.targetValue.coerceAtLeast(1)
                val mins = maxOf(log.focusedMinutes, log.progressValue)
                val doneTag = if (mins >= safeTarget || log.status == HabitLog.STATUS_COMPLETED) "Meta atingida" else "Foco registrado"
                "$mins/$safeTarget min ($doneTag)"
            }
            HabitVariant.AVOID -> {
                when (log.status) {
                    HabitLog.STATUS_CLEAN -> "Dia limpo (${habit.currentStreak}d seguidos)"
                    HabitLog.STATUS_RELAPSED -> "Recaída registrada"
                    else -> "Pendente"
                }
            }
        }

        val snippetPart = if (log.dailyNoteSnippet.isNotBlank()) " · _${log.dailyNoteSnippet.trim()}_" else ""
        return "- $label: $progressSummary ($timeFormatted)$snippetPart"
    }

    /**
     * Pure, idempotent Markdown block updater:
     * Updates or appends [entryLine] matching [matchToken] strictly inside [START_MARKER] .. [END_MARKER],
     * preserving all user Markdown text, checklists, images, and audio outside the managed block.
     */
    fun upsertJournalSection(
        existingContent: String,
        headerLine: String,
        matchToken: String,
        entryLine: String,
        fallbackBodyPrefix: String = ""
    ): String {
        val startIdx = existingContent.indexOf(START_MARKER)
        val endIdx = existingContent.indexOf(END_MARKER)

        if (startIdx != -1 && endIdx != -1 && endIdx > startIdx) {
            val before = existingContent.substring(0, startIdx).trimEnd()
            val innerRaw = existingContent.substring(startIdx + START_MARKER.length, endIdx)
            val after = existingContent.substring(endIdx + END_MARKER.length).trimStart()

            val innerLines = innerRaw
                .lines()
                .map { it.trimEnd() }
                .filter { it.isNotBlank() }
                .toMutableList()

            val resolvedHeaderIdx = innerLines.indexOfFirst { it.trimStart().startsWith("#") }
            if (resolvedHeaderIdx == -1) {
                innerLines.add(0, headerLine)
            }

            val existingEntryIdx = innerLines.indexOfFirst { line ->
                line.trimStart().startsWith("-") && line.contains(matchToken, ignoreCase = false)
            }
            if (existingEntryIdx != -1) {
                innerLines[existingEntryIdx] = entryLine
            } else {
                innerLines.add(entryLine)
            }

            val newBlock = buildString {
                appendLine(START_MARKER)
                innerLines.forEach { appendLine(it) }
                append(END_MARKER)
            }

            return buildString {
                if (before.isNotBlank()) {
                    append(before)
                    append("\n\n")
                }
                append(newBlock)
                if (after.isNotBlank()) {
                    append("\n\n")
                    append(after)
                }
            }.trimEnd()
        } else {
            val managedBlock = buildString {
                appendLine(START_MARKER)
                appendLine(headerLine)
                appendLine(entryLine)
                append(END_MARKER)
            }
            val cleanedExisting = existingContent.trim()
            return if (cleanedExisting.isBlank()) {
                if (fallbackBodyPrefix.isNotBlank()) {
                    "${fallbackBodyPrefix.trimEnd()}\n\n$managedBlock"
                } else {
                    managedBlock
                }
            } else {
                "$cleanedExisting\n\n$managedBlock"
            }
        }
    }

    suspend fun recordHabitProgressInNote(
        database: AppDatabase,
        context: Context,
        habit: Habit,
        log: HabitLog,
        nowMillis: Long = System.currentTimeMillis()
    ): Note? = withContext(Dispatchers.IO) {
        val mode = habit.resolvedJournalMode
        if (mode == HabitJournalMode.NONE) return@withContext null

        writeMutex.withLock {
            val noteDao = database.noteDao()
            val timeFormatted = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(nowMillis))

            val savedNote: Note = when (mode) {
                HabitJournalMode.DAILY_UNIFIED -> {
                    val targetTitle = "Diário · ${log.dateStr}"
                    val existing = noteDao.getNotesByDateSync(log.dateStr)
                        .firstOrNull { !it.isDeleted && it.title == targetTitle }
                        ?: noteDao.getNoteByTitle(targetTitle)?.takeIf { !it.isDeleted }

                    val entryLine = formatHabitEntryLine(
                        habit = habit,
                        log = log,
                        useDateAsKeyLabel = false,
                        timeFormatted = timeFormatted
                    )
                    val matchToken = "**${habit.title}**"
                    val header = "## Hábitos de ${log.dateStr}"

                    if (existing != null) {
                        val updatedContent = upsertJournalSection(
                            existingContent = existing.content,
                            headerLine = header,
                            matchToken = matchToken,
                            entryLine = entryLine
                        )
                        val updatedNote = existing.copy(content = updatedContent, updatedAt = nowMillis)
                        noteDao.updateNote(updatedNote)
                        updatedNote
                    } else {
                        val initialContent = upsertJournalSection(
                            existingContent = "",
                            headerLine = header,
                            matchToken = matchToken,
                            entryLine = entryLine,
                            fallbackBodyPrefix = "# Diário · ${log.dateStr}\n\nEspaço livre para reflexões do dia:"
                        )
                        val created = Note(
                            uuid = UUID.randomUUID().toString(),
                            title = targetTitle,
                            content = initialContent,
                            category = habit.category.ifBlank { "Hábitos" },
                            iconEmoji = "📓",
                            associatedDate = log.dateStr,
                            updatedAt = nowMillis
                        )
                        val newId = noteDao.insertNote(created)
                        created.copy(id = newId)
                    }
                }

                HabitJournalMode.HABIT_DEDICATED -> {
                    val targetTitle = "Diário · ${habit.title}"
                    val existing = habit.linkedJournalNoteUuid
                        ?.takeIf { it.isNotBlank() }
                        ?.let { uuid -> noteDao.getNoteByUuid(uuid)?.takeIf { !it.isDeleted } }
                        ?: noteDao.getNoteByTitle(targetTitle)?.takeIf { !it.isDeleted }

                    val entryLine = formatHabitEntryLine(
                        habit = habit,
                        log = log,
                        useDateAsKeyLabel = true,
                        timeFormatted = timeFormatted
                    )
                    val matchToken = "**${log.dateStr}**"
                    val header = "## Histórico · ${habit.iconEmoji} ${habit.title}"

                    if (existing != null) {
                        val updatedContent = upsertJournalSection(
                            existingContent = existing.content,
                            headerLine = header,
                            matchToken = matchToken,
                            entryLine = entryLine
                        )
                        val updatedNote = existing.copy(content = updatedContent, updatedAt = nowMillis)
                        noteDao.updateNote(updatedNote)
                        if (habit.linkedJournalNoteUuid != existing.uuid) {
                            database.habitDao().updateHabit(habit.copy(linkedJournalNoteUuid = existing.uuid))
                        }
                        updatedNote
                    } else {
                        val newUuid = UUID.randomUUID().toString()
                        val initialContent = upsertJournalSection(
                            existingContent = "",
                            headerLine = header,
                            matchToken = matchToken,
                            entryLine = entryLine,
                            fallbackBodyPrefix = "# ${habit.iconEmoji} ${habit.title}\n\n> ${habit.getVariantTargetSummary()}\n\nAnotações e reflexões sobre este hábito:"
                        )
                        val created = Note(
                            uuid = newUuid,
                            title = targetTitle,
                            content = initialContent,
                            category = habit.category.ifBlank { "Hábitos" },
                            iconEmoji = habit.iconEmoji.ifBlank { "📓" },
                            associatedDate = log.dateStr,
                            updatedAt = nowMillis
                        )
                        val newId = noteDao.insertNote(created)
                        database.habitDao().updateHabit(habit.copy(linkedJournalNoteUuid = newUuid))
                        created.copy(id = newId)
                    }
                }

                HabitJournalMode.NONE -> return@withLock null
            }

            if (!savedNote.isExternalDocument && !savedNote.isDeleted) {
                CitraPersistenceQueue.flushMarkdownSaveNow(
                    context = context,
                    title = savedNote.title,
                    content = savedNote.content,
                    uuid = savedNote.uuid
                )
            }
            savedNote
        }
    }

    suspend fun resolveOrCreateJournalNoteForHabit(
        database: AppDatabase,
        context: Context,
        habit: Habit,
        dateStr: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Note = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            val noteDao = database.noteDao()
            val effectiveMode = if (habit.resolvedJournalMode == HabitJournalMode.NONE) {
                HabitJournalMode.HABIT_DEDICATED
            } else {
                habit.resolvedJournalMode
            }

            val existing: Note? = when (effectiveMode) {
                HabitJournalMode.DAILY_UNIFIED -> {
                    val targetTitle = "Diário · $dateStr"
                    noteDao.getNotesByDateSync(dateStr).firstOrNull { !it.isDeleted && it.title == targetTitle }
                        ?: noteDao.getNoteByTitle(targetTitle)?.takeIf { !it.isDeleted }
                }
                HabitJournalMode.HABIT_DEDICATED, HabitJournalMode.NONE -> {
                    val targetTitle = "Diário · ${habit.title}"
                    habit.linkedJournalNoteUuid?.takeIf { it.isNotBlank() }?.let { uuid ->
                        noteDao.getNoteByUuid(uuid)?.takeIf { !it.isDeleted }
                    } ?: noteDao.getNoteByTitle(targetTitle)?.takeIf { !it.isDeleted }
                }
            }

            if (existing != null) {
                return@withLock existing
            }

            val newUuid = UUID.randomUUID().toString()
            val title = if (effectiveMode == HabitJournalMode.DAILY_UNIFIED) "Diário · $dateStr" else "Diário · ${habit.title}"
            val header = if (effectiveMode == HabitJournalMode.DAILY_UNIFIED) "## Hábitos de $dateStr" else "## Histórico · ${habit.iconEmoji} ${habit.title}"
            val prefix = if (effectiveMode == HabitJournalMode.DAILY_UNIFIED) {
                "# $title\n\nEspaço livre para reflexões do dia:"
            } else {
                "# ${habit.iconEmoji} ${habit.title}\n\n> ${habit.getVariantTargetSummary()}\n\nAnotações e reflexões sobre este hábito:"
            }
            val initialContent = "$prefix\n\n$START_MARKER\n$header\n$END_MARKER"

            val created = Note(
                uuid = newUuid,
                title = title,
                content = initialContent,
                category = habit.category.ifBlank { "Hábitos" },
                iconEmoji = if (effectiveMode == HabitJournalMode.DAILY_UNIFIED) "📓" else habit.iconEmoji.ifBlank { "📓" },
                associatedDate = dateStr,
                updatedAt = nowMillis
            )
            val newId = noteDao.insertNote(created)
            if (effectiveMode == HabitJournalMode.HABIT_DEDICATED) {
                database.habitDao().updateHabit(
                    habit.copy(
                        autoJournalMode = if (habit.resolvedJournalMode == HabitJournalMode.NONE) HabitJournalMode.HABIT_DEDICATED.id else habit.autoJournalMode,
                        linkedJournalNoteUuid = newUuid
                    )
                )
            }
            CitraPersistenceQueue.flushMarkdownSaveNow(
                context = context,
                title = created.title,
                content = created.content,
                uuid = newUuid
            )
            created.copy(id = newId)
        }
    }

    fun buildMeetingNoteFromExternalEvent(
        event: ExternalCalendarEvent,
        nowMillis: Long = System.currentTimeMillis()
    ): Note {
        val scheduleLabel = if (event.allDay) {
            "${event.dateStr} (Dia inteiro)"
        } else {
            "${event.dateStr} · ${event.startTimeStr}${if (event.endTimeStr.isNotBlank()) " – ${event.endTimeStr}" else ""}"
        }
        val locationRow = if (event.location.isNotBlank()) "\n| Local | ${event.location.replace("|", "/")} |" else ""
        val descSection = if (event.description.isNotBlank()) "\n\n## Detalhes do Evento\n${event.description.trim()}" else ""

        val content = buildString {
            append("# ${event.title}\n\n")
            append("| Campo | Informação |\n")
            append("| --- | --- |\n")
            append("| Agenda | ${event.calendarDisplayName.ifBlank { "Google Agenda" }.replace("|", "/")} |\n")
            append("| Horário | $scheduleLabel |")
            append(locationRow)
            append(descSection)
            append("\n\n## Pauta\n- [ ] Ponto principal 1\n- [ ] Ponto principal 2\n\n## Anotações\nEscreva aqui suas notas e decisões...\n")
        }

        return Note(
            uuid = UUID.randomUUID().toString(),
            title = event.title,
            content = content,
            category = "Trabalho",
            iconEmoji = "📅",
            associatedDate = event.dateStr,
            updatedAt = nowMillis
        )
    }
}
