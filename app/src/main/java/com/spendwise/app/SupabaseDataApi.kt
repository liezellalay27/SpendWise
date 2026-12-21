package com.spendwise.app

import android.content.Context
import com.google.gson.annotations.SerializedName
import java.time.Instant
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.PATCH
import retrofit2.http.Query

data class SupabaseCycle(
    val id: String,
    @SerializedName("start_date") val startDate: String,
    @SerializedName("end_date") val endDate: String,
    @SerializedName("budget_cents") val budgetCents: Long,
    @SerializedName("emergency_fund_milestones_cents") val emergencyFundMilestonesCents: List<Long>? = null
)

data class SupabaseExpense(
    val id: String,
    val name: String,
    @SerializedName("amount_cents") val amountCents: Long,
    @SerializedName("occurred_at") val occurredAt: String,
    @SerializedName("cycle_id") val cycleId: String? = null
)

data class SupabaseIncome(
    val id: String,
    val source: String,
    @SerializedName("amount_cents") val amountCents: Long,
    @SerializedName("emergency_allocation_cents") val emergencyAllocationCents: Long,
    @SerializedName("occurred_at") val occurredAt: String,
    @SerializedName("emergency_allocation_percent") val emergencyAllocationPercent: Int = 10,
    @SerializedName("cycle_id") val cycleId: String? = null
)

data class SupabaseExtraBudget(
    val id: String,
    val name: String,
    @SerializedName("amount_cents") val amountCents: Long,
    @SerializedName("created_at") val createdAt: String,
    @SerializedName("cycle_id") val cycleId: String? = null
)

data class SupabaseFundTransaction(
    val id: String,
    val type: String,
    @SerializedName("amount_cents") val amountCents: Long,
    val source: String,
    @SerializedName("created_at") val createdAt: String
)

private data class CycleRequest(
    @SerializedName("user_id") val userId: String,
    val name: String = "Budget cycle",
    @SerializedName("start_date") val startDate: String,
    @SerializedName("end_date") val endDate: String,
    @SerializedName("budget_cents") val budgetCents: Long,
    @SerializedName("emergency_fund_milestones_cents") val emergencyFundMilestonesCents: List<Long>
)

private data class ExpenseRequest(
    @SerializedName("user_id") val userId: String,
    @SerializedName("cycle_id") val cycleId: String,
    val name: String,
    @SerializedName("amount_cents") val amountCents: Long
)

private data class IncomeRequest(
    @SerializedName("user_id") val userId: String,
    @SerializedName("cycle_id") val cycleId: String,
    val source: String,
    @SerializedName("amount_cents") val amountCents: Long,
    @SerializedName("emergency_allocation_percent") val emergencyAllocationPercent: Int,
    @SerializedName("emergency_allocation_cents") val emergencyAllocationCents: Long
)

private data class ExtraBudgetRequest(
    @SerializedName("user_id") val userId: String,
    @SerializedName("cycle_id") val cycleId: String,
    val name: String,
    @SerializedName("amount_cents") val amountCents: Long
)

private data class FundTransactionRequest(
    @SerializedName("user_id") val userId: String,
    val type: String,
    @SerializedName("amount_cents") val amountCents: Long,
    val source: String
)

private data class ResetCurrentCycleRequest(
    @SerializedName("p_cycle_id") val cycleId: String
)

private interface SupabaseDataService {
    @GET("rest/v1/budget_cycles")
    suspend fun activeCycle(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("user_id") userId: String,
        @Query("status") status: String = "eq.ACTIVE",
        @Query("limit") limit: Int = 1
    ): List<SupabaseCycle>

    @Headers("Prefer: return=representation")
    @POST("rest/v1/budget_cycles")
    suspend fun createCycle(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Body request: CycleRequest
    ): List<SupabaseCycle>

    @Headers("Prefer: return=representation")
    @PATCH("rest/v1/budget_cycles")
    suspend fun updateCycle(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("id") id: String,
        @Body request: CycleRequest
    ): List<SupabaseCycle>

    @POST("rest/v1/rpc/reset_current_cycle")
    suspend fun resetCurrentCycle(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Body request: ResetCurrentCycleRequest
    )

    @GET("rest/v1/expenses")
    suspend fun expenses(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("user_id") userId: String,
        @Query("cycle_id") cycleId: String
    ): List<SupabaseExpense>

    @GET("rest/v1/expenses")
    suspend fun activityExpenses(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("user_id") userId: String,
        @Query("order") order: String = "occurred_at.asc,id.asc",
        @Query("limit") limit: Int,
        @Query("offset") offset: Int
    ): List<SupabaseExpense>

