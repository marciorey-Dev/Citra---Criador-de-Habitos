package com.example

import com.example.calendar.CalendarContractSyncEngine
import com.example.data.model.FinanceBudget
import com.example.data.model.FinanceCategoryIcons
import com.example.data.model.FinanceEntry
import com.example.data.model.FinanceEntryType
import com.example.data.model.Habit
import com.example.data.model.Task
import com.example.data.model.datePickerUtcMillisToLocalMillis
import com.example.data.model.formatMinorUnitsForInput
import com.example.data.model.isSameLocalDayMillis
import com.example.data.model.localMillisToDatePickerUtcMillis
import com.example.data.model.parseDecimalToMinorUnits
import com.example.data.model.resolveAnchoredEntryDateMillis
import com.example.notifications.NextAlarmScheduler
import com.example.ui.screens.organization.notes.ImageBlock
import com.example.ui.screens.organization.notes.ObsidianMarkdownEngine
import com.example.ui.screens.organization.notes.SmoothMarkdownConverter
import com.example.ui.screens.organization.notes.TextBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class CitraLatestFeaturesTest {

    @Test
    fun `bare image markdown without parentheses parses as ImageBlock in SmoothMarkdownConverter and ObsidianMarkdownEngine`() {
        val mdStandalone = """
            ![nome aqui]https://example.com/foto.png
            ![local foto]notes_media/a.jpg
        """.trimIndent()

        val blocks = SmoothMarkdownConverter.markdownToBlocks(mdStandalone)
        val images = blocks.filterIsInstance<ImageBlock>()
        assertEquals(2, images.size)
        assertEquals("nome aqui", images[0].alt)
        assertEquals("https://example.com/foto.png", images[0].url)
        assertEquals("local foto", images[1].alt)
        assertEquals("notes_media/a.jpg", images[1].url)

        val inlineMd = "Texto antes ![capa]https://cdn.example.com/capa.webp texto depois"
        val inlineBlocks = SmoothMarkdownConverter.markdownToBlocks(inlineMd)
        assertTrue(inlineBlocks.any { it is ImageBlock && it.alt == "capa" && it.url == "https://cdn.example.com/capa.webp" })
        assertTrue(inlineBlocks.any { it is TextBlock && it.text.contains("Texto antes") })

        val tokens = ObsidianMarkdownEngine.parseMediaTokens(mdStandalone)
        assertEquals(2, tokens.size)
        assertFalse(tokens[0].isAudio)
        assertEquals("nome aqui", tokens[0].titleOrAlt)
        assertEquals("https://example.com/foto.png", tokens[0].url)
        assertEquals("notes_media/a.jpg", tokens[1].url)
    }

    @Test
    fun `finance category icons and colors are tripled cleanly without duplicates`() {
        assertEquals(54, FinanceCategoryIcons.availableIcons.size)
        assertEquals(54, FinanceCategoryIcons.availableIcons.map { it.first }.distinct().size)
        assertEquals(30, FinanceCategoryIcons.availableColors.size)
        assertEquals(30, FinanceCategoryIcons.availableColors.distinct().size)
    }

    @Test
    fun `wallet transfers are identified accurately and separate from regular entries`() {
        val outTransfer = FinanceEntry(
            type = FinanceEntryType.EXPENSE.id,
            name = "Transferência",
            categoryId = "transfer_out",
            totalAmountMinor = 5000L
        )
        val inTransfer = FinanceEntry(
            type = FinanceEntryType.INCOME.id,
            name = "Transferência",
            categoryId = "transfer_in",
            totalAmountMinor = 5000L
        )
        val regularExpense = FinanceEntry(
            type = FinanceEntryType.EXPENSE.id,
            name = "Supermercado",
            categoryId = "def_exp_food",
            totalAmountMinor = 5000L
        )

        assertTrue(outTransfer.isWalletTransfer())
        assertTrue(inTransfer.isWalletTransfer())
        assertFalse(regularExpense.isWalletTransfer())
    }

    @Test
    fun `parseDecimalToMinorUnits and formatMinorUnitsForInput handle integers decimals and thousand separators`() {
        assertEquals(150000L, parseDecimalToMinorUnits("1500"))
        assertEquals(150050L, parseDecimalToMinorUnits("1.500,50"))
        assertEquals(250075L, parseDecimalToMinorUnits("2500.75"))
        assertEquals(123456L, parseDecimalToMinorUnits("1,234.56"))

        assertEquals("1500", formatMinorUnitsForInput(150000L))
        assertEquals("1500,50", formatMinorUnitsForInput(150050L))
        assertEquals("2500,75", formatMinorUnitsForInput(250075L))
    }

    @Test
    fun `datePicker UTC conversion preserves exact calendar year month and day without off-by-one shift`() {
        val localCal = Calendar.getInstance().apply {
            set(2026, Calendar.MAY, 15, 0, 5, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val utcMillis = localMillisToDatePickerUtcMillis(localCal.timeInMillis)
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMillis }
        assertEquals(2026, utcCal.get(Calendar.YEAR))
        assertEquals(Calendar.MAY, utcCal.get(Calendar.MONTH))
        assertEquals(15, utcCal.get(Calendar.DAY_OF_MONTH))

        val roundTrippedLocal = datePickerUtcMillisToLocalMillis(utcMillis, localCal.timeInMillis)
        val resultCal = Calendar.getInstance().apply { timeInMillis = roundTrippedLocal }
        assertEquals(2026, resultCal.get(Calendar.YEAR))
        assertEquals(Calendar.MAY, resultCal.get(Calendar.MONTH))
        assertEquals(15, resultCal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun `resolveAnchoredEntryDateMillis anchors to navigated past month day or returns exact nowMillis for today`() {
        val nowCal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 10, 14, 30, 15)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMillis = nowCal.timeInMillis

        // Same day returns exact nowMillis
        val sameDayAnchor = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 10, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals(nowMillis, resolveAnchoredEntryDateMillis(sameDayAnchor, nowMillis))
        assertTrue(isSameLocalDayMillis(sameDayAnchor, nowMillis))

        // Past month anchor preserves that day (e.g. Nov 10) with current time of day
        val pastMonthAnchor = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 10, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val resolvedPast = resolveAnchoredEntryDateMillis(pastMonthAnchor, nowMillis)
        val resolvedCal = Calendar.getInstance().apply { timeInMillis = resolvedPast }
        assertEquals(2026, resolvedCal.get(Calendar.YEAR))
        assertEquals(Calendar.NOVEMBER, resolvedCal.get(Calendar.MONTH))
        assertEquals(10, resolvedCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(14, resolvedCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, resolvedCal.get(Calendar.MINUTE))
    }

    @Test
    fun `FinanceBudget supports custom name and wallet link fields`() {
        val budget = FinanceBudget(
            categoryId = "def_exp_food",
            name = "Compras do mês",
            walletName = "Carteira Principal",
            limitMinor = 50000L,
            currencyCode = "AOA"
        )
        assertEquals("Compras do mês", budget.name)
        assertEquals("Carteira Principal", budget.walletName)
        assertEquals(50000L, budget.limitMinor)
    }

    @Test
    fun `CalendarContractSyncEngine builds exact and advance reminder minutes for active tasks and clears for completed tasks`() {
        val pendingWithAdvance = Task(
            id = 1L,
            title = "Reunião",
            dueDateTimestamp = 1_800_000_000_000L,
            reminderMinutesBefore = 15,
            isCompleted = false
        )
        assertEquals(listOf(0, 15), CalendarContractSyncEngine.buildReminderMinutesForTask(pendingWithAdvance))

        val pendingExactOnly = pendingWithAdvance.copy(reminderMinutesBefore = 0)
        assertEquals(listOf(0), CalendarContractSyncEngine.buildReminderMinutesForTask(pendingExactOnly))

        val completed = pendingWithAdvance.copy(isCompleted = true)
        assertEquals(emptyList<Int>(), CalendarContractSyncEngine.buildReminderMinutesForTask(completed))

        val wontDo = pendingWithAdvance.copy(isWontDo = true)
        assertEquals(emptyList<Int>(), CalendarContractSyncEngine.buildReminderMinutesForTask(wontDo))
    }

    @Test
    fun `NextAlarmScheduler pre-arms multiple independent task and habit alarm candidates in chronological order`() {
        val now = 1_800_000_000_000L
        val tasks = (1L..5L).map { idx ->
            Task(
                id = idx,
                title = "Tarefa $idx",
                dueDateTimestamp = now + (idx * 3_600_000L),
                reminderMinutesBefore = 10
            )
        }
        val taskCandidates = NextAlarmScheduler.findUpcomingTaskCandidates(
            tasks = tasks,
            snoozes = emptyList(),
            defaultTaskSound = "sound_analog_warm_2",
            nowMs = now,
            limit = NextAlarmScheduler.MAX_PRE_ARMED_SLOTS
        )
        assertEquals(NextAlarmScheduler.MAX_PRE_ARMED_SLOTS, taskCandidates.size)
        assertTrue(taskCandidates.zipWithNext().all { (a, b) -> a.triggerTime <= b.triggerTime })

        val habits = listOf(
            Habit(
                id = 10L,
                title = "Meditar",
                reminderTime = "08:00",
                reminderLeadMinutes = 10,
                frequencyDays = "ALL"
            ),
            Habit(
                id = 11L,
                title = "Ler",
                reminderTime = "20:00",
                reminderLeadMinutes = 15,
                frequencyDays = "ALL"
            )
        )
        val habitCandidates = NextAlarmScheduler.findUpcomingHabitCandidates(
            habits = habits,
            snoozes = emptyList(),
            defaultHabitSound = "sound_analog_warm_4",
            notifyMissedHabits = true,
            nowMs = now,
            limit = NextAlarmScheduler.MAX_PRE_ARMED_SLOTS
        )
        assertTrue("Expected multiple pre-armed habit slots, got ${habitCandidates.size}", habitCandidates.size >= 4)
        assertTrue(habitCandidates.zipWithNext().all { (a, b) -> a.triggerTime <= b.triggerTime })
    }
}
