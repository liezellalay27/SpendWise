package com.spendwise.app

import android.app.Application
import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonParseException
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class BudgetCycle(
    val budget: Long = 30_000_00,
    val lowBalanceThreshold: Long = 5_000_00,
    val startDate: LocalDate = SpendWiseDatePolicy.today(),
    val endDate: LocalDate = startDate.plusDays(SpendWiseCalculations.DEFAULT_CYCLE_LENGTH_DAYS - 1)
)

data class ActivityItem(
    val label: String,
    val amount: Long,
    val timestampMillis: Long = System.currentTimeMillis(),
    val kind: ActivityType? = null,
    val recordId: String? = null,
    val allocationPercent: Int? = null,
    val allocationCents: Long = 0,
    val isAutomaticAllocation: Boolean = false,
    val cycleId: String? = null
)

enum class ActivityType {
    EXPENSE,
    INCOME,
    EXTRA_BUDGET,
    EMERGENCY_FUND
}
data class ExtraBudget(val name: String, val amount: Long, val id: String? = null)
internal data class IncomeAllocation(val incomeCents: Long, val emergencyAllocationCents: Long)
internal data class IncomeBalances(val incomeCents: Long, val emergencyFundCents: Long)

internal object ActivityHistoryPersistence {
    private val gson = Gson()

    fun encode(history: List<ActivityItem>): String = gson.toJson(history)

    fun decode(serialized: String): List<ActivityItem> =
        gson.fromJson(serialized, Array<ActivityItem>::class.java)?.toList().orEmpty()
}

internal object ExtraBudgetPersistence {
    private val gson = Gson()

    fun encode(budgets: List<ExtraBudget>): String = gson.toJson(budgets)

    fun decode(serialized: String?): List<ExtraBudget> {
        if (serialized.isNullOrBlank()) return emptyList()
        if (serialized.trimStart().startsWith("[")) {
            return try {
                gson.fromJson(serialized, Array<ExtraBudget>::class.java)?.toList().orEmpty()
            } catch (_: JsonParseException) {
                emptyList()
            }
        }
        return serialized.split("|").mapNotNull { entry ->
            val parts = entry.split("::", limit = 2)
            if (parts.size == 2) parts[1].toLongOrNull()?.let { ExtraBudget(parts[0], it) } else null
        }
    }
}

/** Cycle dates use Asia/Manila calendar days; Material DatePicker timestamps represent UTC dates. */
internal object SpendWiseDatePolicy {
    val cycleZone: ZoneId = ZoneId.of("Asia/Manila")

    fun today(): LocalDate = dateAt(Instant.now())

    fun dateAt(instant: Instant): LocalDate = instant.atZone(cycleZone).toLocalDate()

    fun datePickerMillis(date: LocalDate): Long =
        date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    fun dateFromPickerMillis(millis: Long): LocalDate =
        Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
}

internal object SpendWiseCalculations {
    const val DEFAULT_CYCLE_LENGTH_DAYS = 30L

    fun allocateIncome(amountCents: Long, allocationPercent: Int): IncomeAllocation {
        require(amountCents > 0) { "Income must be greater than zero" }
        require(allocationPercent in 0..100) { "Allocation percentage must be between 0 and 100" }
        val allocationCents =
            (amountCents / 100) * allocationPercent +
                (amountCents % 100) * allocationPercent / 100
        return IncomeAllocation(amountCents, allocationCents)
    }

    fun addIncome(
        incomeCents: Long,
        emergencyFundCents: Long,
        amountCents: Long,
        allocationPercent: Int
    ): IncomeBalances {
        val allocation = allocateIncome(amountCents, allocationPercent)
        return IncomeBalances(
            incomeCents = Math.addExact(incomeCents, allocation.incomeCents),
            emergencyFundCents = Math.addExact(emergencyFundCents, allocation.emergencyAllocationCents)
        )
    }

    fun remainingBalance(
        budgetCents: Long,
        extraBudgetCents: Long,
        incomeCents: Long,
        spentCents: Long,
        emergencyFundCents: Long
    ): Long = listOf(budgetCents, extraBudgetCents, incomeCents)
        .fold(BigInteger.ZERO) { total, amount -> total + BigInteger.valueOf(amount) }
        .subtract(BigInteger.valueOf(spentCents))
        .subtract(BigInteger.valueOf(emergencyFundCents))
        .longValueExact()

    fun checkedSum(values: Iterable<Long>): Long =
        values.fold(0L) { total, value -> Math.addExact(total, value) }

    fun daysRemaining(today: LocalDate, startDate: LocalDate, endDate: LocalDate): Long {
        if (today.isBefore(startDate) || today.isAfter(endDate)) return 0
        return ChronoUnit.DAYS.between(today, endDate) + 1
    }

    fun safeToSpendToday(remainingBalanceCents: Long, daysRemaining: Long): Long =
        if (daysRemaining <= 0) 0 else maxOf(0, remainingBalanceCents / daysRemaining)

    fun isLowBalance(remainingBalanceCents: Long, thresholdCents: Long): Boolean =
        remainingBalanceCents < thresholdCents
}