    @Headers("Prefer: return=representation")
    @POST("rest/v1/expenses")
    suspend fun createExpense(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Body request: ExpenseRequest
    ): List<SupabaseExpense>

    @Headers("Prefer: return=representation")
    @PATCH("rest/v1/expenses")
    suspend fun updateExpense(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("id") id: String,
        @Query("user_id") userId: String,
        @Body request: ExpenseRequest
    ): List<SupabaseExpense>

    @Headers("Prefer: return=representation")
    @DELETE("rest/v1/expenses")
    suspend fun deleteExpense(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("id") id: String,
        @Query("user_id") userId: String
    ): List<SupabaseExpense>

    @GET("rest/v1/income_transactions")
    suspend fun income(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("user_id") userId: String,
        @Query("cycle_id") cycleId: String
    ): List<SupabaseIncome>

    @GET("rest/v1/income_transactions")
    suspend fun activityIncome(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("user_id") userId: String,
        @Query("order") order: String = "occurred_at.asc,id.asc",
        @Query("limit") limit: Int,
        @Query("offset") offset: Int
    ): List<SupabaseIncome>

    @Headers("Prefer: return=representation")
    @POST("rest/v1/income_transactions")
    suspend fun createIncome(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Body request: IncomeRequest
    ): List<SupabaseIncome>

    @Headers("Prefer: return=representation")
    @PATCH("rest/v1/income_transactions")
    suspend fun updateIncome(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("id") id: String,
        @Query("user_id") userId: String,
        @Body request: IncomeRequest
    ): List<SupabaseIncome>

    @Headers("Prefer: return=representation")
    @DELETE("rest/v1/income_transactions")
    suspend fun deleteIncome(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("id") id: String,
        @Query("user_id") userId: String
    ): List<SupabaseIncome>

    @GET("rest/v1/extra_budgets")
    suspend fun extraBudgets(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("user_id") userId: String,
        @Query("cycle_id") cycleId: String
    ): List<SupabaseExtraBudget>

    @GET("rest/v1/extra_budgets")
    suspend fun activityExtraBudgets(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("user_id") userId: String,
        @Query("order") order: String = "created_at.asc,id.asc",
        @Query("limit") limit: Int,
        @Query("offset") offset: Int
    ): List<SupabaseExtraBudget>

    @Headers("Prefer: return=representation")
    @POST("rest/v1/extra_budgets")
    suspend fun createExtraBudget(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Body request: ExtraBudgetRequest
    ): List<SupabaseExtraBudget>

    @Headers("Prefer: return=representation")
    @PATCH("rest/v1/extra_budgets")
    suspend fun updateExtraBudget(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("id") id: String,
        @Query("user_id") userId: String,
        @Body request: ExtraBudgetRequest
    ): List<SupabaseExtraBudget>

    @Headers("Prefer: return=representation")
    @DELETE("rest/v1/extra_budgets")
    suspend fun deleteExtraBudget(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("id") id: String,
        @Query("user_id") userId: String
    ): List<SupabaseExtraBudget>

    @GET("rest/v1/emergency_fund_transactions")
    suspend fun fundTransactions(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("user_id") userId: String
    ): List<SupabaseFundTransaction>

    @GET("rest/v1/emergency_fund_transactions")
    suspend fun activityFundTransactions(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("user_id") userId: String,
        @Query("order") order: String = "created_at.asc,id.asc",
        @Query("limit") limit: Int,
        @Query("offset") offset: Int
    ): List<SupabaseFundTransaction>

    @Headers("Prefer: return=representation")
    @POST("rest/v1/emergency_fund_transactions")
    suspend fun createFundTransaction(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Body request: FundTransactionRequest
    ): List<SupabaseFundTransaction>

    @Headers("Prefer: return=representation")
    @PATCH("rest/v1/emergency_fund_transactions")
    suspend fun updateFundTransaction(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("id") id: String,
        @Query("user_id") userId: String,
        @Body request: FundTransactionRequest
    ): List<SupabaseFundTransaction>

    @Headers("Prefer: return=representation")
    @DELETE("rest/v1/emergency_fund_transactions")
    suspend fun deleteFundTransaction(
        @Header("apikey") apiKey: String,
        @Header("Authorization") authorization: String,
        @Query("id") id: String,
        @Query("user_id") userId: String
    ): List<SupabaseFundTransaction>
}

data class BackendSnapshot(
    val cycle: SupabaseCycle,
    val spentCents: Long,
    val incomeCents: Long,
    val emergencyFundCents: Long,
    val extraBudgets: List<ExtraBudget>
)

