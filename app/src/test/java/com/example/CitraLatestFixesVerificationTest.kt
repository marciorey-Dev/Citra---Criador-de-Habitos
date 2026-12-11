package com.example

import android.content.Context
import android.provider.CalendarContract
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import com.example.calendar.CalendarContractSyncEngine
import com.example.data.backup.BackupManager
import com.example.data.local.AppDatabase
import com.example.data.model.Habit
import com.example.data.model.HabitVariant
import com.example.data.model.NoteDocumentType
import com.example.data.model.Task
import com.example.data.model.TaskPriority
import com.example.ui.screens.organization.HabitDayVisualState
import com.example.ui.screens.organization.notes.NotePreviewBlockKind
import com.example.ui.screens.organization.notes.NotePreviewParser
import com.example.ui.screens.organization.notes.ObsidianMarkdownEngine
import com.example.ui.screens.organization.resolveHabitDayVisualState
import com.example.util.ExternalDocumentUriHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CitraLatestFixesVerificationTest {

    @Test
    fun `ppt and pptx support is completely removed`() {
        val ids = NoteDocumentType.entries.map { it.id }
        assertFalse(ids.contains("PPT"))
        assertFalse(ids.contains("PPTX"))
        assertEquals(NoteDocumentType.MARKDOWN, NoteDocumentType.fromId("PPT"))

        assertNull(
            ExternalDocumentUriHelper.detectExternalDocumentTypeFromMeta(
                displayName = "apresentacao.pptx",
                mimeType = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            )
        )
        assertNull(
            ExternalDocumentUriHelper.detectExternalDocumentTypeFromMeta(
                displayName = "aula.ppt",
                mimeType = "application/vnd.ms-powerpoint"
            )
        )
    }

    @Test
    fun `google calendar fallback intent defaults Citra tasks to orange and habits to mango`() {
        val task = Task(
            id = 42L,
            title = "Revisar entrega",
            category = "Trabalho",
            priority = TaskPriority.ALTA,
            dueDateTimestamp = System.currentTimeMillis() + 3_600_000L,
            syncToCalendar = true
        )
        val intent = CalendarContractSyncEngine.buildFallbackCalendarInsertIntent(task)
        assertEquals(
            CalendarContractSyncEngine.DEFAULT_CITRA_EVENT_COLOR,
            intent.getIntExtra(CalendarContract.Events.EVENT_COLOR, 0)
        )
        assertEquals(0xFFF4511E.toInt(), CalendarContractSyncEngine.DEFAULT_CITRA_EVENT_COLOR)

        val chosenKey = CalendarContractSyncEngine.findClosestOrangeColorKey(
            listOf(
                "1" to 0xFF7986CB.toInt(), // lavender
                "6" to 0xFFF4511E.toInt(), // tangerine orange
                "2" to 0xFF33B679.toInt()  // sage green
            )
        )
        assertEquals("6", chosenKey)

        // Habits use Mango (#F6BF26) + RRULE
        val habit = Habit(
            id = 7L,
            title = "Beber água",
            category = "Saúde",
            reminderTime = "08:30",
            frequencyDays = "2,4,6",
            habitVariant = HabitVariant.TIMED.id,
            targetValue = 25,
            syncToCalendar = true
        )
        val habitIntent = CalendarContractSyncEngine.buildFallbackCalendarInsertIntent(habit)
        assertEquals(0xFFF6BF26.toInt(), CalendarContractSyncEngine.HABIT_CITRA_EVENT_COLOR)
        assertEquals(
            CalendarContractSyncEngine.HABIT_CITRA_EVENT_COLOR,
            habitIntent.getIntExtra(CalendarContract.Events.EVENT_COLOR, 0)
        )
        assertEquals(
            "FREQ=WEEKLY;BYDAY=MO,WE,FR",
            habitIntent.getStringExtra(CalendarContract.Events.RRULE)
        )
        assertEquals("FREQ=DAILY;INTERVAL=1", CalendarContractSyncEngine.buildHabitRecurrenceRule(habit.copy(frequencyDays = "ALL")))
        assertEquals("FREQ=DAILY;INTERVAL=2", CalendarContractSyncEngine.buildHabitRecurrenceRule(habit.copy(frequencyDays = "ALTERNATE")))

        val chosenMangoKey = CalendarContractSyncEngine.findClosestMangoColorKey(
            listOf(
                "6" to 0xFFF4511E.toInt(), // Tangerine orange (Tasks)
                "5" to 0xFFF6BF26.toInt(), // Banana / Mango (Habits)
                "2" to 0xFF33B679.toInt()  // Sage green
            )
        )
        assertEquals("5", chosenMangoKey)
        assertTrue(CalendarContractSyncEngine.shouldSyncHabitToCalendar(habit, syncEnabled = true))
        assertFalse(CalendarContractSyncEngine.shouldSyncHabitToCalendar(habit.copy(syncToCalendar = false), syncEnabled = true))

        assertTrue(CalendarContractSyncEngine.shouldRequestExpeditedSyncForAccount("com.google"))
        assertFalse(CalendarContractSyncEngine.shouldRequestExpeditedSyncForAccount("LOCAL"))
        assertFalse(CalendarContractSyncEngine.shouldRequestExpeditedSyncForAccount("com.android.local"))
        assertFalse(CalendarContractSyncEngine.shouldRequestExpeditedSyncForAccount(""))
        CalendarContractSyncEngine.invalidateCaches()
    }

    @Test
    fun `targeted calendar sync meta update preserves concurrent task and habit edits`() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val taskId = db.taskDao().insertTask(
                Task(
                    title = "Enviar relatório",
                    category = "Trabalho",
                    priority = TaskPriority.ALTA,
                    isCompleted = false
                )
            )
            // Simulate concurrent user edit completing the task before async calendar sync finishes
            val editedTask = db.taskDao().getTaskById(taskId)!!.copy(isCompleted = true, title = "Enviar relatório v2")
            db.taskDao().updateTask(editedTask)

            db.taskDao().updateCalendarSyncMeta(taskId, calendarEventId = 9001L, lastCalendarSyncAt = 1700000999L)
            val finalTask = db.taskDao().getTaskById(taskId)!!
            assertTrue(finalTask.isCompleted)
            assertEquals("Enviar relatório v2", finalTask.title)
            assertEquals(9001L, finalTask.calendarEventId)
            assertEquals(1700000999L, finalTask.lastCalendarSyncAt)

            val habitId = db.habitDao().insertHabit(
                Habit(
                    title = "Alongar",
                    category = "Saúde",
                    reminderTime = "09:00",
                    currentStreak = 0
                )
            )
            val editedHabit = db.habitDao().getHabitById(habitId)!!.copy(currentStreak = 4, completedDatesCsv = "2026-04-10")
            db.habitDao().updateHabit(editedHabit)

            db.habitDao().updateCalendarSyncMeta(habitId, calendarEventId = 8002L, lastCalendarSyncAt = 1700000888L)
            val finalHabit = db.habitDao().getHabitById(habitId)!!
            assertEquals(4, finalHabit.currentStreak)
            assertEquals("2026-04-10", finalHabit.completedDatesCsv)
            assertEquals(8002L, finalHabit.calendarEventId)
            assertEquals(1700000888L, finalHabit.lastCalendarSyncAt)
        } finally {
            db.close()
        }
    }

    @Test
    fun `habit day visual states distinguish completed green, pending today theme, missed past red, and neutral`() {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val createdAt = sdf.parse("2026-04-06")!!.time // Monday
        val habit = Habit(
            id = 1L,
            title = "Meditar",
            frequencyDays = "2,4,6", // Mon, Wed, Fri
            createdAt = createdAt
        )
        val todayStr = "2026-04-10" // Friday

        // Completed today or past -> COMPLETED (green in both light and dark modes)
        assertEquals(
            HabitDayVisualState.COMPLETED,
            resolveHabitDayVisualState(habit, dateStr = todayStr, todayStr = todayStr, isCompleted = true)
        )
        assertEquals(
            HabitDayVisualState.COMPLETED,
            resolveHabitDayVisualState(habit, dateStr = "2026-04-06", todayStr = todayStr, isCompleted = true)
        )

        // Uncompleted today -> PENDING_TODAY (theme primary), unless relapsed -> MISSED_PAST (red)
        assertEquals(
            HabitDayVisualState.PENDING_TODAY,
            resolveHabitDayVisualState(habit, dateStr = todayStr, todayStr = todayStr, isCompleted = false, isRelapsedToday = false)
        )
        assertEquals(
            HabitDayVisualState.MISSED_PAST,
            resolveHabitDayVisualState(habit, dateStr = todayStr, todayStr = todayStr, isCompleted = false, isRelapsedToday = true)
        )

        // Scheduled past day >= createdAt and uncompleted -> MISSED_PAST (red)
        assertEquals(
            HabitDayVisualState.MISSED_PAST,
            resolveHabitDayVisualState(habit, dateStr = "2026-04-08", todayStr = todayStr, isCompleted = false)
        )

        // Unscheduled past day (Tuesday 2026-04-07), pre-creation day (2026-04-05), and future day (2026-04-11) -> NEUTRAL
        assertEquals(
            HabitDayVisualState.NEUTRAL,
            resolveHabitDayVisualState(habit, dateStr = "2026-04-07", todayStr = todayStr, isCompleted = false)
        )
        assertEquals(
            HabitDayVisualState.NEUTRAL,
            resolveHabitDayVisualState(habit, dateStr = "2026-04-05", todayStr = todayStr, isCompleted = false)
        )
        assertEquals(
            HabitDayVisualState.NEUTRAL,
            resolveHabitDayVisualState(habit, dateStr = "2026-04-11", todayStr = todayStr, isCompleted = false)
        )
    }

    @Test
    fun `database migration 20 to 21 adds habit calendar sync columns cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_20_21_test.db"
        context.deleteDatabase(dbName)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(20) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS habits (
                                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                title TEXT NOT NULL,
                                category TEXT NOT NULL,
                                iconEmoji TEXT NOT NULL,
                                reminderTime TEXT NOT NULL,
                                reminderLeadMinutes INTEGER NOT NULL,
                                frequencyDays TEXT NOT NULL,
                                currentStreak INTEGER NOT NULL,
                                bestStreak INTEGER NOT NULL,
                                lastCompletedDate TEXT NOT NULL,
                                completedDatesCsv TEXT NOT NULL,
                                customSoundUri TEXT NOT NULL,
                                loopAlarm INTEGER NOT NULL,
                                habitVariant TEXT NOT NULL,
                                targetValue INTEGER NOT NULL,
                                unit TEXT NOT NULL,
                                stepValue INTEGER NOT NULL,
                                autoJournalMode TEXT NOT NULL,
                                linkedJournalNoteUuid TEXT,
                                createdAt INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            "INSERT INTO habits (title, category, iconEmoji, reminderTime, reminderLeadMinutes, frequencyDays, currentStreak, bestStreak, lastCompletedDate, completedDatesCsv, customSoundUri, loopAlarm, habitVariant, targetValue, unit, stepValue, autoJournalMode, linkedJournalNoteUuid, createdAt) VALUES ('Ler', 'Estudos', '📚', '20:00', 10, 'ALL', 1, 1, '', '', '', 0, 'CHECK', 1, '', 1, 'NONE', NULL, 1000)"
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val db = helper.writableDatabase
        AppDatabase.MIGRATION_20_21.migrate(db)

        db.query("SELECT syncToCalendar, calendarEventId, lastCalendarSyncAt FROM habits WHERE title = 'Ler'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
            assertTrue(cursor.isNull(1))
            assertTrue(cursor.isNull(2))
        }
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `backup json preserves habit calendar sync fields on export and import`() {
        val original = Habit(
            id = 99L,
            title = "Correr",
            category = "Saúde",
            reminderTime = "07:15",
            syncToCalendar = false,
            calendarEventId = 55123L,
            lastCalendarSyncAt = 1700000123456L
        )
        val json = BackupManager.createBackupJson(
            tasks = emptyList(),
            habits = listOf(original),
            focusSessions = emptyList(),
            categories = emptyList(),
            achievements = emptyList()
        )
        val parsed = BackupManager.parseBackupJson(json)
        assertEquals(1, parsed.habits.size)
        val restored = parsed.habits.first()
        assertFalse(restored.syncToCalendar)
        assertEquals(55123L, restored.calendarEventId)
        assertEquals(1700000123456L, restored.lastCalendarSyncAt)
    }

    @Test
    fun `large note markdown live preview, cursor lookup, media guard and card parser stay fast`() {
        val largeMarkdown = buildString {
            append("# Nota Enorme\n")
            append("- [ ] Verificar sincronização\n")
            repeat(1_200) { idx ->
                append("Linha $idx com [link simples](https://example.com) e texto contínuo para testar desempenho sem travar.\n")
            }
            append("## Seção Final\n")
            append("**Negrito final** na última linha.")
        }
        assertTrue(largeMarkdown.length > 60_000)

        val cursorOffset = largeMarkdown.length - 10
        val lineInfo = ObsidianMarkdownEngine.findCursorLine(largeMarkdown, cursorOffset)
        assertTrue(lineInfo.lineContent.contains("Negrito final"))
        assertTrue(lineInfo.lineIndex >= 1_200)

        val mediaTokens = ObsidianMarkdownEngine.parseMediaTokens(largeMarkdown)
        assertTrue(mediaTokens.isEmpty())

        val startNs = System.nanoTime()
        val styled = ObsidianMarkdownEngine.buildLivePreviewAnnotatedString(
            text = largeMarkdown,
            selection = TextRange(cursorOffset),
            primaryColor = Color(0xFFFF6A00),
            textColor = Color.Black,
            isDarkBg = false,
            hasSelection = true
        )
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        assertEquals(largeMarkdown.length, styled.length)
        assertTrue("Expected fast live-preview styling (< 500ms), took ${elapsedMs}ms", elapsedMs < 500L)

        val previewElements = NotePreviewParser.parseElements(largeMarkdown, maxElements = 3)
        assertEquals(3, previewElements.size)
        assertEquals(NotePreviewBlockKind.HEADING, previewElements[0].kind)
        assertEquals(NotePreviewBlockKind.TASK_UNCHECKED, previewElements[1].kind)
    }
}
