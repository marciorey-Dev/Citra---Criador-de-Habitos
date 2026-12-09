package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerType
import androidx.core.content.ContextCompat
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.EmptyTrashWorker
import com.example.data.local.AppDatabase
import com.example.data.model.Note
import com.example.data.model.NoteVersion
import com.example.data.model.Task
import com.example.data.model.TaskPriority
import com.example.data.model.compareStruckOutTasksDesc
import com.example.data.model.isStruckOut
import com.example.data.model.struckOutAt
import com.example.ui.screens.organization.notes.computeZoomPanDelta
import com.example.widget.CitraTasksWidgetProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CitraNewFeaturesVerificationTest {

    private lateinit var appContext: Context
    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        appContext = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(appContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `migration 19 to 20 adds wontDoAt and pendingPermanentDelete columns and index`() {
        val dbName = "citra_mig_19_20_test.db"
        appContext.deleteDatabase(dbName)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(appContext)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(19) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS tasks (
                                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                title TEXT NOT NULL,
                                category TEXT NOT NULL,
                                priority TEXT NOT NULL,
                                isCompleted INTEGER NOT NULL,
                                isWontDo INTEGER NOT NULL DEFAULT 0,
                                completedAt INTEGER DEFAULT NULL,
                                dueDateText TEXT NOT NULL,
                                dueDateTimestamp INTEGER DEFAULT NULL,
                                reminderMinutesBefore INTEGER NOT NULL,
                                isDisruptive INTEGER NOT NULL DEFAULT 0,
                                customSoundUri TEXT NOT NULL,
                                loopAlarm INTEGER NOT NULL,
                                createdAt INTEGER NOT NULL,
                                checklistJson TEXT NOT NULL DEFAULT '[]',
                                syncToCalendar INTEGER NOT NULL DEFAULT 1,
                                calendarEventId INTEGER DEFAULT NULL,
                                lastCalendarSyncAt INTEGER DEFAULT NULL,
                                sourceExternalEventKey TEXT DEFAULT NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS notes (
                                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                uuid TEXT NOT NULL DEFAULT '',
                                title TEXT NOT NULL,
                                content TEXT NOT NULL,
                                category TEXT NOT NULL,
                                isPinned INTEGER NOT NULL DEFAULT 0,
                                isArchived INTEGER NOT NULL DEFAULT 0,
                                isDeleted INTEGER NOT NULL DEFAULT 0,
                                deletedAt INTEGER DEFAULT NULL,
                                updatedAt INTEGER NOT NULL,
                                associatedDate TEXT DEFAULT NULL,
                                documentType TEXT NOT NULL DEFAULT 'MARKDOWN',
                                externalUri TEXT DEFAULT NULL
                            )
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )

        val rawDb = helper.writableDatabase
        rawDb.execSQL(
            "INSERT INTO tasks (title, category, priority, isCompleted, isWontDo, dueDateText, reminderMinutesBefore, customSoundUri, loopAlarm, createdAt) " +
                "VALUES ('Tarefa Antiga', 'Geral', 'ALTA', 0, 1, 'Hoje', 0, '', 0, 1000)"
        )
        rawDb.execSQL(
            "INSERT INTO notes (uuid, title, content, category, isDeleted, updatedAt) " +
                "VALUES ('u-1', 'Nota na Lixeira', 'Corpo', 'Geral', 1, 2000)"
        )

        AppDatabase.MIGRATION_19_20.migrate(rawDb)

        rawDb.query("SELECT wontDoAt, title FROM tasks").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(c.isNull(0))
            assertEquals("Tarefa Antiga", c.getString(1))
        }
        rawDb.query("SELECT pendingPermanentDelete, title FROM notes").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
            assertEquals("Nota na Lixeira", c.getString(1))
        }
        rawDb.query("SELECT name FROM sqlite_master WHERE type='index' AND name='index_notes_pendingPermanentDelete'").use { c ->
            assertTrue(c.moveToFirst())
        }

        rawDb.close()
        helper.close()
        appContext.deleteDatabase(dbName)
    }

    @Test
    fun `struck-out completed and wontDo tasks order most recently struck first and earliest last`() {
        runBlocking {
        val taskDao = db.taskDao()

        val pending = Task(
            title = "Pendente",
            priority = TaskPriority.MEDIA,
            isCompleted = false,
            isWontDo = false,
            createdAt = 100L
        )
        val oldestDone = Task(
            title = "Riscada 1 (Concluída)",
            priority = TaskPriority.BAIXA,
            isCompleted = true,
            completedAt = 1000L,
            createdAt = 500L
        )
        val middleWontDo = Task(
            title = "Riscada 2 (Não feita)",
            priority = TaskPriority.ALTA,
            isCompleted = false,
            isWontDo = true,
            wontDoAt = 2000L,
            createdAt = 200L
        )
        val latestDone = Task(
            title = "Riscada 3 (Concluída recente)",
            priority = TaskPriority.BAIXA,
            isCompleted = true,
            completedAt = 3000L,
            createdAt = 100L
        )

        assertFalse(pending.isStruckOut)
        assertTrue(middleWontDo.isStruckOut)
        assertEquals(2000L, middleWontDo.struckOutAt())

        // Verify Kotlin comparator directly
        val struckInUi = listOf(oldestDone, middleWontDo, latestDone).sortedWith(::compareStruckOutTasksDesc)
        assertEquals(
            listOf("Riscada 3 (Concluída recente)", "Riscada 2 (Não feita)", "Riscada 1 (Concluída)"),
            struckInUi.map { it.title }
        )

        // Verify Room SQL ordering too
        taskDao.insertTask(oldestDone)
        taskDao.insertTask(pending)
        taskDao.insertTask(middleWontDo)
        taskDao.insertTask(latestDone)

        val dbOrdered = taskDao.getAllTasks().first()
        assertEquals(
            listOf(
                "Pendente",
                "Riscada 3 (Concluída recente)",
                "Riscada 2 (Não feita)",
                "Riscada 1 (Concluída)"
            ),
            dbOrdered.map { it.title }
        )
        }
    }

    @Test
    fun `tasks widget sorts pending tasks by date ascending then priority and formats meta label`() {
        val baseCal = Calendar.getInstance().apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, Calendar.DECEMBER)
            set(Calendar.DAY_OF_MONTH, 9)
            set(Calendar.HOUR_OF_DAY, 10)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMillis = baseCal.timeInMillis

        fun dayOffsetMillis(daysOffset: Int, hour: Int = 9): Long {
            return (baseCal.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, daysOffset)
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, 0)
            }.timeInMillis
        }

        val completed = Task(
            id = 1L,
            title = "Já concluída",
            priority = TaskPriority.ALTA,
            isCompleted = true,
            dueDateText = "Hoje",
            dueDateTimestamp = dayOffsetMillis(0)
        )
        val wontDo = Task(
            id = 2L,
            title = "Não feita",
            priority = TaskPriority.ALTA,
            isWontDo = true,
            dueDateText = "Hoje",
            dueDateTimestamp = dayOffsetMillis(0)
        )
        val noDateHigh = Task(
            id = 3L,
            title = "Sem data Alta",
            priority = TaskPriority.ALTA,
            dueDateText = "Sem data"
        )
        val tomorrowHigh = Task(
            id = 4L,
            title = "Amanhã Alta",
            priority = TaskPriority.ALTA,
            dueDateText = "Amanhã",
            dueDateTimestamp = dayOffsetMillis(1, 8)
        )
        val todayLow = Task(
            id = 5L,
            title = "Hoje Baixa",
            priority = TaskPriority.BAIXA,
            dueDateText = "Hoje",
            dueDateTimestamp = dayOffsetMillis(0, 9)
        )
        val todayHigh = Task(
            id = 6L,
            title = "Hoje Alta",
            priority = TaskPriority.ALTA,
            dueDateText = "Hoje",
            dueDateTimestamp = dayOffsetMillis(0, 15)
        )
        val overdueLow = Task(
            id = 7L,
            title = "Atrasada Baixa",
            priority = TaskPriority.BAIXA,
            dueDateText = "Ontem",
            dueDateTimestamp = dayOffsetMillis(-1, 14)
        )

        val sorted = CitraTasksWidgetProvider.sortTasksForWidget(
            listOf(noDateHigh, tomorrowHigh, completed, todayLow, wontDo, overdueLow, todayHigh),
            nowMillis
        )

        assertEquals(
            listOf("Atrasada Baixa", "Hoje Alta", "Hoje Baixa", "Amanhã Alta", "Sem data Alta"),
            sorted.map { it.title }
        )

        assertTrue(CitraTasksWidgetProvider.formatTaskMetaLabel(overdueLow, nowMillis).startsWith("Atrasada"))
        assertEquals("Hoje 15:00 · 🔴 Alta", CitraTasksWidgetProvider.formatTaskMetaLabel(todayHigh, nowMillis))
        assertEquals("Amanhã 08:00 · 🔴 Alta", CitraTasksWidgetProvider.formatTaskMetaLabel(tomorrowHigh, nowMillis))
        assertEquals("Sem prazo · 🔴 Alta", CitraTasksWidgetProvider.formatTaskMetaLabel(noDateHigh, nowMillis))
    }

    @Test
    fun `empty trash hides notes immediately and purges safely in background across restarts`() {
        runBlocking {
        val noteDao = db.noteDao()
        val versionDao = db.noteVersionDao()

        val activeFile = File(appContext.filesDir, "citra_keep_media.jpg").apply { writeText("keep") }
        val orphanTrashFile = File(appContext.filesDir, "citra_delete_media.jpg").apply { writeText("trash") }

        val activeId = noteDao.insertNote(
            Note(
                uuid = "active-uuid",
                title = "Nota Ativa",
                content = "![img](${activeFile.absolutePath})",
                isDeleted = false,
                updatedAt = 1000L
            )
        )
        val trashedId1 = noteDao.insertNote(
            Note(
                uuid = "trash-uuid-1",
                title = "Nota Lixo 1",
                content = "![del](${orphanTrashFile.absolutePath})",
                isDeleted = true,
                deletedAt = 2000L,
                updatedAt = 2000L
            )
        )
        val trashedId2 = noteDao.insertNote(
            Note(
                uuid = "trash-uuid-2",
                title = "Nota Lixo 2",
                content = "Sem mídia",
                isDeleted = true,
                deletedAt = 2500L,
                updatedAt = 2500L
            )
        )
        versionDao.insertVersion(NoteVersion(noteId = activeId, versionNumber = 1, title = "Nota Ativa", content = "v1", authorName = "Citra"))
        versionDao.insertVersion(NoteVersion(noteId = trashedId1, versionNumber = 1, title = "Nota Lixo 1", content = "v1", authorName = "Citra"))
        versionDao.insertVersion(NoteVersion(noteId = trashedId2, versionNumber = 1, title = "Nota Lixo 2", content = "v1", authorName = "Citra"))

        // Step 1: Immediate soft-tombstone hides all trash notes instantaneously
        val markedCount = noteDao.markTrashPendingPermanentDelete()
        assertEquals(2, markedCount)
        assertTrue(noteDao.getTrashNotes().first().isEmpty())
        assertEquals(1, noteDao.getAllNotesSync().size)
        assertEquals(1, noteDao.getAllNotesIncludingDeletedSync().size)
        assertEquals(2, noteDao.countPendingPermanentDeleteNotesSync())

        // Even if the app was closed/killed here, pending records remain queued for EmptyTrashWorker
        val purgedCount = EmptyTrashWorker.executePurgePass(appContext, db)
        assertEquals(2, purgedCount)
        assertEquals(0, noteDao.countPendingPermanentDeleteNotesSync())

        // Active note + its version + its media survive intact; trashed versions & rows are purged
        assertEquals(1, versionDao.getVersionsForNoteSync(activeId).size)
        assertTrue(versionDao.getVersionsForNoteSync(trashedId1).isEmpty())
        assertTrue(versionDao.getVersionsForNoteSync(trashedId2).isEmpty())
        assertTrue(activeFile.exists())
        assertFalse(orphanTrashFile.exists())

        activeFile.delete()
        }
    }

    @Test
    fun `widgets resolve distinct colors for light and dark system themes`() {
        val lightConfig = Configuration(appContext.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_NO
        }
        val darkConfig = Configuration(appContext.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
        }

        val lightCtx = appContext.createConfigurationContext(lightConfig)
        val darkCtx = appContext.createConfigurationContext(darkConfig)

        val lightBg = ContextCompat.getColor(lightCtx, R.color.widget_bg)
        val darkBg = ContextCompat.getColor(darkCtx, R.color.widget_bg)
        val lightText = ContextCompat.getColor(lightCtx, R.color.widget_text_primary)
        val darkText = ContextCompat.getColor(darkCtx, R.color.widget_text_primary)

        assertNotEquals(lightBg, darkBg)
        assertNotEquals(lightText, darkText)
    }

    @Test
    fun `zoom pan amplitude boosts mouse dragging more than touch and scales with zoom`() {
        val raw = Offset(10f, -8f)
        val mouseAt2x = computeZoomPanDelta(raw, PointerType.Mouse, zoomScale = 2.0f)
        val touchAt2x = computeZoomPanDelta(raw, PointerType.Touch, zoomScale = 2.0f)
        val mouseAt3x = computeZoomPanDelta(raw, PointerType.Mouse, zoomScale = 3.0f)

        assertTrue(mouseAt2x.x > raw.x * 2f)
        assertTrue(mouseAt2x.x > touchAt2x.x)
        assertTrue(mouseAt3x.x > mouseAt2x.x)
    }
}