internal object EmergencyFundMilestones {
    val defaults: List<Long> = listOf(1_000_000L, 2_000_000L)
    const val MAX_MILESTONES = 10

    fun validationError(milestonesCents: List<Long>): String? = when {
        milestonesCents.isEmpty() -> "Add at least one emergency-fund milestone."
        milestonesCents.size > MAX_MILESTONES -> "You can have up to $MAX_MILESTONES milestones."
        milestonesCents.any { it <= 0 } -> "Milestones must be greater than zero."
        milestonesCents.distinct().size != milestonesCents.size -> "Each milestone amount must be unique."
        else -> null
    }

    fun normalized(milestonesCents: List<Long>): List<Long> {
        require(validationError(milestonesCents) == null)
        return milestonesCents.sorted()
    }

    fun progressPercent(balanceCents: Long, milestoneCents: Long): Int {
        require(milestoneCents > 0) { "Milestone must be greater than zero" }
        if (balanceCents <= 0) return 0
        return (BigInteger.valueOf(balanceCents)
            .multiply(BigInteger.valueOf(100))
            .divide(BigInteger.valueOf(milestoneCents)))
            .min(BigInteger.valueOf(100))
            .toInt()
    }

    fun encode(milestonesCents: List<Long>): String =
        normalized(milestonesCents).joinToString(",")

    fun decode(serialized: String?): List<Long> {
        if (serialized.isNullOrBlank()) return defaults
        val parsed = serialized.split(",").map { it.toLongOrNull() ?: return defaults }
        return if (validationError(parsed) == null) normalized(parsed) else defaults
    }
}

internal object ActivityMutationCalculations {
    fun editExpense(spentCents: Long, oldAmountCents: Long, newAmountCents: Long): Long {
        require(oldAmountCents > 0 && newAmountCents > 0)
        return Math.addExact(Math.subtractExact(spentCents, oldAmountCents), newAmountCents)
    }

    fun deleteExpense(spentCents: Long, amountCents: Long): Long {
        require(amountCents > 0)
        return Math.subtractExact(spentCents, amountCents)
    }

    fun editIncome(
        incomeCents: Long,
        emergencyFundCents: Long,
        oldIncomeCents: Long,
        oldAllocationCents: Long,
        newIncomeCents: Long,
        allocationPercent: Int
    ): IncomeBalances {
        require(oldIncomeCents > 0 && oldAllocationCents in 0..oldIncomeCents)
        val newAllocation = SpendWiseCalculations.allocateIncome(newIncomeCents, allocationPercent)
        return IncomeBalances(
            incomeCents = Math.addExact(Math.subtractExact(incomeCents, oldIncomeCents), newIncomeCents),
            emergencyFundCents = Math.addExact(
                Math.subtractExact(emergencyFundCents, oldAllocationCents),
                newAllocation.emergencyAllocationCents
            )
        )
    }

    fun deleteIncome(
        incomeCents: Long,
        emergencyFundCents: Long,
        amountCents: Long,
        allocationCents: Long
    ): IncomeBalances {
        require(amountCents > 0 && allocationCents in 0..amountCents)
        return IncomeBalances(
            incomeCents = Math.subtractExact(incomeCents, amountCents),
            emergencyFundCents = Math.subtractExact(emergencyFundCents, allocationCents)
        )
    }

    fun editExtraBudgetTotal(totalCents: Long, oldAmountCents: Long, newAmountCents: Long): Long {
        require(oldAmountCents > 0 && newAmountCents > 0)
        return Math.addExact(Math.subtractExact(totalCents, oldAmountCents), newAmountCents)
    }

    fun deleteExtraBudgetTotal(totalCents: Long, amountCents: Long): Long {
        require(amountCents > 0)
        return Math.subtractExact(totalCents, amountCents)
    }

    fun editFundTransaction(
        emergencyFundCents: Long,
        oldActivityAmountCents: Long,
        newAmountCents: Long
    ): Long {
        require(oldActivityAmountCents != 0L && newAmountCents > 0)
        val change = if (oldActivityAmountCents < 0) {
            Math.subtractExact(newAmountCents, Math.negateExact(oldActivityAmountCents))
        } else {
            Math.subtractExact(oldActivityAmountCents, newAmountCents)
        }
        return Math.addExact(emergencyFundCents, change)
    }

    fun deleteFundTransaction(emergencyFundCents: Long, activityAmountCents: Long): Long {
        require(activityAmountCents != 0L)
        return Math.addExact(emergencyFundCents, activityAmountCents)
    }
}

private data class StateSnapshot(
    val spent: Long,
    val incomeAdded: Long,
    val emergencyFund: Long,
    val emergencyFundMilestones: List<Long>,
    val extraBudgets: List<ExtraBudget>,
    val activityHistory: List<ActivityItem>,
    val cycle: BudgetCycle,
    val activeCycleId: String?
)

class SpendWiseViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val operationMutex = Mutex()
    private val legacyPreferences = application.getSharedPreferences("spendwise", Context.MODE_PRIVATE)
    private val metadataPreferences = application.getSharedPreferences("spendwise_metadata", Context.MODE_PRIVATE)
    private var preferences = application.getSharedPreferences("spendwise_guest", Context.MODE_PRIVATE)
    private var activityHistoryLoadError: String? = null
    private var activeUserId: String? = null
    private var activeCycleId: String? = preferences.getString("active_cycle_id", null)
    private var reconciliationRequired = preferences.getBoolean("reconciliation_required", false)

    val hasConfiguredBudget: Boolean
        get() = preferences.contains("start_date") &&
            preferences.contains("end_date") &&
            preferences.contains("budget")

    var cycle by mutableStateOf(
        loadCycle()
    )
        private set
    var spent by mutableStateOf(preferences.getLong("spent", 0))
        private set
    var incomeAdded by mutableStateOf(preferences.getLong("income", 0))
        private set
    var emergencyFund by mutableStateOf(preferences.getLong("emergency", 0))
        private set
    var emergencyFundMilestones by mutableStateOf(
        EmergencyFundMilestones.decode(preferences.getString("emergency_fund_milestones", null))
    )
        private set
    var emergencyAllocationPercent by mutableStateOf(
        preferences.getInt("emergency_percent", 10)
    )
        private set
    var lowBalanceAlertsEnabled by mutableStateOf(
        preferences.getBoolean(FinancialReminderWorker.LOW_BALANCE_ENABLED_KEY, false)
    )
        private set
    var dailySafeToSpendReminderEnabled by mutableStateOf(
        preferences.getBoolean(FinancialReminderWorker.DAILY_REMINDER_ENABLED_KEY, false)
    )
        private set
    var activityHistory by mutableStateOf(loadActivityHistory())
        private set
    var extraBudgets by mutableStateOf(loadExtraBudgets())
        private set
    var isSyncing by mutableStateOf(false)
        private set
    var syncMessage by mutableStateOf(activityHistoryLoadError)
        private set

    fun activateUser(userId: String) {
        if (userId.isBlank() || activeUserId == userId) return
        val scopedPreferences = appContext.getSharedPreferences(
            SpendWiseUserPreferences.fileName(userId),
            Context.MODE_PRIVATE
        )
        migrateLegacyDataIfNeeded(userId, scopedPreferences)
        preferences = scopedPreferences
        activeUserId = userId
        reloadFromPreferences()
        refreshNotificationScheduling()
    }

    fun deactivateUser(userId: String) {
        if (activeUserId != userId) return
        FinancialReminderScheduler.cancel(appContext, userId)
        activeUserId = null
    }

    fun updateLowBalanceAlertsEnabled(enabled: Boolean) {
        if (!requireActiveUser()) return
        lowBalanceAlertsEnabled = enabled
        if (!enabled) {
            preferences.edit()
                .putBoolean(FinancialReminderWorker.LOW_BALANCE_ACTIVE_KEY, false)
                .apply()
        }
        persist()
        refreshNotificationScheduling()
    }

    fun updateDailySafeToSpendReminderEnabled(enabled: Boolean) {
        if (!requireActiveUser()) return
        dailySafeToSpendReminderEnabled = enabled
        persist()
        refreshNotificationScheduling()
    }

    fun refreshNotificationScheduling() {
        val userId = activeUserId ?: return
        FinancialReminderScheduler.refresh(
            appContext,
            userId,
            lowBalanceAlertsEnabled,
            dailySafeToSpendReminderEnabled
        )
    }

    val daysRemaining: Long
        get() = SpendWiseCalculations.daysRemaining(SpendWiseDatePolicy.today(), cycle.startDate, cycle.endDate)

    val remainingBalance: Long
        get() = SpendWiseCalculations.remainingBalance(
            budgetCents = cycle.budget,
            extraBudgetCents = SpendWiseCalculations.checkedSum(extraBudgets.map { it.amount }),
            incomeCents = incomeAdded,
            spentCents = spent,
            emergencyFundCents = emergencyFund
        )

    val extraBudgetTotalCents: Long
        get() = SpendWiseCalculations.checkedSum(extraBudgets.map { it.amount })

    val safeToSpendToday: Long
        get() = SpendWiseCalculations.safeToSpendToday(remainingBalance, daysRemaining)

    fun addExpense(name: String, amount: Long) {
        if (amount <= 0) {
            syncMessage = "Amount must be greater than zero."
            return
        }
        if (!requireActiveUser()) return
        val expenseName = name.trim().ifBlank { "Expense" }
        syncAction(
            label = "Saving expense",
            validate = { configuredBudgetError() },
            updateLocal = {
                val updatedSpent = Math.addExact(spent, amount)
                SpendWiseCalculations.remainingBalance(
                    cycle.budget,
                    extraBudgetTotalCents,
                    incomeAdded,
                    updatedSpent,
                    emergencyFund
                )
                spent = updatedSpent
                activityHistory = listOf(ActivityItem(expenseName, -amount, kind = ActivityType.EXPENSE)) + activityHistory
            },
            action = { SupabaseDataApi.addExpense(appContext, backendCycleId(), expenseName, amount) },
        )
    }

    fun addIncome(amount: Long) {
        if (amount <= 0) {
            syncMessage = "Amount must be greater than zero."
            return
        }
        if (!requireActiveUser()) return
        var allocationPercent = emergencyAllocationPercent
        syncAction(
            label = "Saving income",
            validate = { configuredBudgetError() },
            updateLocal = {
                allocationPercent = emergencyAllocationPercent
                val balances = SpendWiseCalculations.addIncome(
                    incomeCents = incomeAdded,
                    emergencyFundCents = emergencyFund,
                    amountCents = amount,
                    allocationPercent = allocationPercent
                )
                SpendWiseCalculations.remainingBalance(
                    cycle.budget,
                    extraBudgetTotalCents,
                    balances.incomeCents,
                    spent,
                    balances.emergencyFundCents
                )
                incomeAdded = balances.incomeCents
                emergencyFund = balances.emergencyFundCents
                activityHistory = listOf(ActivityItem("Income", amount, kind = ActivityType.INCOME)) + activityHistory
            },
            action = { SupabaseDataApi.addIncome(appContext, backendCycleId(), amount, allocationPercent) }
        )
    }

    fun addSavings(amount: Long) {
        if (amount <= 0) {
            syncMessage = "Amount must be greater than zero."
            return
        }
        if (!requireActiveUser()) return
        syncAction(
            label = "Saving contribution",
            validate = { validateSavingsAmount(amount) },
            updateLocal = {
                val updatedEmergencyFund = Math.addExact(emergencyFund, amount)
                SpendWiseCalculations.remainingBalance(
                    cycle.budget,
                    extraBudgetTotalCents,
                    incomeAdded,
                    spent,
                    updatedEmergencyFund
                )
                emergencyFund = updatedEmergencyFund
                activityHistory = listOf(
                    ActivityItem("Manual savings", -amount, kind = ActivityType.EMERGENCY_FUND)
                ) + activityHistory
            },
            action = { SupabaseDataApi.addSavings(appContext, amount) },
        )
    }

    fun addExtraBudget(name: String, amount: Long) {
        if (amount <= 0) {
            syncMessage = "Amount must be greater than zero."
            return
        }
        if (!requireActiveUser()) return
        val budgetName = name.trim().ifBlank { "Additional budget" }
        syncAction(
            label = "Saving extra budget",
            validate = { configuredBudgetError() },
            updateLocal = {
                val updatedBudgets = extraBudgets + ExtraBudget(budgetName, amount)
                val updatedExtraBudgetTotal = SpendWiseCalculations.checkedSum(updatedBudgets.map { it.amount })
                SpendWiseCalculations.remainingBalance(
                    cycle.budget,
                    updatedExtraBudgetTotal,
                    incomeAdded,
                    spent,
                    emergencyFund
                )
                extraBudgets = updatedBudgets
                activityHistory = listOf(
                    ActivityItem("Budget: $budgetName", amount, kind = ActivityType.EXTRA_BUDGET)
                ) + activityHistory
            },
            action = { SupabaseDataApi.addExtraBudget(appContext, backendCycleId(), budgetName, amount) },
        )
    }

    fun editActivity(
        item: ActivityItem,
        label: String,
        amountCents: Long,
        allocationPercent: Int? = null,
        onComplete: (String?) -> Unit = {}
    ): String? {
        val type = item.kind ?: return "This activity cannot be edited until it has synced."
        if (item.isAutomaticAllocation) return "Edit the related income to change this automatic allocation."
        if (item.recordId == null) return "Sync this activity before editing it."
        if (type != ActivityType.EMERGENCY_FUND && item.cycleId == null) {
            return "Sync this activity before editing it."
        }
        val updatedLabel = label.trim()
        if (updatedLabel.isBlank()) return "Enter a name."
        if (amountCents <= 0) return "Amount must be greater than zero."
        val effectiveAllocationPercent = if (type == ActivityType.INCOME) {
            allocationPercent ?: item.allocationPercent
                ?: return "Sync this income before editing its allocation."
        } else {
            allocationPercent
        }
        if (type == ActivityType.INCOME &&
            (effectiveAllocationPercent == null || effectiveAllocationPercent !in 0..100)
        ) {
            return "Enter an automatic savings percentage from 0 to 100."
        }
        if (!requireActiveUser()) return syncMessage

        syncAction(
            label = "Updating activity",
            validate = { configuredBudgetError() },
            updateLocal = {
                val affectsCurrentCycle = item.cycleId == activeCycleId
                when (type) {
                    ActivityType.EXPENSE -> {
                        if (affectsCurrentCycle) {
                            val oldAmount = positiveActivityAmount(item)
                            spent = ActivityMutationCalculations.editExpense(spent, oldAmount, amountCents)
                        }
                    }
                    ActivityType.INCOME -> {
                        if (affectsCurrentCycle) {
                            val balances = ActivityMutationCalculations.editIncome(
                                incomeCents = incomeAdded,
                                emergencyFundCents = emergencyFund,
                                oldIncomeCents = item.amount,
                                oldAllocationCents = item.allocationCents,
                                newIncomeCents = amountCents,
                                allocationPercent = effectiveAllocationPercent!!
                            )
                            incomeAdded = balances.incomeCents
                            emergencyFund = balances.emergencyFundCents
                        }
                    }
                    ActivityType.EXTRA_BUDGET -> {
                        if (affectsCurrentCycle) {
                            val index = extraBudgets.indexOfFirst { it.id == item.recordId }
                            check(index >= 0) { "Sync this extra budget before editing it." }
                            val updated = extraBudgets.toMutableList()
                            val expectedTotal = ActivityMutationCalculations.editExtraBudgetTotal(
                                extraBudgetTotalCents,
                                updated[index].amount,
                                amountCents
                            )
                            updated[index] = updated[index].copy(name = updatedLabel, amount = amountCents)
                            check(SpendWiseCalculations.checkedSum(updated.map { it.amount }) == expectedTotal)
                            extraBudgets = updated
                        }
                    }
                    ActivityType.EMERGENCY_FUND -> {
                        emergencyFund = ActivityMutationCalculations.editFundTransaction(
                            emergencyFund,
                            item.amount,
                            amountCents
                        )
                    }
                }
                validateBalance()
                val newAllocation = if (type == ActivityType.INCOME) {
                    SpendWiseCalculations.allocateIncome(amountCents, effectiveAllocationPercent!!).emergencyAllocationCents
                } else {
                    item.allocationCents
                }
                val displayLabel = if (type == ActivityType.EXTRA_BUDGET) "Budget: $updatedLabel" else updatedLabel
                activityHistory = activityHistory.mapNotNull { existing ->
                    if (existing.recordId != item.recordId) {
                        existing
                    } else if (type == ActivityType.INCOME && existing.isAutomaticAllocation) {
                        if (newAllocation == 0L) null else existing.copy(
                            amount = -newAllocation,
                            allocationPercent = effectiveAllocationPercent,
                            allocationCents = newAllocation
                        )
                    } else if (existing.kind == type && !existing.isAutomaticAllocation) {
                        existing.copy(
                            label = displayLabel,
                            amount = signedActivityAmount(item, amountCents),
                            allocationPercent = effectiveAllocationPercent ?: existing.allocationPercent,
                            allocationCents = newAllocation
                        )
                    } else {
                        existing
                    }
                }
            },
            action = {
                when (type) {
                    ActivityType.EXPENSE -> SupabaseDataApi.updateExpense(
                        appContext, item.recordId, requireActivityCycleId(item), updatedLabel, amountCents
                    )
                    ActivityType.INCOME -> SupabaseDataApi.updateIncome(
                        appContext,
                        item.recordId,
                        requireActivityCycleId(item),
                        updatedLabel,
                        amountCents,
                        effectiveAllocationPercent!!
                    )
                    ActivityType.EXTRA_BUDGET -> SupabaseDataApi.updateExtraBudget(
                        appContext, item.recordId, requireActivityCycleId(item), updatedLabel, amountCents
                    )
                    ActivityType.EMERGENCY_FUND -> SupabaseDataApi.updateFundTransaction(
                        appContext,
                        item.recordId,
                        if (item.amount < 0) "CONTRIBUTION" else "WITHDRAWAL",
                        updatedLabel,
                        amountCents
                    )
                }
            },
            onComplete = onComplete
        )
        return null
    }

    fun deleteActivity(item: ActivityItem, onComplete: (String?) -> Unit = {}): String? {
        val type = item.kind ?: return "This activity cannot be deleted until it has synced."
        if (item.isAutomaticAllocation) {
            return "Automatic allocations are removed with their related income."
        }
        if (item.recordId == null) return "Sync this activity before deleting it."
        if (!requireActiveUser()) return syncMessage

        syncAction(
            label = "Deleting activity",
            validate = { configuredBudgetError() },
            updateLocal = {
                val affectsCurrentCycle = item.cycleId == activeCycleId
                when (type) {
                    ActivityType.EXPENSE -> {
                        if (affectsCurrentCycle) {
                            spent = ActivityMutationCalculations.deleteExpense(
                                spent,
                                positiveActivityAmount(item)
                            )
                        }
                    }
                    ActivityType.INCOME -> {
                        if (affectsCurrentCycle) {
                            val balances = ActivityMutationCalculations.deleteIncome(
                                incomeCents = incomeAdded,
                                emergencyFundCents = emergencyFund,
                                amountCents = item.amount,
                                allocationCents = item.allocationCents
                            )
                            incomeAdded = balances.incomeCents
                            emergencyFund = balances.emergencyFundCents
                        }
                    }
                    ActivityType.EXTRA_BUDGET -> {
                        if (affectsCurrentCycle) {
                            val budget = extraBudgets.firstOrNull { it.id == item.recordId }
                            check(budget != null) { "Sync this extra budget before deleting it." }
                            val updated = extraBudgets.filterNot { it.id == item.recordId }
                            val expectedTotal = ActivityMutationCalculations.deleteExtraBudgetTotal(
                                extraBudgetTotalCents,
                                budget.amount
                            )
                            check(SpendWiseCalculations.checkedSum(updated.map { it.amount }) == expectedTotal)
                            extraBudgets = updated
                        }
                    }
                    ActivityType.EMERGENCY_FUND -> {
                        emergencyFund = ActivityMutationCalculations.deleteFundTransaction(
                            emergencyFund,
                            item.amount
                        )
                    }
                }
                validateBalance()
                activityHistory = activityHistory.filterNot { existing ->
                    existing.recordId == item.recordId
                }
            },
            action = {
                when (type) {
                    ActivityType.EXPENSE -> SupabaseDataApi.deleteExpense(appContext, item.recordId)
                    ActivityType.INCOME -> SupabaseDataApi.deleteIncome(appContext, item.recordId)
                    ActivityType.EXTRA_BUDGET -> SupabaseDataApi.deleteExtraBudget(appContext, item.recordId)
                    ActivityType.EMERGENCY_FUND -> SupabaseDataApi.deleteFundTransaction(appContext, item.recordId)
                }
            },
            onComplete = onComplete
        )
        return null
    }

    private fun positiveActivityAmount(item: ActivityItem): Long {
        require(item.amount != 0L) { "Activity amount cannot be zero" }
        return if (item.amount < 0) Math.negateExact(item.amount) else item.amount
    }

    private fun signedActivityAmount(item: ActivityItem, amountCents: Long): Long =
        if (item.amount < 0) Math.negateExact(amountCents) else amountCents

    private fun requireActivityCycleId(item: ActivityItem): String =
        item.cycleId ?: error("Sync this activity before editing it.")

    private fun validateBalance() {
        SpendWiseCalculations.remainingBalance(
            cycle.budget,
            extraBudgetTotalCents,
            incomeAdded,
            spent,
            emergencyFund
        )
    }

    fun validateSavingsAmount(amount: Long): String? {
        if (amount <= 0) return "Amount must be greater than zero."
        configuredBudgetError()?.let { return it }
        return try {
            if (amount > remainingBalance) "Savings cannot exceed your remaining balance." else null
        } catch (_: ArithmeticException) {
            "The available balance is outside the supported calculation range."
        }
    }

    fun updateEmergencyAllocationPercent(percent: Int): String? {
        if (percent !in 0..100) return "Enter a percentage from 0 to 100."
        if (!requireActiveUser()) return syncMessage
        emergencyAllocationPercent = percent
        persist()
        syncMessage = null
        return null
    }

    fun updateEmergencyFundMilestones(
        milestonesCents: List<Long>,
        onComplete: (String?) -> Unit = {}
    ): String? {
        val validationError = EmergencyFundMilestones.validationError(milestonesCents)
        if (validationError != null) return validationError
        if (!requireActiveUser()) return syncMessage
        val updatedMilestones = EmergencyFundMilestones.normalized(milestonesCents)
        syncAction(
            label = "Saving emergency-fund milestones",
            updateLocal = { emergencyFundMilestones = updatedMilestones },
            action = {
                val cycleId = backendCycleId()
                SupabaseDataApi.updateCycle(
                    appContext,
                    cycleId,
                    cycle,
                    emergencyFundMilestones
                )
            },
            onComplete = onComplete
        )
        return null
    }

    fun resetCycleData() {
        if (!requireActiveUser()) return
        syncAction(
            label = "Resetting current cycle",
            validate = { configuredBudgetError() },
            updateLocal = {
                spent = 0
                incomeAdded = 0
                extraBudgets = emptyList()
                activityHistory = emptyList()
            },
            action = { SupabaseDataApi.resetCurrentCycle(appContext) }
        )
    }

    fun updateBudget(
        startDate: LocalDate,
        endDate: LocalDate,
        budget: Long,
        onComplete: (String?) -> Unit = {}
    ) {
        val validationError = when {
            budget <= 0 -> "Budget must be greater than zero."
            endDate.isBefore(startDate) -> "End date must be on or after the start date."
            else -> null
        }
        if (validationError != null) {
            onComplete(validationError)
            return
        }
        if (!requireActiveUser()) {
            onComplete(syncMessage)
            return
        }
        syncAction(
            label = "Saving budget",
            updateLocal = {
                val updatedCycle = cycle.copy(startDate = startDate, endDate = endDate, budget = budget)
                SpendWiseCalculations.remainingBalance(
                    updatedCycle.budget,
                    extraBudgetTotalCents,
                    incomeAdded,
                    spent,
                    emergencyFund
                )
                cycle = updatedCycle
            },
            action = {
                val cycleToSave = cycle
                val existing = SupabaseDataApi.activeCycle(appContext)
                if (existing == null) {
                    SupabaseDataApi.createCycle(appContext, cycleToSave, emergencyFundMilestones)
                } else {
                    SupabaseDataApi.updateCycle(
                        appContext,
                        existing.id,
                        cycleToSave,
                        emergencyFundMilestones
                    )
                }
            },
            onComplete = onComplete
        )
    }

    fun syncWithBackend() {
        if (!requireActiveUser()) return
        viewModelScope.launch {
            operationMutex.withLock {
                isSyncing = true
                syncMessage = null
                try {
                    reconcileFromBackend()
                    syncMessage = "Synced with Supabase"
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    syncMessage = when (error.message) {
                        NO_CONFIGURED_BUDGET -> "Set up a budget before syncing."
                        else -> "Sync failed: ${error.message ?: "check your connection"}"
                    }
                } finally {
                    isSyncing = false
                }
            }
        }
    }

    private suspend fun backendCycleId(): String {
        check(hasConfiguredBudget) { NO_CONFIGURED_BUDGET }
        return SupabaseDataApi.activeCycle(appContext)?.id
            ?: run {
                SupabaseDataApi.createCycle(appContext, cycle, emergencyFundMilestones)
                SupabaseDataApi.activeCycle(appContext)?.id
                    ?: error("Budget cycle was not returned by Supabase")
            }
    }

    private suspend fun ensureBackendCycle() {
        if (SupabaseDataApi.activeCycle(appContext) != null) return
        check(hasConfiguredBudget) { NO_CONFIGURED_BUDGET }
        SupabaseDataApi.createCycle(appContext, cycle, emergencyFundMilestones)
    }

    private fun syncAction(
        label: String,
        updateLocal: () -> Unit,
        action: suspend () -> Unit,
        validate: () -> String? = { null },
        onComplete: (String?) -> Unit = {}
    ) {
        viewModelScope.launch {
            operationMutex.withLock {
                isSyncing = true
                syncMessage = null
                try {
                    if (reconciliationRequired) reconcileFromBackend()
                    val validationError = validate()
                    if (validationError != null) {
                        syncMessage = validationError
                        onComplete(validationError)
                        return@withLock
                    }

                    val before = makeSnapshot()
                    updateLocal()
                    reconciliationRequired = true
                    persist()
                    try {
                        persistReconciliationMarker()
                        action()
                        reconcileFromBackend()
                        syncMessage = "$label synced"
                        onComplete(null)
                    } catch (error: CancellationException) {
                        restoreSnapshot(before)
                        reconciliationRequired = true
                        persist()
                        throw error
                    } catch (error: Exception) {
                        try {
                            reconcileFromBackend()
                            syncMessage =
                                "Could not confirm $label: ${error.message ?: "request outcome unknown"}. " +
                                    "Latest Supabase data was loaded."
                            onComplete(syncMessage)
                        } catch (reconciliationError: CancellationException) {
                            restoreSnapshot(before)
                            reconciliationRequired = true
                            persist()
                            throw reconciliationError
                        } catch (reconciliationError: Exception) {
                            restoreSnapshot(before)
                            reconciliationRequired = true
                            persist()
                            syncMessage =
                                "$label outcome is uncertain. Sync before retrying: " +
                                    (error.message ?: reconciliationError.message ?: "check your connection")
                            onComplete(syncMessage)
                        }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    syncMessage = "$label failed: ${error.message ?: "check your connection"}"
                    onComplete(syncMessage)
                } finally {
                    isSyncing = false
                }
            }
        }
    }

    private suspend fun reconcileFromBackend() {
        ensureBackendCycle()
        val dashboard = SupabaseDataApi.snapshot(appContext)
        val history = SupabaseDataApi.activityHistory(appContext)
        val updatedCycle = cycle.copy(
            startDate = LocalDate.parse(dashboard.cycle.startDate),
            endDate = LocalDate.parse(dashboard.cycle.endDate),
            budget = dashboard.cycle.budgetCents
        )
        val updatedMilestones = dashboard.cycle.emergencyFundMilestonesCents
            ?.let { milestones ->
                EmergencyFundMilestones.validationError(milestones)?.let { error(it) }
                EmergencyFundMilestones.normalized(milestones)
            }
            ?: EmergencyFundMilestones.defaults
        SpendWiseCalculations.remainingBalance(
            updatedCycle.budget,
            SpendWiseCalculations.checkedSum(dashboard.extraBudgets.map { it.amount }),
            dashboard.incomeCents,
            dashboard.spentCents,
            dashboard.emergencyFundCents
        )
        cycle = updatedCycle
        emergencyFundMilestones = updatedMilestones
        spent = dashboard.spentCents
        incomeAdded = dashboard.incomeCents
        emergencyFund = dashboard.emergencyFundCents
        extraBudgets = dashboard.extraBudgets
        activityHistory = history
        activeCycleId = dashboard.cycle.id
        reconciliationRequired = false
        persist()
    }

    private suspend fun persistReconciliationMarker() {
        val targetPreferences = preferences
        val saved = withContext(Dispatchers.IO) {
            targetPreferences.edit()
                .putBoolean("reconciliation_required", true)
                .commit()
        }
        check(saved) { "Could not persist the pending Supabase reconciliation state" }
    }

    private fun makeSnapshot(): StateSnapshot = StateSnapshot(
        spent = spent,
        incomeAdded = incomeAdded,
        emergencyFund = emergencyFund,
        emergencyFundMilestones = emergencyFundMilestones,
        extraBudgets = extraBudgets,
        activityHistory = activityHistory,
        cycle = cycle,
        activeCycleId = activeCycleId
    )

    private fun restoreSnapshot(snapshot: StateSnapshot) {
        spent = snapshot.spent
        incomeAdded = snapshot.incomeAdded
        emergencyFund = snapshot.emergencyFund
        emergencyFundMilestones = snapshot.emergencyFundMilestones
        extraBudgets = snapshot.extraBudgets
        activityHistory = snapshot.activityHistory
        cycle = snapshot.cycle
        activeCycleId = snapshot.activeCycleId
        persist()
    }

    private fun persist() {
        preferences.edit()
            .putLong("spent", spent)
            .putLong("income", incomeAdded)
            .putLong("emergency", emergencyFund)
            .putString(
                "emergency_fund_milestones",
                EmergencyFundMilestones.encode(emergencyFundMilestones)
            )
            .putInt("emergency_percent", emergencyAllocationPercent)
            .putBoolean(FinancialReminderWorker.LOW_BALANCE_ENABLED_KEY, lowBalanceAlertsEnabled)
            .putBoolean(FinancialReminderWorker.DAILY_REMINDER_ENABLED_KEY, dailySafeToSpendReminderEnabled)
            .putLong("budget", cycle.budget)
            .putString("start_date", cycle.startDate.toString())
            .putString("end_date", cycle.endDate.toString())
            .putString("active_cycle_id", activeCycleId)
            .putString(
                "extra_budgets",
                ExtraBudgetPersistence.encode(extraBudgets)
            )
            .putString("activity_history", ActivityHistoryPersistence.encode(activityHistory))
            .putBoolean("reconciliation_required", reconciliationRequired)
            .apply()
    }

    private fun requireActiveUser(): Boolean {
        if (activeUserId != null) return true
        syncMessage = "Sign in before managing financial data."
        return false
    }

    private fun configuredBudgetError(): String? =
        if (hasConfiguredBudget) null else "Set up a budget before managing transactions."

    private fun reloadFromPreferences() {
        cycle = loadCycle()
        spent = preferences.getLong("spent", 0)
        incomeAdded = preferences.getLong("income", 0)
        emergencyFund = preferences.getLong("emergency", 0)
        activeCycleId = preferences.getString("active_cycle_id", null)
        emergencyFundMilestones = EmergencyFundMilestones.decode(
            preferences.getString("emergency_fund_milestones", null)
        )
        emergencyAllocationPercent = preferences.getInt("emergency_percent", 10)
        lowBalanceAlertsEnabled = preferences.getBoolean(
            FinancialReminderWorker.LOW_BALANCE_ENABLED_KEY,
            false
        )
        dailySafeToSpendReminderEnabled = preferences.getBoolean(
            FinancialReminderWorker.DAILY_REMINDER_ENABLED_KEY,
            false
        )
        reconciliationRequired = preferences.getBoolean("reconciliation_required", false)
        extraBudgets = loadExtraBudgets()
        activityHistory = loadActivityHistory()
        syncMessage = activityHistoryLoadError
    }

    private fun loadCycle(): BudgetCycle {
        val startDate = preferences.getString("start_date", null)
            ?.let(LocalDate::parse) ?: SpendWiseDatePolicy.today()
        return BudgetCycle(
            budget = preferences.getLong("budget", 30_000_00),
            startDate = startDate,
            endDate = preferences.getString("end_date", null)
                ?.let(LocalDate::parse)
                ?: startDate.plusDays(SpendWiseCalculations.DEFAULT_CYCLE_LENGTH_DAYS - 1)
        )
    }

    private fun migrateLegacyDataIfNeeded(userId: String, target: android.content.SharedPreferences) {
        val owner = metadataPreferences.getString("legacy_owner_id", null)
        if (owner == null && !target.contains("budget")) {
            val editor = target.edit()
            legacyPreferences.all.forEach { (key, value) ->
                when (value) {
                    is Long -> editor.putLong(key, value)
                    is Int -> editor.putInt(key, value)
                    is String -> editor.putString(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is Float -> editor.putFloat(key, value)
                }
            }
            editor.apply()
        }
        if (owner == null) {
            metadataPreferences.edit().putString("legacy_owner_id", userId).apply()
        }
    }

    private fun loadExtraBudgets(): List<ExtraBudget> =
        ExtraBudgetPersistence.decode(preferences.getString("extra_budgets", null))

    private fun loadActivityHistory(): List<ActivityItem> {
        activityHistoryLoadError = null
        val serialized = preferences.getString("activity_history", null) ?: return emptyList()
        return try {
            ActivityHistoryPersistence.decode(serialized)
        } catch (_: JsonParseException) {
            activityHistoryLoadError = "Saved activity history could not be read. Sync to reload it."
            emptyList()
        }
    }

    private companion object {
        const val NO_CONFIGURED_BUDGET = "NO_CONFIGURED_BUDGET"
    }
}