internal object SupabaseSnapshotCalculations {
    fun incomeCents(income: List<SupabaseIncome>): Long =
        SpendWiseCalculations.checkedSum(income.map {
            require(it.amountCents > 0) { "Supabase returned income that is not positive" }
            require(it.emergencyAllocationCents in 0..it.amountCents) {
                "Supabase returned an invalid emergency allocation"
            }
            it.amountCents
        })

    fun emergencyFundCents(
        fundTransactions: List<SupabaseFundTransaction>,
        income: List<SupabaseIncome>
    ): Long =
        SpendWiseCalculations.checkedSum(
            fundTransactions.map {
                require(it.amountCents > 0) { "Supabase returned a fund transaction that is not positive" }
                when (it.type) {
                    "WITHDRAWAL" -> -it.amountCents
                    "CONTRIBUTION" -> it.amountCents
                    else -> error("Supabase returned an unknown emergency-fund transaction type")
                }
            } + income.map {
                require(it.emergencyAllocationCents in 0..it.amountCents) {
                    "Supabase returned an invalid emergency allocation"
                }
                it.emergencyAllocationCents
            }
        )
}

internal object SupabaseActivityHistory {
    fun from(
        expenses: List<SupabaseExpense>,
        income: List<SupabaseIncome>,
        extras: List<SupabaseExtraBudget>,
        fundTransactions: List<SupabaseFundTransaction>
    ): List<ActivityItem> {
        val history = mutableListOf<ActivityItem>()
        expenses.forEach { expense ->
            require(expense.amountCents > 0) { "Supabase returned an expense that is not positive" }
            history += ActivityItem(
                expense.name,
                -expense.amountCents,
                expense.occurredAt.toEpochMillis(),
                ActivityType.EXPENSE,
                recordId = expense.id,
                cycleId = expense.cycleId
            )
        }
        income.forEach { transaction ->
            require(transaction.amountCents > 0) { "Supabase returned income that is not positive" }
            require(transaction.emergencyAllocationCents in 0..transaction.amountCents) {
                "Supabase returned an invalid emergency allocation"
            }
            val timestamp = transaction.occurredAt.toEpochMillis()
            history += ActivityItem(
                transaction.source,
                transaction.amountCents,
                timestamp,
                ActivityType.INCOME,
                recordId = transaction.id,
                allocationPercent = transaction.emergencyAllocationPercent,
                allocationCents = transaction.emergencyAllocationCents,
                cycleId = transaction.cycleId
            )
            if (transaction.emergencyAllocationCents > 0) {
                history += ActivityItem(
                    "Emergency fund allocation",
                    -transaction.emergencyAllocationCents,
                    timestamp,
                    ActivityType.EMERGENCY_FUND,
                    recordId = transaction.id,
                    allocationPercent = transaction.emergencyAllocationPercent,
                    allocationCents = transaction.emergencyAllocationCents,
                    isAutomaticAllocation = true,
                    cycleId = transaction.cycleId
                )
            }
        }
        extras.forEach { extra ->
            require(extra.amountCents > 0) { "Supabase returned an extra budget that is not positive" }
            history += ActivityItem(
                "Budget: ${extra.name}",
                extra.amountCents,
                extra.createdAt.toEpochMillis(),
                ActivityType.EXTRA_BUDGET,
                recordId = extra.id,
                cycleId = extra.cycleId
            )
        }
        fundTransactions.forEach { transaction ->
            require(transaction.amountCents > 0) { "Supabase returned a fund transaction that is not positive" }
            val amount = when (transaction.type) {
                "CONTRIBUTION" -> -transaction.amountCents
                "WITHDRAWAL" -> transaction.amountCents
                else -> error("Supabase returned an unknown emergency-fund transaction type")
            }
            history += ActivityItem(
                transaction.source,
                amount,
                transaction.createdAt.toEpochMillis(),
                ActivityType.EMERGENCY_FUND,
                recordId = transaction.id
            )
        }
        return history.sortedByDescending { it.timestampMillis }
    }

    private fun String.toEpochMillis(): Long = Instant.parse(this).toEpochMilli()
}

object SupabaseDataApi {
    private const val ACTIVITY_PAGE_SIZE = 500

