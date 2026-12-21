package com.spendwise.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.TimeUnit

internal object SpendWiseUserPreferences {
    fun fileName(userId: String): String =
        "spendwise_${userId.replace(Regex("[^A-Za-z0-9_-]"), "_")}"
}

internal object FinancialReminderScheduler {
    private const val WORK_NAME_PREFIX = "spendwise_reminders_"

    fun refresh(
        context: Context,
        userId: String,
        lowBalanceEnabled: Boolean,
        dailyReminderEnabled: Boolean
    ) {
        val workName = workName(userId)
        if ((!lowBalanceEnabled && !dailyReminderEnabled) || !FinancialReminderWorker.hasNotificationPermission(context)) {
            WorkManager.getInstance(context).cancelUniqueWork(workName)
            cancelNotifications(context, userId)
            return
        }
        if (!lowBalanceEnabled) cancelNotification(context, notificationId(userId, isDaily = false))
        if (!dailyReminderEnabled) cancelNotification(context, notificationId(userId, isDaily = true))

        val request = PeriodicWorkRequestBuilder<FinancialReminderWorker>(15, TimeUnit.MINUTES)
            .setInputData(Data.Builder().putString(FinancialReminderWorker.USER_ID_KEY, userId).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            workName,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun cancel(context: Context, userId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(workName(userId))
        cancelNotifications(context, userId)
    }

    private fun workName(userId: String): String =
        WORK_NAME_PREFIX + userId.replace(Regex("[^A-Za-z0-9_-]"), "_")

    private fun cancelNotifications(context: Context, userId: String) {
        cancelNotification(context, notificationId(userId, isDaily = false))
        cancelNotification(context, notificationId(userId, isDaily = true))
    }

    private fun cancelNotification(context: Context, notificationId: Int) {
        NotificationManagerCompat.from(context).cancel(notificationId)
    }

    internal fun notificationId(userId: String, isDaily: Boolean): Int =
        10_000 + (userId.hashCode() and 0x1fffffff) * 2 + if (isDaily) 1 else 0
}

internal class FinancialReminderWorker(
    context: Context,
    params: WorkerParameters
) : Worker(context, params) {
    override fun doWork(): Result {
        val userId = inputData.getString(USER_ID_KEY)?.takeIf(String::isNotBlank) ?: return Result.failure()
        val preferences = applicationContext.getSharedPreferences(
            SpendWiseUserPreferences.fileName(userId),
            Context.MODE_PRIVATE
        )
        val lowBalanceEnabled = preferences.getBoolean(LOW_BALANCE_ENABLED_KEY, false)
        val dailyReminderEnabled = preferences.getBoolean(DAILY_REMINDER_ENABLED_KEY, false)
        if (!lowBalanceEnabled && !dailyReminderEnabled) return Result.success()
        if (!hasNotificationPermission(applicationContext)) return Result.success()

        if (!preferences.contains("start_date") ||
            !preferences.contains("end_date") ||
            !preferences.contains("budget")
        ) {
            return Result.success()
        }

        val startDate = preferences.getString("start_date", null) ?: return Result.failure()
        val endDate = preferences.getString("end_date", null) ?: return Result.failure()
        val cycle = BudgetCycle(
            budget = preferences.getLong("budget", 30_000_00),
            startDate = LocalDate.parse(startDate),
            endDate = LocalDate.parse(endDate)
        )
        val extraBudgets = ExtraBudgetPersistence.decode(preferences.getString("extra_budgets", null))
        val remainingBalance = SpendWiseCalculations.remainingBalance(
            budgetCents = cycle.budget,
            extraBudgetCents = SpendWiseCalculations.checkedSum(extraBudgets.map { it.amount }),
            incomeCents = preferences.getLong("income", 0),
            spentCents = preferences.getLong("spent", 0),
            emergencyFundCents = preferences.getLong("emergency", 0)
        )
        val today = SpendWiseDatePolicy.today()
        val daysRemaining = SpendWiseCalculations.daysRemaining(today, cycle.startDate, cycle.endDate)

        ensureNotificationChannel(applicationContext)
        if (lowBalanceEnabled) {
            val isLowBalance = SpendWiseCalculations.isLowBalance(remainingBalance, cycle.lowBalanceThreshold)
            val alreadyAlerted = preferences.getBoolean(LOW_BALANCE_ACTIVE_KEY, false)
            if (isLowBalance && !alreadyAlerted &&
                sendNotification(
                    applicationContext,
                    FinancialReminderScheduler.notificationId(userId, isDaily = false),
                    "Low budget balance",
                    "Your spendable balance is below ${formatMoney(cycle.lowBalanceThreshold)}."
                )
            ) {
                preferences.edit().putBoolean(LOW_BALANCE_ACTIVE_KEY, true).apply()
            } else if (!isLowBalance) {
                preferences.edit().putBoolean(LOW_BALANCE_ACTIVE_KEY, false).apply()
            }
        } else {
            preferences.edit().putBoolean(LOW_BALANCE_ACTIVE_KEY, false).apply()
        }

        if (dailyReminderEnabled && daysRemaining > 0) {
            val lastReminderDate = preferences.getString(LAST_DAILY_REMINDER_DATE_KEY, null)
            if (lastReminderDate != today.toString() &&
                sendNotification(
                    applicationContext,
                    FinancialReminderScheduler.notificationId(userId, isDaily = true),
                    "Safe to spend today",
                    "${formatMoney(SpendWiseCalculations.safeToSpendToday(remainingBalance, daysRemaining))} is your daily guide."
                )
            ) {
                preferences.edit().putString(LAST_DAILY_REMINDER_DATE_KEY, today.toString()).apply()
            }
        }
        return Result.success()
    }

    private fun sendNotification(
        context: Context,
        notificationId: Int,
        title: String,
        message: String
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        } catch (error: SecurityException) {
            Log.w(TAG, "Notification permission was revoked before the reminder could be shown.", error)
            false
        }
    }

    private fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Budget reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Low balance and daily safe-to-spend reminders"
            }
        )
    }

    internal companion object {
        const val USER_ID_KEY = "spendwise_user_id"
        const val LOW_BALANCE_ENABLED_KEY = "notifications_low_balance_enabled"
        const val DAILY_REMINDER_ENABLED_KEY = "notifications_daily_reminder_enabled"
        const val LOW_BALANCE_ACTIVE_KEY = "notifications_low_balance_active"
        const val LAST_DAILY_REMINDER_DATE_KEY = "notifications_last_daily_reminder_date"

        private const val CHANNEL_ID = "spendwise_budget_reminders"
        private const val TAG = "SpendWiseReminders"

        fun hasNotificationPermission(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
            return NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

        internal fun formatMoney(cents: Long): String =
            NumberFormat.getCurrencyInstance(Locale("en", "PH"))
                .format(BigDecimal.valueOf(cents, 2))
    }
}
