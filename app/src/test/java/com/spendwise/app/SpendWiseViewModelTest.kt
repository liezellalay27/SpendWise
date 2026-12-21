package com.spendwise.app

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SpendWiseViewModelTest {
    @Test
    fun incomeWithAutomaticSavingsIsDeductedOnceAndMatchesBackendSnapshot() {
        val incomeCents = 1_000_000L
        val balances = SpendWiseCalculations.addIncome(
            incomeCents = 0,
            emergencyFundCents = 0,
            amountCents = incomeCents,
            allocationPercent = 10
        )
        val backendIncomeCents = SupabaseSnapshotCalculations.incomeCents(
            listOf(
                SupabaseIncome(
                    id = "income-1",
                    source = "Added income",
                    amountCents = balances.incomeCents,
                    emergencyAllocationCents = balances.emergencyFundCents,
                    occurredAt = "2026-12-15T00:00:00Z"
                )
            )
        )
        val backendEmergencyFundCents = SupabaseSnapshotCalculations.emergencyFundCents(
            fundTransactions = emptyList(),
            income = listOf(
                SupabaseIncome(
                    id = "income-1",
                    source = "Added income",
                    amountCents = balances.incomeCents,
                    emergencyAllocationCents = balances.emergencyFundCents,
                    occurredAt = "2026-12-15T00:00:00Z"
                )
            )
        )

        assertEquals(incomeCents, balances.incomeCents)
        assertEquals(100_000L, balances.emergencyFundCents)
        assertEquals(incomeCents, backendIncomeCents)
        assertEquals(100_000L, backendEmergencyFundCents)
        assertEquals(
            900_000L,
            SpendWiseCalculations.remainingBalance(
                budgetCents = 0,
                extraBudgetCents = 0,
                incomeCents = backendIncomeCents,
                spentCents = 0,
                emergencyFundCents = backendEmergencyFundCents
            )
        )
    }

    @Test
    fun defaultCycleContainsExactlyThirtyInclusiveDays() {
        val startDate = LocalDate.of(2026, 12, 15)
        val cycle = BudgetCycle(startDate = startDate)

        assertEquals(startDate.plusDays(29), cycle.endDate)
        assertEquals(
            30L,
            SpendWiseCalculations.daysRemaining(startDate, cycle.startDate, cycle.endDate)
        )
    }

    @Test
    fun cycleTodayUsesManilaDateRatherThanUtcDate() {
        val instant = Instant.parse("2026-12-14T16:30:00Z")

        assertEquals(LocalDate.of(2026, 12, 15), SpendWiseDatePolicy.dateAt(instant))
    }

    @Test
    fun datePickerUsesUtcMidnightWithoutChangingTheSelectedCalendarDate() {
        val date = LocalDate.of(2026, 12, 15)
        val millis = SpendWiseDatePolicy.datePickerMillis(date)

        assertEquals(date, SpendWiseDatePolicy.dateFromPickerMillis(millis))
        assertEquals(Instant.parse("2026-12-15T00:00:00Z"), Instant.ofEpochMilli(millis))
    }

    @Test
    fun oneDayCycleIsValidAndHasOneDayRemaining() {
        val date = LocalDate.of(2026, 12, 15)

        assertEquals(1L, SpendWiseCalculations.daysRemaining(date, date, date))
    }

    @Test
    fun cycleThatHasNotStartedHasNoDailyAllowance() {
        val today = LocalDate.of(2026, 12, 15)
        val startDate = today.plusDays(2)
        val endDate = startDate.plusDays(29)
        val daysRemaining = SpendWiseCalculations.daysRemaining(today, startDate, endDate)

        assertEquals(0L, daysRemaining)
        assertEquals(0L, SpendWiseCalculations.safeToSpendToday(3_000_000, daysRemaining))
    }

    @Test
    fun cycleEndingTodayHasOneDayRemaining() {
        val today = LocalDate.of(2026, 12, 15)

        assertEquals(1L, SpendWiseCalculations.daysRemaining(today, today.minusDays(29), today))
        assertEquals(3_000_000L, SpendWiseCalculations.safeToSpendToday(3_000_000, 1))
    }

    @Test
    fun expiredCycleHasNoDailyAllowance() {
        val today = LocalDate.of(2026, 12, 15)
        val endDate = today.minusDays(1)
        val daysRemaining = SpendWiseCalculations.daysRemaining(today, endDate.minusDays(29), endDate)

        assertEquals(0L, daysRemaining)
        assertEquals(0L, SpendWiseCalculations.safeToSpendToday(3_000_000, daysRemaining))
    }

    @Test
    fun lowBalanceWarningTriggersOnlyBelowFiveThousandPesos() {
        val thresholdCents = 500_000L

        assertTrue(SpendWiseCalculations.isLowBalance(thresholdCents - 1, thresholdCents))
        assertFalse(SpendWiseCalculations.isLowBalance(thresholdCents, thresholdCents))
        assertFalse(SpendWiseCalculations.isLowBalance(thresholdCents + 1, thresholdCents))
    }

    @Test
    fun incomeAllocationIsOverflowSafeAndRejectsInvalidInputs() {
        assertEquals(
            Long.MAX_VALUE,
            SpendWiseCalculations.allocateIncome(Long.MAX_VALUE, 100).emergencyAllocationCents
        )
        assertThrows(IllegalArgumentException::class.java) {
            SpendWiseCalculations.allocateIncome(100, 101)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SpendWiseCalculations.allocateIncome(0, 10)
        }
    }

    @Test
    fun monetaryAggregationsFailInsteadOfWrappingOnLongOverflow() {
        assertThrows(ArithmeticException::class.java) {
            SpendWiseCalculations.checkedSum(listOf(Long.MAX_VALUE, 1))
        }
        assertThrows(ArithmeticException::class.java) {
            SpendWiseCalculations.remainingBalance(
                budgetCents = Long.MAX_VALUE,
                extraBudgetCents = 1,
                incomeCents = 0,
                spentCents = 0,
                emergencyFundCents = 0
            )
        }
        assertThrows(ArithmeticException::class.java) {
            SupabaseSnapshotCalculations.incomeCents(
                listOf(
                    SupabaseIncome("1", "source", Long.MAX_VALUE, 0, "2026-12-15T00:00:00Z"),
                    SupabaseIncome("2", "source", 1, 0, "2026-12-15T00:00:00Z")
                )
            )
        }
    }

    @Test
    fun activityHistoryMappingIncludesAllTransactionKindsAndOrdersNewestFirst() {
        val history = SupabaseActivityHistory.from(
            expenses = listOf(SupabaseExpense("expense-1", "Lunch", 250, "2026-12-15T01:00:00Z")),
            income = listOf(
                SupabaseIncome("income-1", "Salary", 10_000, 1_000, "2026-12-15T02:00:00Z")
            ),
            extras = listOf(SupabaseExtraBudget("extra-1", "Trip", 5_000, "2026-12-15T03:00:00Z")),
            fundTransactions = listOf(
                SupabaseFundTransaction("fund-1", "CONTRIBUTION", 700, "Manual savings", "2026-12-15T04:00:00Z"),
                SupabaseFundTransaction("fund-2", "WITHDRAWAL", 200, "Emergency withdrawal", "2026-12-15T05:00:00Z")
            )
        )

        assertEquals(6, history.size)
        assertEquals("Emergency withdrawal", history.first().label)
        assertEquals(200L, history.first().amount)
        assertEquals("fund-2", history.first().recordId)
        assertEquals("Emergency fund allocation", history[4].label)
        assertEquals(-1_000L, history[4].amount)
        assertEquals("income-1", history[4].recordId)
        assertTrue(history[4].isAutomaticAllocation)
        assertEquals(10, history[4].allocationPercent)
        assertEquals("Lunch", history.last().label)
        assertEquals(-250L, history.last().amount)
    }

    @Test
    fun activityHistoryPersistenceRoundTripsTheCompleteList() {
        val original = (1..25).map { index ->
            ActivityItem("Transaction $index", index * 100L, index.toLong())
        }

        assertEquals(original, ActivityHistoryPersistence.decode(ActivityHistoryPersistence.encode(original)))
    }

    @Test
    fun emergencyFundMilestonesUseDefaultsAndPersistAsIntegerCents() {
        assertEquals(listOf(1_000_000L, 2_000_000L), EmergencyFundMilestones.decode(null))
        val customMilestones = listOf(5_000_000L, 750_000L, 1_250_050L)
        val serialized = EmergencyFundMilestones.encode(customMilestones)

        assertEquals("750000,1250050,5000000", serialized)
        assertEquals(
            listOf(750_000L, 1_250_050L, 5_000_000L),
            EmergencyFundMilestones.decode(serialized)
        )
    }

    @Test
    fun emergencyFundMilestonesRejectInvalidOrDuplicateAmounts() {
        assertEquals(
            "Milestones must be greater than zero.",
            EmergencyFundMilestones.validationError(listOf(0L))
        )
        assertEquals(
            "Each milestone amount must be unique.",
            EmergencyFundMilestones.validationError(listOf(1_000L, 1_000L))
        )
        assertEquals(
            "You can have up to ${EmergencyFundMilestones.MAX_MILESTONES} milestones.",
            EmergencyFundMilestones.validationError(
                (1..EmergencyFundMilestones.MAX_MILESTONES + 1).map { it.toLong() }
            )
        )
    }

    @Test
    fun milestoneProgressIsBoundedAndOverflowSafe() {
        assertEquals(0, EmergencyFundMilestones.progressPercent(0, 100))
        assertEquals(50, EmergencyFundMilestones.progressPercent(50, 100))
        assertEquals(100, EmergencyFundMilestones.progressPercent(150, 100))
        assertEquals(100, EmergencyFundMilestones.progressPercent(Long.MAX_VALUE, 1))
        assertEquals(0, EmergencyFundMilestones.progressPercent(-1, 100))
        assertThrows(IllegalArgumentException::class.java) {
            EmergencyFundMilestones.progressPercent(10, 0)
        }
    }

    @Test
    fun editingAndDeletingExpenseRecalculatesSpentAndRemainingBalance() {
        val editedSpent = ActivityMutationCalculations.editExpense(
            spentCents = 50_000,
            oldAmountCents = 10_000,
            newAmountCents = 25_000
        )
        assertEquals(65_000L, editedSpent)
        assertEquals(
            35_000L,
            SpendWiseCalculations.remainingBalance(100_000, 0, 0, editedSpent, 0)
        )

        val deletedSpent = ActivityMutationCalculations.deleteExpense(editedSpent, 25_000)
        assertEquals(40_000L, deletedSpent)
        assertEquals(
            60_000L,
            SpendWiseCalculations.remainingBalance(100_000, 0, 0, deletedSpent, 0)
        )
    }

    @Test
    fun editingAndDeletingExtraBudgetRecalculatesAvailableFunds() {
        val editedTotal = ActivityMutationCalculations.editExtraBudgetTotal(
            totalCents = 500_000,
            oldAmountCents = 200_000,
            newAmountCents = 350_000
        )
        assertEquals(650_000L, editedTotal)
        assertEquals(
            1_650_000L,
            SpendWiseCalculations.remainingBalance(1_000_000, editedTotal, 0, 0, 0)
        )
        val deletedTotal = ActivityMutationCalculations.deleteExtraBudgetTotal(editedTotal, 350_000)
        assertEquals(300_000L, deletedTotal)
        assertEquals(
            1_300_000L,
            SpendWiseCalculations.remainingBalance(1_000_000, deletedTotal, 0, 0, 0)
        )
    }

    @Test
    fun editingAndDeletingIncomeRecalculatesItsAutomaticSavingsAllocationOnce() {
        val updated = ActivityMutationCalculations.editIncome(
            incomeCents = 100_000,
            emergencyFundCents = 10_000,
            oldIncomeCents = 100_000,
            oldAllocationCents = 10_000,
            newIncomeCents = 200_000,
            allocationPercent = 20
        )
        assertEquals(200_000L, updated.incomeCents)
        assertEquals(40_000L, updated.emergencyFundCents)
        assertEquals(
            160_000L,
            SpendWiseCalculations.remainingBalance(
                budgetCents = 0,
                extraBudgetCents = 0,
                incomeCents = updated.incomeCents,
                spentCents = 0,
                emergencyFundCents = updated.emergencyFundCents
            )
        )

        val deleted = ActivityMutationCalculations.deleteIncome(
            updated.incomeCents,
            updated.emergencyFundCents,
            amountCents = 200_000,
            allocationCents = 40_000
        )
        assertEquals(0L, deleted.incomeCents)
        assertEquals(0L, deleted.emergencyFundCents)
    }

    @Test
    fun editingAndDeletingEmergencyFundTransactionsPreservesContributionAndWithdrawalDirection() {
        val editedContribution = ActivityMutationCalculations.editFundTransaction(
            emergencyFundCents = 100_000,
            oldActivityAmountCents = -20_000,
            newAmountCents = 30_000
        )
        assertEquals(110_000L, editedContribution)
        assertEquals(
            80_000L,
            ActivityMutationCalculations.deleteFundTransaction(editedContribution, -30_000)
        )

        val editedWithdrawal = ActivityMutationCalculations.editFundTransaction(
            emergencyFundCents = 100_000,
            oldActivityAmountCents = 20_000,
            newAmountCents = 30_000
        )
        assertEquals(90_000L, editedWithdrawal)
        assertEquals(
            120_000L,
            ActivityMutationCalculations.deleteFundTransaction(editedWithdrawal, 30_000)
        )
    }

    @Test
    fun extraBudgetPersistenceRetainsBackendIdentityAndReadsLegacyValues() {
        val budgets = listOf(ExtraBudget("Trip", 500_000, "extra-id"))

        assertEquals(budgets, ExtraBudgetPersistence.decode(ExtraBudgetPersistence.encode(budgets)))
        assertEquals(listOf(ExtraBudget("Old trip", 250_000)), ExtraBudgetPersistence.decode("Old trip::250000"))
    }
}