    private val service: SupabaseDataService by lazy {
        Retrofit.Builder()
            .baseUrl("${BuildConfig.SUPABASE_URL}/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(SupabaseDataService::class.java)
    }

    suspend fun snapshot(context: Context): BackendSnapshot {
        val cycle = activeCycle(context)
            ?: error("No active budget cycle exists")
        val (userId, token) = credentials(context)
        val expenses = service.expenses(key(), bearer(token), "eq.$userId", "eq.${cycle.id}")
        val income = service.income(key(), bearer(token), "eq.$userId", "eq.${cycle.id}")
        val extras = service.extraBudgets(key(), bearer(token), "eq.$userId", "eq.${cycle.id}")
        val fundTransactions = service.fundTransactions(key(), bearer(token), "eq.$userId")
        return BackendSnapshot(
            cycle = cycle,
            spentCents = SpendWiseCalculations.checkedSum(expenses.map {
                require(it.amountCents > 0) { "Supabase returned an expense that is not positive" }
                it.amountCents
            }),
            incomeCents = SupabaseSnapshotCalculations.incomeCents(income),
            emergencyFundCents = SupabaseSnapshotCalculations.emergencyFundCents(fundTransactions, income),
            extraBudgets = extras.map {
                require(it.amountCents > 0) { "Supabase returned an extra budget that is not positive" }
                ExtraBudget(it.name, it.amountCents, it.id)
            }
        )
    }

    suspend fun activityHistory(context: Context): List<ActivityItem> {
        val (userId, token) = credentials(context)
        val authorization = bearer(token)
        val scopedUserId = "eq.$userId"
        val expenses = loadAllPages { offset ->
            service.activityExpenses(key(), authorization, scopedUserId, limit = ACTIVITY_PAGE_SIZE, offset = offset)
        }
        val income = loadAllPages { offset ->
            service.activityIncome(key(), authorization, scopedUserId, limit = ACTIVITY_PAGE_SIZE, offset = offset)
        }
        val extras = loadAllPages { offset ->
            service.activityExtraBudgets(key(), authorization, scopedUserId, limit = ACTIVITY_PAGE_SIZE, offset = offset)
        }
        val fundTransactions = loadAllPages { offset ->
            service.activityFundTransactions(key(), authorization, scopedUserId, limit = ACTIVITY_PAGE_SIZE, offset = offset)
        }
        return SupabaseActivityHistory.from(expenses, income, extras, fundTransactions)
    }

    suspend fun activeCycle(context: Context): SupabaseCycle? {
        val (userId, token) = credentials(context)
        return service.activeCycle(key(), bearer(token), "eq.$userId").firstOrNull()
    }

    suspend fun createCycle(
        context: Context,
        cycle: BudgetCycle,
        emergencyFundMilestonesCents: List<Long> = EmergencyFundMilestones.defaults
    ) {
        val (userId, token) = credentials(context)
        service.createCycle(
            key(), bearer(token),
            CycleRequest(
                userId,
                startDate = cycle.startDate.toString(),
                endDate = cycle.endDate.toString(),
                budgetCents = cycle.budget,
                emergencyFundMilestonesCents = EmergencyFundMilestones.normalized(emergencyFundMilestonesCents)
            )
        )
    }

    suspend fun updateCycle(
        context: Context,
        cycleId: String,
        cycle: BudgetCycle,
        emergencyFundMilestonesCents: List<Long> = EmergencyFundMilestones.defaults
    ) {
        val (userId, token) = credentials(context)
        service.updateCycle(
            key(), bearer(token), "eq.$cycleId",
            CycleRequest(
                userId,
                startDate = cycle.startDate.toString(),
                endDate = cycle.endDate.toString(),
                budgetCents = cycle.budget,
                emergencyFundMilestonesCents = EmergencyFundMilestones.normalized(emergencyFundMilestonesCents)
            )
        )
    }

    suspend fun resetCurrentCycle(context: Context) {
        val (userId, token) = credentials(context)
        val cycle = service.activeCycle(key(), bearer(token), "eq.$userId").firstOrNull() ?: return
        service.resetCurrentCycle(
            key(),
            bearer(token),
            ResetCurrentCycleRequest(cycle.id)
        )
    }

    suspend fun addExpense(context: Context, cycleId: String, name: String, amount: Long) {
        val (userId, token) = credentials(context)
        service.createExpense(key(), bearer(token), ExpenseRequest(userId, cycleId, name, amount))
    }

    suspend fun updateExpense(context: Context, recordId: String, cycleId: String, name: String, amount: Long) {
        val (userId, token) = credentials(context)
        service.updateExpense(
            key(),
            bearer(token),
            "eq.$recordId",
            "eq.$userId",
            ExpenseRequest(userId, cycleId, name, amount)
        ).requireSingleMutationRecord("expense update")
    }

    suspend fun deleteExpense(context: Context, recordId: String) {
        val (userId, token) = credentials(context)
        service.deleteExpense(key(), bearer(token), "eq.$recordId", "eq.$userId")
            .requireSingleMutationRecord("expense deletion")
    }

    suspend fun addIncome(context: Context, cycleId: String, amount: Long, allocationPercent: Int) {
        val (userId, token) = credentials(context)
        val allocation = SpendWiseCalculations.allocateIncome(amount, allocationPercent)
        service.createIncome(
            key(), bearer(token),
            IncomeRequest(
                userId,
                cycleId,
                "Added income",
                allocation.incomeCents,
                allocationPercent,
                allocation.emergencyAllocationCents
            )
        )
    }

    suspend fun updateIncome(
        context: Context,
        recordId: String,
        cycleId: String,
        source: String,
        amount: Long,
        allocationPercent: Int
    ) {
        val (userId, token) = credentials(context)
        val allocation = SpendWiseCalculations.allocateIncome(amount, allocationPercent)
        service.updateIncome(
            key(),
            bearer(token),
            "eq.$recordId",
            "eq.$userId",
            IncomeRequest(
                userId,
                cycleId,
                source,
                amount,
                allocationPercent,
                allocation.emergencyAllocationCents
            )
        ).requireSingleMutationRecord("income update")
    }

    suspend fun deleteIncome(context: Context, recordId: String) {
        val (userId, token) = credentials(context)
        service.deleteIncome(key(), bearer(token), "eq.$recordId", "eq.$userId")
            .requireSingleMutationRecord("income deletion")
    }

    suspend fun addExtraBudget(context: Context, cycleId: String, name: String, amount: Long) {
        val (userId, token) = credentials(context)
        service.createExtraBudget(key(), bearer(token), ExtraBudgetRequest(userId, cycleId, name, amount))
    }

    suspend fun updateExtraBudget(
        context: Context,
        recordId: String,
        cycleId: String,
        name: String,
        amount: Long
    ) {
        val (userId, token) = credentials(context)
        service.updateExtraBudget(
            key(),
            bearer(token),
            "eq.$recordId",
            "eq.$userId",
            ExtraBudgetRequest(userId, cycleId, name, amount)
        ).requireSingleMutationRecord("extra budget update")
    }

    suspend fun deleteExtraBudget(context: Context, recordId: String) {
        val (userId, token) = credentials(context)
        service.deleteExtraBudget(key(), bearer(token), "eq.$recordId", "eq.$userId")
            .requireSingleMutationRecord("extra budget deletion")
    }

    suspend fun addSavings(context: Context, amount: Long) {
        val (userId, token) = credentials(context)
        service.createFundTransaction(
            key(), bearer(token), FundTransactionRequest(userId, "CONTRIBUTION", amount, "Manual savings")
        )
    }

    suspend fun updateFundTransaction(
        context: Context,
        recordId: String,
        type: String,
        source: String,
        amount: Long
    ) {
        require(type == "CONTRIBUTION" || type == "WITHDRAWAL")
        val (userId, token) = credentials(context)
        service.updateFundTransaction(
            key(),
            bearer(token),
            "eq.$recordId",
            "eq.$userId",
            FundTransactionRequest(userId, type, amount, source)
        ).requireSingleMutationRecord("emergency-fund transaction update")
    }

    suspend fun deleteFundTransaction(context: Context, recordId: String) {
        val (userId, token) = credentials(context)
        service.deleteFundTransaction(key(), bearer(token), "eq.$recordId", "eq.$userId")
            .requireSingleMutationRecord("emergency-fund transaction deletion")
    }

    private suspend fun credentials(context: Context): Pair<String, String> {
        require(BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()) {
            "Supabase configuration is missing"
        }
        val session = AuthSessionManager.validSession(context)
        return session.userId to session.accessToken
    }

    private suspend fun <T> loadAllPages(loadPage: suspend (offset: Int) -> List<T>): List<T> {
        val result = mutableListOf<T>()
        var offset = 0
        while (true) {
            val page = loadPage(offset)
            result += page
            if (page.size < ACTIVITY_PAGE_SIZE) return result
            offset = Math.addExact(offset, ACTIVITY_PAGE_SIZE)
        }
    }

    private fun key() = BuildConfig.SUPABASE_ANON_KEY
    private fun bearer(token: String) = "Bearer $token"

    private fun <T> List<T>.requireSingleMutationRecord(operation: String) {
        check(size == 1) { "Supabase did not confirm exactly one $operation" }
    }
}
