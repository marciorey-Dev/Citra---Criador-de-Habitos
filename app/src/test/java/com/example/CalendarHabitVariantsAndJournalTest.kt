package com.example

import android.app.Application
import android.content.Intent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.calendar.CalendarContractSyncEngine
import com.example.data.backup.BackupManager
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesManager
import com.example.data.model.Category
import com.example.data.model.ExternalCalendarEvent
import com.example.data.model.Habit
import com.example.data.model.HabitJournalMode
import com.example.data.model.HabitLog
import com.example.data.model.HabitVariant
import com.example.data.model.Task
import com.example.data.model.TaskPriority
import com.example.data.repository.CitraRepository
import com.example.ui.screens.organization.AddHabitDialog
import com.example.ui.screens.organization.EditHabitDialog
import com.example.ui.screens.organization.HabitItemCard
import com.example.util.HabitJournalNoteEngine
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CalendarHabitVariantsAndJournalTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: CitraRepository

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CitraRepository(app, db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `migration 16 to 17 adds calendar, habit variant columns and habit_logs table cleanly`() {
        val dbName = "migration_16_17_test.db"
        app.deleteDatabase(dbName)
        val helper: SupportSQLiteOpenHelper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(app)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(16) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS tasks (
                                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                title TEXT NOT NULL,
                                category TEXT NOT NULL,
                                priority TEXT NOT NULL,
                                isCompleted INTEGER NOT NULL,
                                dueDateText TEXT NOT NULL,
                                dueDateTimestamp INTEGER,
                                reminderMinutesBefore INTEGER NOT NULL,
                                customSoundUri TEXT NOT NULL,
                                loopAlarm INTEGER NOT NULL,
                                isDisruptive INTEGER NOT NULL DEFAULT 0,
                                isWontDo INTEGER NOT NULL DEFAULT 0,
                                createdAt INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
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
                                createdAt INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        val rawDb = helper.writableDatabase
        rawDb.execSQL("INSERT INTO tasks (title, category, priority, isCompleted, dueDateText, reminderMinutesBefore, customSoundUri, loopAlarm, createdAt) VALUES ('Reunião', 'Trabalho', 'ALTA', 0, '2026-11-30 14:00', 15, '', 0, 1000)")
        rawDb.execSQL("INSERT INTO habits (title, category, iconEmoji, reminderTime, reminderLeadMinutes, frequencyDays, currentStreak, bestStreak, lastCompletedDate, completedDatesCsv, customSoundUri, loopAlarm, createdAt) VALUES ('Água', 'Saúde', '💧', '09:00', 10, 'ALL', 2, 5, '', '', '', 0, 1000)")

        AppDatabase.MIGRATION_16_17.migrate(rawDb)

        rawDb.query("SELECT syncToCalendar, calendarEventId FROM tasks").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
            assertTrue(c.isNull(1))
        }
        rawDb.query("SELECT habitVariant, targetValue, stepValue, autoJournalMode FROM habits").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("CHECK", c.getString(0))
            assertEquals(1, c.getInt(1))
            assertEquals(1, c.getInt(2))
            assertEquals("NONE", c.getString(3))
        }
        rawDb.query("SELECT name FROM sqlite_master WHERE type='table' AND name='habit_logs'").use { c ->
            assertTrue(c.moveToFirst())
        }

        rawDb.close()
        helper.close()
        app.deleteDatabase(dbName)
    }

    @Test
    fun `backup manager roundtrips habitLogs, habit variants and task calendar sync fields`() {
        val task = Task(
            id = 10L,
            title = "Entrega Projeto",
            category = "Trabalho",
            priority = TaskPriority.ALTA,
            dueDateText = "2026-12-01 10:00",
            dueDateTimestamp = 1796119200000L,
            syncToCalendar = false,
            calendarEventId = 9988L,
            lastCalendarSyncAt = 1796000000000L,
            sourceExternalEventKey = "55_1796119200000"
        )
        val habit = Habit(
            id = 20L,
            title = "Beber Água",
            category = "Saúde",
            habitVariant = HabitVariant.NUMERIC.id,
            targetValue = 2000,
            unit = "ml",
            stepValue = 250,
            autoJournalMode = HabitJournalMode.DAILY_UNIFIED.id,
            linkedJournalNoteUuid = "uuid-water-journal"
        )
        val habitLog = HabitLog(
            habitId = 20L,
            dateStr = "2026-11-30",
            progressValue = 1250,
            focusedMinutes = 0,
            status = HabitLog.STATUS_PENDING,
            dailyNoteSnippet = "Metade concluída",
            updatedAt = 1796000001000L
        )

        val json = BackupManager.createBackupJson(
            tasks = listOf(task),
            habits = listOf(habit),
            focusSessions = emptyList(),
            categories = emptyList(),
            achievements = emptyList(),
            habitLogs = listOf(habitLog)
        )
        val parsed = BackupManager.parseBackupJson(json)

        assertEquals(1, parsed.tasks.size)
        val parsedTask = parsed.tasks.first()
        assertFalse(parsedTask.syncToCalendar)
        assertEquals(9988L, parsedTask.calendarEventId)
        assertEquals("55_1796119200000", parsedTask.sourceExternalEventKey)

        assertEquals(1, parsed.habits.size)
        val parsedHabit = parsed.habits.first()
        assertEquals(HabitVariant.NUMERIC.id, parsedHabit.habitVariant)
        assertEquals(2000, parsedHabit.targetValue)
        assertEquals("ml", parsedHabit.unit)
        assertEquals(250, parsedHabit.stepValue)
        assertEquals(HabitJournalMode.DAILY_UNIFIED.id, parsedHabit.autoJournalMode)
        assertEquals("uuid-water-journal", parsedHabit.linkedJournalNoteUuid)

        assertEquals(1, parsed.habitLogs.size)
        val parsedLog = parsed.habitLogs.first()
        assertEquals(20L, parsedLog.habitId)
        assertEquals("2026-11-30", parsedLog.dateStr)
        assertEquals(1250, parsedLog.progressValue)
        assertEquals("Metade concluída", parsedLog.dailyNoteSnippet)

        // Legacy compatibility: JSON without habitLogs or new fields parses with safe defaults
        val legacyJson = """
            {
              "version": 1,
              "tasks": [{"id": 1, "title": "Antiga"}],
              "habits": [{"id": 2, "title": "Meditar"}],
              "focusSessions": [],
              "categories": [],
              "achievements": []
            }
        """.trimIndent()
        val legacyParsed = BackupManager.parseBackupJson(legacyJson)
        assertTrue(legacyParsed.tasks.first().syncToCalendar)
        assertNull(legacyParsed.tasks.first().calendarEventId)
        assertEquals(HabitVariant.CHECK.id, legacyParsed.habits.first().habitVariant)
        assertEquals(HabitJournalMode.NONE.id, legacyParsed.habits.first().autoJournalMode)
        assertTrue(legacyParsed.habitLogs.isEmpty())
    }

    @Test
    fun `repository tracks numeric, timed and avoid habit variants and preserves bestStreak on relapse`() = runBlocking {
        val dateStr = "2026-11-30"

        // 1. NUMERIC
        val numericId = repository.insertHabit(
            Habit(
                title = "Hidratação",
                habitVariant = HabitVariant.NUMERIC.id,
                targetValue = 1000,
                unit = "ml",
                stepValue = 500
            )
        )
        val numericHabit = db.habitDao().getHabitById(numericId)!!

        val (step1Log, done1) = repository.incrementNumericHabit(numericHabit, 500, dateStr)
        assertEquals(500, step1Log.progressValue)
        assertFalse(done1)
        assertEquals(HabitLog.STATUS_PENDING, step1Log.status)

        val (step2Log, done2) = repository.incrementNumericHabit(db.habitDao().getHabitById(numericId)!!, 500, dateStr)
        assertEquals(1000, step2Log.progressValue)
        assertTrue(done2)
        assertEquals(HabitLog.STATUS_COMPLETED, step2Log.status)
        assertTrue(db.habitDao().getHabitById(numericId)!!.completedDatesCsv.contains(dateStr))

        val (stepDownLog, done3) = repository.incrementNumericHabit(db.habitDao().getHabitById(numericId)!!, -500, dateStr)
        assertEquals(500, stepDownLog.progressValue)
        assertFalse(done3)
        assertFalse(db.habitDao().getHabitById(numericId)!!.completedDatesCsv.contains(dateStr))

        // 2. TIMED
        val timedId = repository.insertHabit(
            Habit(
                title = "Leitura Profunda",
                habitVariant = HabitVariant.TIMED.id,
                targetValue = 30
            )
        )
        val (tLog1, tDone1) = repository.recordTimedHabitMinutes(db.habitDao().getHabitById(timedId)!!, 15, dateStr)
        assertEquals(15, tLog1.focusedMinutes)
        assertFalse(tDone1)

        val (tLog2, tDone2) = repository.recordTimedHabitMinutes(db.habitDao().getHabitById(timedId)!!, 20, dateStr)
        assertEquals(35, tLog2.focusedMinutes)
        assertTrue(tDone2)
        assertEquals(HabitLog.STATUS_COMPLETED, tLog2.status)

        // 3. AVOID
        val avoidId = repository.insertHabit(
            Habit(
                title = "Sem Açúcar",
                habitVariant = HabitVariant.AVOID.id,
                currentStreak = 4,
                bestStreak = 7,
                completedDatesCsv = "2026-11-26,2026-11-27,2026-11-28,2026-11-29"
            )
        )
        val (cleanLog, cleanHabit) = repository.recordAvoidHabitStatus(db.habitDao().getHabitById(avoidId)!!, dateStr, isRelapse = false)
        assertEquals(HabitLog.STATUS_CLEAN, cleanLog.status)
        assertEquals(5, cleanHabit.currentStreak)
        assertEquals(7, cleanHabit.bestStreak)

        val (relapseLog, relapsedHabit) = repository.recordAvoidHabitStatus(cleanHabit, dateStr, isRelapse = true)
        assertEquals(HabitLog.STATUS_RELAPSED, relapseLog.status)
        assertEquals(0, relapsedHabit.currentStreak)
        assertEquals(7, relapsedHabit.bestStreak)
        assertFalse(relapsedHabit.completedDatesCsv.contains(dateStr))
    }

    @Test
    fun `HabitJournalNoteEngine updates daily unified and dedicated notes idempotently preserving user markdown`() = runBlocking {
        val dateStr = "2026-11-30"

        // Upsert pure Markdown section preserves content outside markers
        val existingWithUserNotes = """
            # Meu Dia

            Minha anotação pessoal antes do bloco.

            ${HabitJournalNoteEngine.START_MARKER}
            ## Hábitos de $dateStr
            - 💧 **Beber Água**: 500/2000 ml (Em andamento) (09:00)
            ${HabitJournalNoteEngine.END_MARKER}

            Reflexão final que não deve sumir!
        """.trimIndent()

        val updatedSection = HabitJournalNoteEngine.upsertJournalSection(
            existingContent = existingWithUserNotes,
            headerLine = "## Hábitos de $dateStr",
            matchToken = "**Beber Água**",
            entryLine = "- 💧 **Beber Água**: 1500/2000 ml (Em andamento) (14:20)"
        )
        assertTrue(updatedSection.contains("Minha anotação pessoal antes do bloco."))
        assertTrue(updatedSection.contains("Reflexão final que não deve sumir!"))
        assertTrue(updatedSection.contains("1500/2000 ml"))
        assertFalse(updatedSection.contains(": 500/2000 ml"))
        assertFalse(updatedSection.contains("(09:00)"))

        // Dedicated mode links UUID onto Habit and appends per-date entry once
        val habitId = db.habitDao().insertHabit(
            Habit(
                title = "Meditar",
                iconEmoji = "🧘",
                habitVariant = HabitVariant.TIMED.id,
                targetValue = 20,
                autoJournalMode = HabitJournalMode.HABIT_DEDICATED.id
            )
        )
        val habit = db.habitDao().getHabitById(habitId)!!
        val note1 = HabitJournalNoteEngine.recordHabitProgressInNote(
            database = db,
            context = app,
            habit = habit,
            log = HabitLog(habitId = habitId, dateStr = dateStr, focusedMinutes = 10, progressValue = 10, status = HabitLog.STATUS_PENDING),
            nowMillis = 1796030000000L
        )
        assertNotNull(note1)
        assertEquals("Diário · Meditar", note1!!.title)
        val linkedHabit = db.habitDao().getHabitById(habitId)!!
        assertEquals(note1.uuid, linkedHabit.linkedJournalNoteUuid)

        // Second update on same date replaces the single date line rather than duplicating
        val note2 = HabitJournalNoteEngine.recordHabitProgressInNote(
            database = db,
            context = app,
            habit = linkedHabit,
            log = HabitLog(habitId = habitId, dateStr = dateStr, focusedMinutes = 20, progressValue = 20, status = HabitLog.STATUS_COMPLETED),
            nowMillis = 1796033600000L
        )!!
        val dateOccurrences = note2.content.split("**$dateStr**").size - 1
        assertEquals(1, dateOccurrences)
        assertTrue(note2.content.contains("20/20 min (Meta atingida)"))

        // External event meeting note draft
        val extEvent = ExternalCalendarEvent(
            eventId = 77L,
            instanceBeginMs = 1796040000000L,
            instanceEndMs = 1796043600000L,
            title = "Alinhamento Trimestral",
            description = "Revisar metas Q4",
            location = "Sala 3",
            calendarId = 1L,
            calendarDisplayName = "Trabalho",
            accountName = "user@example.com",
            calendarColor = 0xFF4285F4.toInt(),
            allDay = false,
            dateStr = dateStr,
            startTimeStr = "10:00",
            endTimeStr = "11:00"
        )
        val meetingNote = HabitJournalNoteEngine.buildMeetingNoteFromExternalEvent(extEvent)
        assertTrue(meetingNote.title.contains("Alinhamento Trimestral"))
        assertTrue(meetingNote.content.contains("Sala 3"))
        assertTrue(meetingNote.content.contains("Revisar metas Q4"))
        assertEquals(dateStr, meetingNote.associatedDate)
    }

    @Test
    fun `CalendarContractSyncEngine rules, category exclusions and fallback intent behave consistently`() {
        val prefs = PreferencesManager(app)
        prefs.setCategoryCalendarSyncEnabled("Pessoal", false)
        assertFalse(prefs.isCategoryCalendarSyncEnabled("Pessoal"))
        assertTrue(prefs.isCategoryCalendarSyncEnabled("Trabalho"))

        prefs.setExternalCalendarVisible(5L, false)
        assertTrue(prefs.hiddenExternalCalendarIds.value.contains(5L))
        prefs.setExternalCalendarVisible(5L, true)
        assertFalse(prefs.hiddenExternalCalendarIds.value.contains(5L))

        val dueTs = 1796050000000L
        val syncableTask = Task(title = "Dentista", dueDateText = "2026-11-30 15:00", dueDateTimestamp = dueTs, syncToCalendar = true)
        val optOutTask = syncableTask.copy(syncToCalendar = false)
        val wontDoTask = syncableTask.copy(isWontDo = true)
        val undatedTask = Task(title = "Sem data", dueDateText = "", dueDateTimestamp = null, syncToCalendar = true)

        assertTrue(CalendarContractSyncEngine.shouldSyncTaskToCalendar(syncableTask, syncEnabled = true))
        assertFalse(CalendarContractSyncEngine.shouldSyncTaskToCalendar(syncableTask, syncEnabled = false))
        assertFalse(CalendarContractSyncEngine.shouldSyncTaskToCalendar(optOutTask, syncEnabled = true))
        assertFalse(CalendarContractSyncEngine.shouldSyncTaskToCalendar(wontDoTask, syncEnabled = true))
        assertFalse(CalendarContractSyncEngine.shouldSyncTaskToCalendar(undatedTask, syncEnabled = true))

        val intent = CalendarContractSyncEngine.buildFallbackCalendarInsertIntent(syncableTask, durationMinutes = 45)
        assertEquals(Intent.ACTION_INSERT, intent.action)
        assertEquals("Dentista", intent.getStringExtra(android.provider.CalendarContract.Events.TITLE))
        assertEquals(dueTs, intent.getLongExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, -1L))
        assertEquals(dueTs + 45 * 60_000L, intent.getLongExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, -1L))
    }

    @Test
    fun `compact AddHabitDialog hides secondary options until Mais detalhes and saves variant fields`() {
        var capturedTitle = ""
        var capturedVariant = ""
        var capturedTarget = 0
        var capturedUnit = ""
        var capturedStep = 0
        var capturedJournalMode = ""

        composeTestRule.setContent {
            MaterialTheme {
                AddHabitDialog(
                    categories = listOf(Category(name = "Saúde", emoji = "💧")),
                    onDismiss = {},
                    onConfirm = { title, _, _, _, _, _, _, _, variant, target, unit, step, journalMode ->
                        capturedTitle = title
                        capturedVariant = variant
                        capturedTarget = target
                        capturedUnit = unit
                        capturedStep = step
                        capturedJournalMode = journalMode
                    }
                )
            }
        }
        composeTestRule.waitForIdle()

        // Secondary options inside "Mais detalhes" must NOT be visible initially
        composeTestRule.onNodeWithTag("habit_journal_mode_daily_unified").assertDoesNotExist()

        // Fill essential title and switch to Meta Numérica
        composeTestRule.onNodeWithTag("habit_title_input").performTextInput("Tomar Água")
        composeTestRule.onNodeWithTag("habit_variant_numeric").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("habit_target_input").performTextReplacement("2500")
        composeTestRule.onNodeWithTag("habit_unit_input").performTextReplacement("ml")
        composeTestRule.onNodeWithTag("habit_step_input").performTextReplacement("250")

        // Expand "Mais detalhes" and select unified daily journal
        composeTestRule.onNodeWithTag("habit_more_details_toggle").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("habit_journal_mode_daily_unified").performScrollTo().assertIsDisplayed().performClick()

        composeTestRule.onNodeWithTag("save_habit_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertEquals("Tomar Água", capturedTitle)
        assertEquals(HabitVariant.NUMERIC.id, capturedVariant)
        assertEquals(2500, capturedTarget)
        assertEquals("ml", capturedUnit)
        assertEquals(250, capturedStep)
        assertEquals(HabitJournalMode.DAILY_UNIFIED.id, capturedJournalMode)
    }

    @Test
    fun `HabitItemCard renders variant controls and dispatches increment, focus and avoid actions`() {
        var numericDelta = 0
        var focusStarted = false
        var avoidRelapseFlag: Boolean? = null

        val numericHabit = Habit(
            id = 1L,
            title = "Água",
            habitVariant = HabitVariant.NUMERIC.id,
            targetValue = 2000,
            unit = "ml",
            stepValue = 250
        )
        val timedHabit = Habit(
            id = 2L,
            title = "Ler",
            habitVariant = HabitVariant.TIMED.id,
            targetValue = 30
        )
        val avoidHabit = Habit(
            id = 3L,
            title = "Sem Refrigerante",
            habitVariant = HabitVariant.AVOID.id
        )

        composeTestRule.setContent {
            MaterialTheme {
                androidx.compose.foundation.layout.Column(
                    modifier = androidx.compose.ui.Modifier.verticalScroll(rememberScrollState())
                ) {
                    HabitItemCard(
                        habit = numericHabit,
                        isDoneToday = false,
                        todayLog = HabitLog(habitId = 1L, dateStr = "2026-11-30", progressValue = 500),
                        onToggleToday = {},
                        onStepNumeric = { numericDelta = it },
                        onEdit = {},
                        onDelete = {}
                    )
                    HabitItemCard(
                        habit = timedHabit,
                        isDoneToday = false,
                        todayLog = HabitLog(habitId = 2L, dateStr = "2026-11-30", focusedMinutes = 10),
                        onToggleToday = {},
                        onStartTimedFocus = { focusStarted = true },
                        onEdit = {},
                        onDelete = {}
                    )
                    HabitItemCard(
                        habit = avoidHabit,
                        isDoneToday = false,
                        onToggleToday = {},
                        onMarkAvoid = { avoidRelapseFlag = it },
                        onEdit = {},
                        onDelete = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("PROGRESSO ATUAL").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("habit_numeric_inc_1").performScrollTo().performClick()
        assertEquals(250, numericDelta)

        composeTestRule.onNodeWithText("TEMPO DE FOCO").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("habit_start_focus_2").performScrollTo().performClick()
        assertTrue(focusStarted)

        composeTestRule.onNodeWithText("ABSTINÊNCIA").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("habit_avoid_clean_3").performScrollTo().performClick()
        assertEquals(false, avoidRelapseFlag)

        composeTestRule.onNodeWithTag("habit_avoid_relapse_3").performScrollTo().performClick()
        assertEquals(true, avoidRelapseFlag)

        assertEquals(3, composeTestRule.onAllNodesWithText("Frequência semanal").fetchSemanticsNodes().size)
    }

    @Test
    fun `EditHabitDialog triggers onDelete when delete icon button is tapped`() {
        var deleteCalled = false
        val habit = Habit(
            id = 99L,
            title = "Corrida Matinal",
            habitVariant = HabitVariant.NUMERIC.id,
            targetValue = 4,
            unit = "Ruas"
        )
        composeTestRule.setContent {
            MaterialTheme {
                EditHabitDialog(
                    habit = habit,
                    categories = listOf(Category(name = "Saúde", emoji = "🏃")),
                    onDismiss = {},
                    onConfirm = {},
                    onDelete = { deleteCalled = true }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("edit_habit_delete_btn").performClick()
        assertTrue(deleteCalled)
    }
}
