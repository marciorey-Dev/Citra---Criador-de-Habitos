package com.example

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesManager
import com.example.data.local.SavedTimerSnapshot
import com.example.notifications.AppForegroundTracker
import com.example.notifications.DirectBootAlarmStore
import com.example.notifications.NotificationHelper
import com.example.notifications.TimerCompletionCoordinator
import com.example.ui.MainViewModel
import com.example.ui.screens.organization.notes.MathBlock
import com.example.ui.screens.organization.notes.NotePreviewBlockKind
import com.example.ui.screens.organization.notes.NotePreviewParser
import com.example.ui.screens.organization.notes.SmoothMarkdownConverter
import com.example.ui.screens.timer.TimerScreen
import com.example.util.LatexFormulaRenderer
import com.example.util.LocalCitraLiteMode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CitraUserFixesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var prefs: PreferencesManager
    private val viewModelStore = androidx.lifecycle.ViewModelStore()

    private fun createTrackedViewModel(): MainViewModel {
        val vm = MainViewModel(app)
        val key = "vm_${System.nanoTime()}"
        val provider = androidx.lifecycle.ViewModelProvider(
            viewModelStore,
            object : androidx.lifecycle.ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = vm as T
            }
        )
        return provider[key, MainViewModel::class.java]
    }

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        db = AppDatabase.getInstance(app)
        app.getSharedPreferences("citra_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        DirectBootAlarmStore.clearAll(app)
        AppForegroundTracker.resetForTest()
        runBlocking {
            db.focusSessionDao().deleteAllSessions()
        }
        prefs = PreferencesManager(app)
        prefs.clearCitraTimerBalls()
        prefs.clearPendingTimerCelebration()
        prefs.reloadReactiveTimerState()
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        composeTestRule.mainClock.autoAdvance = true
        com.example.util.SoundEffectsManager.stopAlarmAudio()
        AppForegroundTracker.resetForTest()
        app.getSharedPreferences("citra_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        DirectBootAlarmStore.clearAll(app)
        prefs.clearCitraTimerBalls()
        prefs.clearPendingTimerCelebration()
        prefs.reloadReactiveTimerState()
    }

    @Test
    fun `latex array binary addition formula parses as single block and renders cleanly`() {
        val formula = """
            \begin{array}{r}
            \;\;^{111}\\
            \;\;1011\\
            +\;0110\\
            \hline
            10001
            \end{array}
        """.trimIndent()

        // 1. Plain-text rendering strips LaTeX boilerplate and keeps all numbers & horizontal bar
        val rendered = LatexFormulaRenderer.renderFormulaToText(formula)
        assertFalse(rendered.contains("begin"))
        assertFalse(rendered.contains("array"))
        assertFalse(rendered.contains("hline"))
        assertFalse(rendered.contains("end"))
        assertTrue(rendered.contains("1011"))
        assertTrue(rendered.contains("0110"))
        assertTrue(rendered.contains("10001"))
        assertTrue(rendered.contains("───"))

        // 2. Bare multi-line markdown parses as a single MathBlock
        val bareBlocks = SmoothMarkdownConverter.markdownToBlocks(formula)
        assertEquals(1, bareBlocks.size)
        assertTrue(bareBlocks[0] is MathBlock)

        // 3. $$...$$ wrapped multi-line markdown preserves newlines inside MathBlock
        val wrappedBlocks = SmoothMarkdownConverter.markdownToBlocks("$$\n$formula\n$$")
        assertEquals(1, wrappedBlocks.size)
        assertTrue(wrappedBlocks[0] is MathBlock)
        assertTrue((wrappedBlocks[0] as MathBlock).formula.contains("\n"))

        // 4. NotePreviewParser parses bare multi-line \begin{array} as one MATH element
        val previewElements = NotePreviewParser.parseElements(formula)
        assertEquals(1, previewElements.size)
        assertEquals(NotePreviewBlockKind.MATH, previewElements[0].kind)
        assertTrue(previewElements[0].text.contains("10001"))

        // 5. Compose LatexFormulaBlockView renders row cells cleanly
        composeTestRule.setContent {
            MaterialTheme {
                LatexFormulaRenderer.LatexFormulaBlockView(
                    formula = formula,
                    textColor = androidx.compose.ui.graphics.Color.Black
                )
            }
        }
        composeTestRule.onNodeWithText("1011", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("10001", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("begin", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("hline", substring = true).assertDoesNotExist()
    }

    @Test
    fun `citra mascots remain visible during break countdown even in lite mode or empty balls json`() {
        val futureEnd = System.currentTimeMillis() + 300_000L
        prefs.saveTimerSnapshot(
            SavedTimerSnapshot(
                focusMinutes = 25,
                breakMinutes = 5,
                totalCycles = 2,
                currentCycle = 1,
                remainingSeconds = 290,
                phaseName = "BREAK",
                isRunning = true,
                isPaused = false,
                selectedCategory = "Foco",
                lastTimestamp = System.currentTimeMillis(),
                targetEndTimeMillis = futureEnd,
                isStopwatchMode = false,
                sessionToken = "break-mascot-test"
            )
        )
        prefs.clearCitraTimerBalls()

        val vm = createTrackedViewModel()
        composeTestRule.mainClock.autoAdvance = false

        composeTestRule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalCitraLiteMode provides true) {
                    TimerScreen(
                        viewModel = vm,
                        onNavigateToTasks = {}
                    )
                }
            }
        }

        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.onNodeWithTag("citra_physics_overlay").assertIsDisplayed()
        composeTestRule.onNodeWithTag("citra_physics_canvas").assertIsDisplayed()
    }

    @Test
    fun `foreground focus session completion posts session completed notification`() = runBlocking {
        AppForegroundTracker.onActivityStarted()
        val now = System.currentTimeMillis()
        val targetEnd = now - 2_000L
        prefs.saveTimerSnapshot(
            SavedTimerSnapshot(
                focusMinutes = 25,
                breakMinutes = 5,
                totalCycles = 2,
                currentCycle = 1,
                remainingSeconds = 0,
                phaseName = "FOCUS",
                isRunning = true,
                isPaused = false,
                selectedCategory = "Estudos",
                lastTimestamp = targetEnd,
                targetEndTimeMillis = targetEnd,
                isStopwatchMode = false,
                sessionToken = "fg-notify-token"
            )
        )

        val claimed = TimerCompletionCoordinator.completeExpiredTimerIfNeeded(
            context = app,
            triggerSource = "TestForegroundNotification",
            forceNow = true
        )
        assertTrue(claimed)

        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val posted = Shadows.shadowOf(nm).getNotification(NotificationHelper.TIMER_ALERT_NOTIFICATION_ID)
        assertNotNull("Session completed notification must be posted even while app is open", posted)
        val title = posted.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
        assertTrue("Notification title should indicate completed session, was: $title", title.contains("Concluída"))

        val silentChannelId = NotificationHelper.getOrCreateSilentChannel(app)
        val silentChannel = nm.getNotificationChannel(silentChannelId)
        assertNotNull(silentChannel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, silentChannel.importance)
    }
}
