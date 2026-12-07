package com.example

import com.example.data.backup.BackupManager
import com.example.data.model.FinanceEntry
import com.example.data.model.FinanceEntryType
import com.example.data.model.FinanceExchangeRate
import com.example.data.model.FinanceWallet
import com.example.data.model.FinanceWalletType
import com.example.data.model.computeWalletBalanceMinor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FinanceGoalWalletsTest {

    @Test
    fun `FinanceWallet defaults and goal wallet fields work properly`() {
        val regular = FinanceWallet(name = "Principal")
        assertFalse(regular.isGoalWallet)
        assertEquals(0L, regular.goalTargetMinor)
        assertTrue(regular.showOnSummaryScreen)

        val goal = FinanceWallet(
            name = "Reserva Viagem",
            type = FinanceWalletType.BANK.id,
            currencyCode = "AOA",
            initialBalanceMinor = 25_000L,
            isGoalWallet = true,
            goalTargetMinor = 100_000L,
            showOnSummaryScreen = false
        )
        assertTrue(goal.isGoalWallet)
        assertEquals(100_000L, goal.goalTargetMinor)
        assertFalse(goal.showOnSummaryScreen)
    }

    @Test
    fun `computeWalletBalanceMinor aggregates real entries and ignores planned entries`() {
        val wallet = FinanceWallet(
            name = "Reserva Casa",
            currencyCode = "AOA",
            initialBalanceMinor = 10_000L,
            isGoalWallet = true,
            goalTargetMinor = 50_000L
        )
        val entries = listOf(
            FinanceEntry(
                type = FinanceEntryType.INCOME.id,
                name = "Depósito",
                categoryId = "def_inc_salary",
                walletName = "Reserva Casa",
                currencyCode = "AOA",
                totalAmountMinor = 20_000L
            ),
            FinanceEntry(
                type = FinanceEntryType.EXPENSE.id,
                name = "Retirada",
                categoryId = "def_exp_home",
                walletName = "reserva casa",
                currencyCode = "AOA",
                totalAmountMinor = 5_000L
            ),
            FinanceEntry(
                type = FinanceEntryType.INCOME.id,
                name = "Transferência de Principal",
                categoryId = "transfer_in",
                walletName = "Reserva Casa",
                currencyCode = "AOA",
                totalAmountMinor = 8_000L
            ),
            FinanceEntry(
                type = FinanceEntryType.EXPENSE.id,
                name = "Planeado",
                categoryId = "def_exp_home",
                walletName = "Reserva Casa",
                currencyCode = "AOA",
                totalAmountMinor = 99_000L,
                isPlanned = true
            ),
            FinanceEntry(
                type = FinanceEntryType.INCOME.id,
                name = "Outra carteira",
                categoryId = "def_inc_salary",
                walletName = "Principal",
                currencyCode = "AOA",
                totalAmountMinor = 50_000L
            )
        )

        val balance = computeWalletBalanceMinor(wallet, entries)
        // 10_000 + 20_000 - 5_000 + 8_000 = 33_000
        assertEquals(33_000L, balance)
    }

    @Test
    fun `computeWalletBalanceMinor converts foreign currency entries using exchange rates`() {
        val wallet = FinanceWallet(
            name = "Viagem Europa",
            currencyCode = "EUR",
            initialBalanceMinor = 10_000L, // 100.00 EUR
            isGoalWallet = true,
            goalTargetMinor = 100_000L
        )
        val rates = listOf(
            FinanceExchangeRate(
                fromCurrency = "USD",
                toCurrency = "EUR",
                rate = 0.90
            )
        )
        val entries = listOf(
            FinanceEntry(
                type = FinanceEntryType.INCOME.id,
                name = "Depósito USD",
                categoryId = "def_inc_other",
                walletName = "Viagem Europa",
                currencyCode = "USD",
                totalAmountMinor = 10_000L // 100.00 USD -> 90.00 EUR (9_000)
            )
        )

        val balance = computeWalletBalanceMinor(wallet, entries, rates)
        assertEquals(19_000L, balance)
    }

    @Test
    fun `BackupManager serializes and parses goal wallet attributes`() {
        val goalWallet = FinanceWallet(
            id = "gw-1",
            name = "Fundo de Emergência",
            type = FinanceWalletType.BANK.id,
            currencyCode = "EUR",
            initialBalanceMinor = 150_000L,
            colorHex = 0xFF2E7D32,
            isDefault = false,
            isGoalWallet = true,
            goalTargetMinor = 500_000L,
            showOnSummaryScreen = false
        )

        val json = BackupManager.createBackupJson(
            tasks = emptyList(),
            habits = emptyList(),
            focusSessions = emptyList(),
            categories = emptyList(),
            achievements = emptyList(),
            notes = emptyList(),
            financeWallets = listOf(goalWallet)
        )
        val parsed = BackupManager.parseBackupJson(json)
        assertEquals(1, parsed.financeWallets.size)
        val restored = parsed.financeWallets.first()
        assertEquals("gw-1", restored.id)
        assertEquals("Fundo de Emergência", restored.name)
        assertTrue(restored.isGoalWallet)
        assertEquals(500_000L, restored.goalTargetMinor)
        assertFalse(restored.showOnSummaryScreen)
    }
}
