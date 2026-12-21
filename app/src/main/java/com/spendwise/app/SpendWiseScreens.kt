package com.spendwise.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.EventNote
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.spendwise.app.ui.components.PreferenceGroup
import com.spendwise.app.ui.components.StatusBanner
import com.spendwise.app.ui.components.TabularAmount

@Composable
fun DashboardScreen(
    model: SpendWiseViewModel,
    displayName: String = "",
    modifier: Modifier = Modifier
) {
    var dialog by remember { mutableStateOf<MoneyDialogType?>(null) }
    var showBudgetSetup by remember { mutableStateOf(!model.hasConfiguredBudget) }
    var showExtraBudgetDialog by remember { mutableStateOf(false) }
    var showSavingsDialog by remember { mutableStateOf(false) }
    ScreenColumn(modifier) {
        Header("Good morning, ${displayName.ifBlank { "there" }}", "Your money, clear and in control.")
        AllowanceCard(model)
        if (SpendWiseCalculations.isLowBalance(model.remainingBalance, model.cycle.lowBalanceThreshold)) {
            LowBalanceCard(model.remainingBalance, model.cycle.lowBalanceThreshold)
        }
        SectionTitle("Quick actions")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            QuickActionTile(
                "Add expense",
                Icons.Outlined.ArrowUpward,
                Modifier.weight(1f)
            ) { dialog = MoneyDialogType.EXPENSE }
            QuickActionTile(
                "Add income",
                Icons.Outlined.ArrowDownward,
                Modifier.weight(1f)
            ) { dialog = MoneyDialogType.INCOME }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            QuickActionTile(
                "Extra budget",
                Icons.AutoMirrored.Outlined.EventNote,
                Modifier.weight(1f)
            ) { showExtraBudgetDialog = true }
            QuickActionTile(
                "Add savings",
                Icons.Outlined.Savings,
                Modifier.weight(1f)
            ) { showSavingsDialog = true }
        }
        BudgetPeriodCard(model, onEdit = { showBudgetSetup = true })
        SectionTitle("Cycle snapshot")
        MetricGrid(
            listOf(
                "Budget" to formatMoney(model.cycle.budget),
                "Extra budgets" to formatMoney(model.extraBudgetTotalCents),
                "Spent" to formatMoney(model.spent),
                "Income added" to formatMoney(model.incomeAdded),
                "Emergency fund" to formatMoney(model.emergencyFund)
            )
        )
        if (model.extraBudgets.isNotEmpty()) {
            SectionTitle("Extra budgets")
            model.extraBudgets.forEach { extraBudget ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(extraBudget.name, fontWeight = FontWeight.SemiBold)
                        TabularAmount(
                            formatMoney(extraBudget.amount),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
        SyncButton(model)
    }
    if (showBudgetSetup) {
        BudgetSetupDialog(
            cycle = model.cycle,
            onSave = { startDate, endDate, budget, onComplete ->
                model.updateBudget(startDate, endDate, budget, onComplete)
            },
            onDismiss = { showBudgetSetup = false }
        )
    }
    if (showExtraBudgetDialog) {
        ExtraBudgetDialog(
            onSave = { name, amount ->
                model.addExtraBudget(name, amount)
                showExtraBudgetDialog = false
            },
            onDismiss = { showExtraBudgetDialog = false }
        )
    }
    if (showSavingsDialog) {
        MoneyDialog(
            title = "Add savings",
            validateAmount = model::validateSavingsAmount,
            onConfirm = { _, amount ->
                model.addSavings(amount)
                showSavingsDialog = false
            },
            onDismiss = { showSavingsDialog = false }
        )
    }
    dialog?.let {
        MoneyDialog(
            title = if (it == MoneyDialogType.EXPENSE) "Add expense" else "Add income",
            onConfirm = { name, amount ->
                if (it == MoneyDialogType.EXPENSE) {
                    model.addExpense(name, amount)
                } else {
                    model.addIncome(amount)
                }
                dialog = null
            },
            onDismiss = { dialog = null }
        )
    }
}

@Composable
fun ActivityScreen(model: SpendWiseViewModel, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(16.dp))
        Header("Activity", "Your full transaction history.")
        if (model.activityHistory.isEmpty()) {
            EmptyState("No activity yet", "Your transactions will appear here.")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(
                    items = model.activityHistory,
                    key = { item ->
                        "${item.kind}:${item.recordId}:${item.timestampMillis}:${item.amount}:${item.label}"
                    }
                ) { item ->
                    ActivityItemRow(item, model)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun ActivityItemRow(item: ActivityItem, model: SpendWiseViewModel) {
    val type = item.kind ?: inferActivityType(item)
    val visual = activityVisual(type)
    val colors = MaterialTheme.colorScheme
    var menuExpanded by remember(item.recordId, item.timestampMillis, item.kind) { mutableStateOf(false) }
    var showEditDialog by remember(item.recordId, item.timestampMillis, item.kind) { mutableStateOf(false) }
    var showDeleteDialog by remember(item.recordId, item.timestampMillis, item.kind) { mutableStateOf(false) }
    var actionError by remember(item.recordId, item.timestampMillis, item.kind) { mutableStateOf<String?>(null) }

    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 8.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(shape = CircleShape, color = visual.containerColor) {
                Icon(
                    imageVector = visual.icon,
                    contentDescription = visual.label,
                    tint = visual.contentColor,
                    modifier = Modifier.padding(11.dp).size(20.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    item.label,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(shape = MaterialTheme.shapes.extraLarge, color = visual.containerColor) {
                        Text(
                            visual.label,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            color = visual.contentColor,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    Text(
                        formatActivityDate(item.timestampMillis),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (item.isAutomaticAllocation) {
                    Text(
                        "Manage through the related income entry",
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            TabularAmount(
                formatMoney(item.amount),
                style = MaterialTheme.typography.titleMedium,
                color = if (item.amount < 0) colors.error else colors.primary
            )
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    enabled = item.recordId != null && !item.isAutomaticAllocation,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Activity actions")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Edit") },
                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            actionError = null
                            showEditDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete") },
                        leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            actionError = null
                            showDeleteDialog = true
                        }
                    )
                }
            }
        }
    }

    if (showEditDialog) {
        ActivityEditDialog(
            item = item,
            onDismiss = { if (!model.isSyncing) showEditDialog = false },
            onSave = { label, amount, allocationPercent, complete ->
                model.editActivity(item, label, amount, allocationPercent) { error ->
                    if (error == null) {
                        showEditDialog = false
                        actionError = null
                    } else {
                        actionError = error
                    }
                    complete(error)
                }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { if (!model.isSyncing) showDeleteDialog = false },
            icon = {
                Icon(Icons.Outlined.Delete, contentDescription = null, tint = colors.error)
            },
            title = { Text("Delete activity?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("“${item.label}” will be deleted and your balances recalculated.")
                    if (type == ActivityType.INCOME && item.allocationCents > 0) {
                        Text(
                            "Its ${formatMoney(item.allocationCents)} automatic emergency-fund allocation will also be removed.",
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    actionError?.let { StatusBanner(it, isError = true) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !model.isSyncing,
                    onClick = {
                        val immediateError = model.deleteActivity(item) { error ->
                            if (error == null) showDeleteDialog = false else actionError = error
                        }
                        if (immediateError != null) actionError = immediateError
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error)
                ) {
                    Text(if (model.isSyncing) "Deleting..." else "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }, enabled = !model.isSyncing) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ActivityEditDialog(
    item: ActivityItem,
    onDismiss: () -> Unit,
    onSave: (String, Long, Int?, (String?) -> Unit) -> String?
) {
    val type = item.kind ?: inferActivityType(item)
    val initialAmount = try {
        if (item.amount < 0) Math.negateExact(item.amount) else item.amount
    } catch (_: ArithmeticException) {
        0L
    }
    var label by remember(item.recordId) {
        mutableStateOf(
            if (type == ActivityType.EXTRA_BUDGET) item.label.removePrefix("Budget: ").trim()
            else item.label
        )
    }
    var amountText by remember(item.recordId) {
        mutableStateOf(if (initialAmount > 0) BigDecimal.valueOf(initialAmount, 2).toPlainString() else "")
    }
    var allocationText by remember(item.recordId) {
        mutableStateOf(item.allocationPercent?.toString().orEmpty())
    }
    var formError by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("Edit ${type.displayName()}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = {
                        label = it
                        formError = null
                    },
                    label = { Text(activityNameLabel(type)) },
                    isError = formError == "Enter a name.",
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = it
                        formError = null
                    },
                    label = { Text("Amount") },
                    prefix = { Text("PHP") },
                    isError = formError?.contains("amount", ignoreCase = true) == true,
                    supportingText = {
                        formError?.takeIf { it.contains("amount", ignoreCase = true) }?.let { Text(it) }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                if (type == ActivityType.INCOME) {
                    OutlinedTextField(
                        value = allocationText,
                        onValueChange = {
                            allocationText = it.filter(Char::isDigit).take(3)
                            formError = null
                        },
                        label = { Text("Automatic savings allocation") },
                        suffix = { Text("%") },
                        isError = formError?.contains("percentage", ignoreCase = true) == true,
                        supportingText = {
                            formError?.takeIf { it.contains("percentage", ignoreCase = true) }?.let { Text(it) }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                formError?.takeIf {
                    !it.contains("amount", ignoreCase = true) &&
                        !it.contains("percentage", ignoreCase = true)
                }?.let {
                    StatusBanner(it, isError = true)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                onClick = {
                    val amount = amountText.toCentsOrNull()
                    val allocationPercent = if (type == ActivityType.INCOME) {
                        allocationText.toIntOrNull()
                    } else {
                        item.allocationPercent
                    }
                    formError = when {
                        label.isBlank() -> "Enter a name."
                        amount == null -> "Enter a valid amount with no more than two decimal places."
                        amount <= 0 -> "Amount must be greater than zero."
                        type == ActivityType.INCOME && (allocationPercent == null || allocationPercent !in 0..100) ->
                            "Enter an automatic savings percentage from 0 to 100."
                        else -> null
                    }
                    if (formError == null && amount != null) {
                        isSaving = true
                        val immediateError = onSave(label, amount, allocationPercent) { error ->
                            isSaving = false
                            if (error == null) onDismiss() else formError = error
                        }
                        if (immediateError != null) {
                            isSaving = false
                            formError = immediateError
                        }
                    }
                }
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(8.dp))
                }
                Text(if (isSaving) "Saving..." else "Save changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) { Text("Cancel") }
        }
    )
}

private fun ActivityType.displayName(): String = when (this) {
    ActivityType.EXPENSE -> "expense"
    ActivityType.INCOME -> "income"
    ActivityType.EXTRA_BUDGET -> "extra budget"
    ActivityType.EMERGENCY_FUND -> "emergency-fund transaction"
}

private fun activityNameLabel(type: ActivityType): String = when (type) {
    ActivityType.EXPENSE -> "Expense name"
    ActivityType.INCOME -> "Income source"
    ActivityType.EXTRA_BUDGET -> "Budget name"
    ActivityType.EMERGENCY_FUND -> "Transaction source"
}

@Composable
fun SavingsScreen(model: SpendWiseViewModel, modifier: Modifier = Modifier) {
    val nextMilestone = model.emergencyFundMilestones.firstOrNull { model.emergencyFund < it }
    var allocationText by remember(model.emergencyAllocationPercent) {
        mutableStateOf(model.emergencyAllocationPercent.toString())
    }
    var allocationError by remember { mutableStateOf<String?>(null) }
    var showSavingsDialog by remember { mutableStateOf(false) }
    var showMilestoneDialog by remember { mutableStateOf(false) }
    var editingMilestoneIndex by remember { mutableStateOf<Int?>(null) }
    ScreenColumn(modifier) {
        Header("Emergency fund", "Build a steady cushion for the unexpected.")
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "CURRENT BALANCE",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Surface(
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)
                    ) {
                        Text(
                            "${model.emergencyAllocationPercent}% auto-save",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                TabularAmount(
                    formatMoney(model.emergencyFund),
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    "Track your own emergency-fund goals below.",
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Card(
            shape = MaterialTheme.shapes.medium,
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Next milestone", style = MaterialTheme.typography.titleMedium)
                        Text(
                            nextMilestone?.let { formatMoney(it) } ?: "All milestones achieved",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Outlined.TrendingUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                LinearProgressIndicator(
                    progress = {
                        nextMilestone?.let {
                            EmergencyFundMilestones.progressPercent(model.emergencyFund, it) / 100f
                        } ?: 1f
                    },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Progress to next milestone", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "${nextMilestone?.let {
                            EmergencyFundMilestones.progressPercent(model.emergencyFund, it)
                        } ?: 100}%",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        SectionTitle("Your milestones")
        model.emergencyFundMilestones.forEachIndexed { index, amount ->
                MilestoneCard(
                    amount = amount,
                    achieved = model.emergencyFund >= amount,
                    progressPercent = EmergencyFundMilestones.progressPercent(model.emergencyFund, amount),
                    onEdit = {
                        editingMilestoneIndex = index
                        showMilestoneDialog = true
                    }
                )
        }
        if (model.emergencyFundMilestones.size < EmergencyFundMilestones.MAX_MILESTONES) {
            OutlinedButton(
                onClick = {
                    editingMilestoneIndex = null
                    showMilestoneDialog = true
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text("Add milestone")
            }
        }

        SectionTitle("Automatic allocation")
        OutlinedTextField(
            value = allocationText,
            onValueChange = {
                allocationText = it.filter(Char::isDigit).take(3)
                allocationError = null
            },
            label = { Text("Emergency fund percentage") },
            suffix = { Text("%") },
            isError = allocationError != null,
            supportingText = { allocationError?.let { Text(it) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                val percent = allocationText.toIntOrNull()
                allocationError = when {
                    percent == null -> "Enter a whole-number percentage from 0 to 100."
                    percent !in 0..100 -> "Enter a percentage from 0 to 100."
                    else -> model.updateEmergencyAllocationPercent(percent)
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Outlined.CheckCircle, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Save allocation")
        }
        FilledTonalButton(
            onClick = { showSavingsDialog = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Outlined.Savings, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Add savings from budget")
        }
        Text(
            "Savings are deducted from your available budget and added to the emergency fund.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        StatusBanner(
            if (model.emergencyAllocationPercent > 0) {
                "Add income to automatically move ${model.emergencyAllocationPercent}% into your emergency fund."
            } else {
                "Automatic saving is off. Set an allocation above 0% to save part of added income."
            },
            isError = false
        )
    }
    if (showSavingsDialog) {
        MoneyDialog(
            title = "Add savings",
            validateAmount = model::validateSavingsAmount,
            onConfirm = { _, amount ->
                model.addSavings(amount)
                showSavingsDialog = false
            },
            onDismiss = { showSavingsDialog = false }
        )
    }
    if (showMilestoneDialog) {
        EmergencyFundMilestoneDialog(
            initialAmountCents = editingMilestoneIndex?.let { model.emergencyFundMilestones[it] },
            onSave = { amountCents, onComplete ->
                val updated = model.emergencyFundMilestones.toMutableList()
                val index = editingMilestoneIndex
                if (index == null) updated.add(amountCents) else updated[index] = amountCents
                model.updateEmergencyFundMilestones(updated, onComplete)
            },
            onDismiss = { showMilestoneDialog = false }
        )
    }
}

@Composable
fun ProfileScreen(
    model: SpendWiseViewModel,
    displayName: String = "",
    email: String = "",
    modifier: Modifier = Modifier,
    onSignOut: () -> Unit = {}
) {
    var showResetDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var notificationPermissionGranted by remember(context) {
        mutableStateOf(FinancialReminderWorker.hasNotificationPermission(context))
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        notificationPermissionGranted = FinancialReminderWorker.hasNotificationPermission(context)
        model.refreshNotificationScheduling()
    }

    DisposableEffect(lifecycleOwner, context, model) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationPermissionGranted = FinancialReminderWorker.hasNotificationPermission(context)
                model.refreshNotificationScheduling()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun requestNotificationPermissionIfNeeded() {
        if (notificationPermissionGranted) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    ScreenColumn(modifier) {
        Header("Profile", "Your account and cycle settings.")
        PreferenceGroup("Account") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        Icons.Outlined.AccountCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(12.dp).size(28.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        displayName.ifBlank { "SpendWise user" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        email.ifBlank { "Email unavailable" },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        PreferenceGroup("Budget cycle & timezone") {
            PreferenceRow(
                "Cycle dates",
                "${formatDate(model.cycle.startDate)} – ${formatDate(model.cycle.endDate)}",
                Icons.Outlined.CalendarToday
            )
            PreferenceRow("Cycle timezone", "Asia/Manila", Icons.Outlined.CalendarToday)
            PreferenceRow("Daily allowance", "${model.daysRemaining} days remaining", Icons.Outlined.AccountBalanceWallet)
        }

        PreferenceGroup("Preferences") {
            PreferenceRow("Currency", "PHP", Icons.Outlined.AccountBalanceWallet, badge = "Fixed")
            PreferenceRow("Storage", "Local + Supabase sync", Icons.Outlined.Sync)
            HorizontalDivider()
            NotificationToggleRow(
                title = "Low-balance alert",
                description = "Notify when your spendable balance falls below PHP 5,000.",
                enabled = model.lowBalanceAlertsEnabled,
                stateLabel = notificationStateLabel(model.lowBalanceAlertsEnabled, notificationPermissionGranted),
                icon = Icons.Outlined.ErrorOutline,
                onEnabledChange = { enabled ->
                    model.updateLowBalanceAlertsEnabled(enabled)
                    if (enabled) requestNotificationPermissionIfNeeded()
                }
            )
            NotificationToggleRow(
                title = "Daily safe-to-spend reminder",
                description = "Get one local reminder per Asia/Manila day during your active cycle.",
                enabled = model.dailySafeToSpendReminderEnabled,
                stateLabel = notificationStateLabel(
                    model.dailySafeToSpendReminderEnabled,
                    notificationPermissionGranted
                ),
                icon = Icons.Outlined.Notifications,
                onEnabledChange = { enabled ->
                    model.updateDailySafeToSpendReminderEnabled(enabled)
                    if (enabled) requestNotificationPermissionIfNeeded()
                }
            )
            if ((model.lowBalanceAlertsEnabled || model.dailySafeToSpendReminderEnabled) &&
                !notificationPermissionGranted
            ) {
                StatusBanner(
                    "Permission needed. Reminders are saved, but Android must allow notifications before they can appear.",
                    isError = true
                )
                TextButton(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Open notification settings")
                }
            }
        }

        model.syncMessage?.let { message ->
            StatusBanner(
                message,
                isError = message.contains("failed", ignoreCase = true) ||
                    message.contains("error", ignoreCase = true) ||
                    message.contains("could not", ignoreCase = true)
            )
        }

        FilledTonalButton(
            onClick = { showResetDialog = true },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
        ) {
            Icon(Icons.Outlined.RestartAlt, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Reset current cycle")
        }
        OutlinedButton(
            onClick = onSignOut,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Sign out")
        }
        Text(
            "SpendWise MVP",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center
        )
    }
    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            icon = {
                Icon(
                    Icons.Outlined.RestartAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Reset current cycle?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "This removes the active cycle’s expenses, income and its automatic allocations, " +
                            "and extra budgets from Supabase. Manual emergency-fund contributions and your " +
                            "cycle dates and budget remain."
                    )
                    StatusBanner("This action cannot be undone.", isError = true)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        model.resetCycleData()
                        showResetDialog = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Reset cycle")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun AllowanceCard(model: SpendWiseViewModel) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        "SAFE TO SPEND TODAY",
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        "A daily guide for this cycle",
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Icon(
                    Icons.Outlined.AccountBalanceWallet,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(26.dp)
                )
            }
            TabularAmount(
                formatMoney(model.safeToSpendToday),
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.onPrimary
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                AllowanceStat(
                    "Remaining balance",
                    formatMoney(model.remainingBalance),
                    Modifier.weight(1f)
                )
                AllowanceStat("Cycle budget", formatMoney(model.cycle.budget), Modifier.weight(1f))
                AllowanceStat(
                    "Days left",
                    model.daysRemaining.toString(),
                    Modifier.weight(0.65f)
                )
            }
        }
    }
}

@Composable
private fun AllowanceStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.76f),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1
        )
        TabularAmount(
            value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onPrimary
        )
    }
}

@Composable
private fun LowBalanceCard(remainingBalance: Long, threshold: Long) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    "Low balance",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    "${formatMoney(remainingBalance)} remains, below your ${formatMoney(threshold)} alert threshold.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = 68.dp),
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.size(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
private fun BudgetPeriodCard(model: SpendWiseViewModel, onEdit: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.CalendarToday, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Current cycle", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                }
                TextButton(onClick = onEdit) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Edit")
                }
            }
            Text(
                "${formatDate(model.cycle.startDate)} – ${formatDate(model.cycle.endDate)}",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                "${model.daysRemaining} days remaining · Asia/Manila",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun SyncButton(model: SpendWiseViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(
            onClick = { model.syncWithBackend() },
            enabled = !model.isSyncing,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Outlined.Sync, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            if (model.isSyncing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
                Spacer(Modifier.size(8.dp))
            }
            Text(if (model.isSyncing) "Syncing..." else "Sync with backend")
        }
        model.syncMessage?.let {
            StatusBanner(
                it,
                isError = it.contains("failed", ignoreCase = true) ||
                    it.contains("could not", ignoreCase = true)
            )
        }
    }
}

@Composable
private fun ScreenColumn(modifier: Modifier, content: @Composable () -> Unit) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(16.dp))
        content()
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun Header(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun MetricGrid(values: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        values.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (label, value) ->
                    Card(
                        Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        )
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                label,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium
                            )
                            TabularAmount(
                                value,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PreferenceRow(
    label: String,
    value: String,
    icon: ImageVector,
    badge: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        }
        badge?.let {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    it,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun NotificationToggleRow(
    title: String,
    description: String,
    enabled: Boolean,
    stateLabel: String,
    icon: ImageVector,
    onEnabledChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                stateLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (stateLabel == "Permission needed") {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                }
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = onEnabledChange
        )
    }
}

private fun notificationStateLabel(enabled: Boolean, permissionGranted: Boolean): String = when {
    !enabled -> "Disabled"
    !permissionGranted -> "Permission needed"
    else -> "Enabled"
}

@Composable
private fun EmptyState(title: String, message: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(
                    Icons.Outlined.AccountBalanceWallet,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(12.dp).size(24.dp)
                )
            }
            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
            Text(
                message,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
        }
    }
}

private data class ActivityVisual(
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color,
    val label: String
)

private fun inferActivityType(item: ActivityItem): ActivityType = when {
    item.label.startsWith("Budget:", ignoreCase = true) -> ActivityType.EXTRA_BUDGET
    item.label.contains("savings", ignoreCase = true) ||
        item.label.contains("emergency fund", ignoreCase = true) -> ActivityType.EMERGENCY_FUND
    item.amount < 0 -> ActivityType.EXPENSE
    else -> ActivityType.INCOME
}

@Composable
private fun activityVisual(type: ActivityType): ActivityVisual {
    val colors = MaterialTheme.colorScheme
    return when (type) {
        ActivityType.EXPENSE -> ActivityVisual(
            Icons.Outlined.ArrowUpward,
            colors.errorContainer,
            colors.onErrorContainer,
            "Expense"
        )
        ActivityType.INCOME -> ActivityVisual(
            Icons.Outlined.ArrowDownward,
            colors.secondaryContainer,
            colors.onSecondaryContainer,
            "Income"
        )
        ActivityType.EXTRA_BUDGET -> ActivityVisual(
            Icons.AutoMirrored.Outlined.EventNote,
            colors.tertiaryContainer,
            colors.onTertiaryContainer,
            "Extra budget"
        )
        ActivityType.EMERGENCY_FUND -> ActivityVisual(
            Icons.Outlined.Savings,
            colors.primaryContainer,
            colors.onPrimaryContainer,
            "Emergency fund"
        )
    }
}

@Composable
private fun MilestoneCard(
    amount: Long,
    achieved: Boolean,
    progressPercent: Int,
    onEdit: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (achieved) colors.primaryContainer else colors.surfaceVariant.copy(alpha = 0.55f)
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Icon(
                if (achieved) Icons.Outlined.CheckCircle else Icons.AutoMirrored.Outlined.TrendingUp,
                contentDescription = null,
                tint = if (achieved) colors.onPrimaryContainer else colors.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    TabularAmount(
                        formatMoney(amount),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (achieved) colors.onPrimaryContainer else colors.onSurface
                    )
                    Text(
                        if (achieved) "Achieved" else "Upcoming · $progressPercent%",
                        color = if (achieved) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                TextButton(onClick = onEdit) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(5.dp))
                    Text("Edit")
                }
            }
            LinearProgressIndicator(
                progress = { progressPercent / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = if (achieved) colors.primary else colors.secondary,
                trackColor = colors.surfaceVariant
            )
        }
    }
}

@Composable
private fun EmergencyFundMilestoneDialog(
    initialAmountCents: Long?,
    onSave: (Long, (String?) -> Unit) -> String?,
    onDismiss: () -> Unit
) {
    var amountText by remember(initialAmountCents) {
        mutableStateOf(
            initialAmountCents?.let { BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty()
        )
    }
    var amountError by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text(if (initialAmountCents == null) "Add milestone" else "Edit milestone") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Choose an emergency-fund balance to track. You can have up to " +
                        "${EmergencyFundMilestones.MAX_MILESTONES} milestones.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = it
                        amountError = null
                    },
                    label = { Text("Milestone amount") },
                    prefix = { Text("PHP") },
                    placeholder = { Text("e.g. 10000.00") },
                    isError = amountError != null,
                    supportingText = { amountError?.let { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                onClick = {
                    val amount = amountText.toCentsOrNull()
                    amountError = when {
                        amount == null -> "Enter a valid amount with no more than two decimal places."
                        amount <= 0 -> "Milestone must be greater than zero."
                        else -> null
                    }
                    if (amountError == null && amount != null) {
                        isSaving = true
                        val validationError = onSave(amount) { error ->
                            isSaving = false
                            if (error == null) onDismiss() else amountError = error
                        }
                        if (validationError != null) {
                            isSaving = false
                            amountError = validationError
                        }
                    }
                }
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(8.dp))
                }
                Text(if (isSaving) "Saving..." else "Save milestone")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) { Text("Cancel") }
        }
    )
}

private data class MoneyDialogType(
    val expenseName: String? = null,
    val isExpense: Boolean
) {
    companion object {
        val EXPENSE = MoneyDialogType(isExpense = true)
        val INCOME = MoneyDialogType(isExpense = false)
    }
}

@Composable
private fun MoneyDialog(
    title: String,
    onConfirm: (String, Long) -> Unit,
    onDismiss: () -> Unit,
    validateAmount: (Long) -> String? = { null }
) {
    var text by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var amountError by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (title == "Add expense") {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Expense name") },
                        placeholder = { Text("e.g. Lunch") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        amountError = null
                    },
                    label = { Text("Amount") },
                    placeholder = { Text("e.g. 250.00") },
                    prefix = { Text("PHP") },
                    isError = amountError != null,
                    supportingText = { amountError?.let { Text(it) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val amount = text.toCentsOrNull()
                amountError = when {
                    amount == null -> "Enter a valid amount with no more than two decimal places."
                    amount <= 0 -> "Amount must be greater than zero."
                    else -> validateAmount(amount)
                }
                if (amountError == null && amount != null) onConfirm(name, amount)
            }) { Text("Save") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun BudgetSetupDialog(
    cycle: BudgetCycle,
    onSave: (LocalDate, LocalDate, Long, (String?) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var budgetText by remember { mutableStateOf(BigDecimal.valueOf(cycle.budget, 2).toPlainString()) }
    var budgetError by remember { mutableStateOf<String?>(null) }
    var dateError by remember { mutableStateOf<String?>(null) }
    var submissionError by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    var startDate by remember { mutableStateOf(cycle.startDate) }
    var endDate by remember { mutableStateOf(cycle.endDate) }
    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("Set your budget") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = budgetText,
                    onValueChange = {
                        budgetText = it
                        budgetError = null
                        submissionError = null
                    },
                    label = { Text("Cycle budget") },
                    prefix = { Text("PHP") },
                    isError = budgetError != null,
                    supportingText = { budgetError?.let { Text(it) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { pickingStart = true; submissionError = null },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isSaving
                ) {
                    Icon(Icons.Outlined.CalendarToday, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("Start date: ${formatDate(startDate)}")
                }
                OutlinedButton(
                    onClick = { pickingEnd = true; submissionError = null },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isSaving
                ) {
                    Icon(Icons.Outlined.CalendarToday, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("End date: ${formatDate(endDate)}")
                }
                if (dateError != null || endDate.isBefore(startDate)) {
                    Text(
                        dateError ?: "End date must be on or after the start date.",
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    "Cycle dates follow Asia/Manila.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                submissionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                onClick = {
                    val budget = budgetText.toCentsOrNull()
                    budgetError = when {
                        budget == null -> "Enter a valid amount with no more than two decimal places."
                        budget <= 0 -> "Budget must be greater than zero."
                        else -> null
                    }
                    dateError = if (endDate.isBefore(startDate)) {
                        "End date must be on or after the start date."
                    } else {
                        null
                    }
                    if (budgetError == null && dateError == null && budget != null) {
                        isSaving = true
                        submissionError = null
                        onSave(startDate, endDate, budget) { error ->
                            isSaving = false
                            if (error == null) onDismiss() else submissionError = error
                        }
                    }
                }
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(8.dp))
                }
                Text(if (isSaving) "Saving..." else "Save budget")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) { Text("Cancel") }
        }
    )

    if (pickingStart) {
        CalendarPicker(
            startDate,
            {
                startDate = it
                pickingStart = false
                dateError = null
            },
            { pickingStart = false }
        )
    }
    if (pickingEnd) {
        CalendarPicker(
            endDate,
            {
                endDate = it
                pickingEnd = false
                dateError = null
            },
            { pickingEnd = false }
        )
    }
}

@Composable
private fun ExtraBudgetDialog(
    onSave: (String, Long) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var amountError by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add extra budget") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Add money for a trip, event, or another planned goal. " +
                        "This increases your available budget for the current cycle.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Budget name") },
                    placeholder = { Text("e.g. Baguio trip") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = it
                        amountError = null
                    },
                    label = { Text("Amount") },
                    placeholder = { Text("e.g. 5000.00") },
                    prefix = { Text("PHP") },
                    isError = amountError != null,
                    supportingText = { amountError?.let { Text(it) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val amount = amountText.toCentsOrNull()
                amountError = when {
                    amount == null -> "Enter a valid amount with no more than two decimal places."
                    amount <= 0 -> "Amount must be greater than zero."
                    else -> null
                }
                if (amountError == null && amount != null) onSave(name, amount)
            }) { Text("Add budget") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun CalendarPicker(
    date: LocalDate,
    onDateSelected: (LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = SpendWiseDatePolicy.datePickerMillis(date)
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { millis ->
                    onDateSelected(SpendWiseDatePolicy.dateFromPickerMillis(millis))
                }
            }) { Text("Select") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    ) {
        DatePicker(state)
    }
}

private fun formatDate(date: LocalDate): String =
    date.format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy"))

private fun formatActivityDate(timestampMillis: Long): String =
    Instant.ofEpochMilli(timestampMillis)
        .atZone(SpendWiseDatePolicy.cycleZone)
        .format(DateTimeFormatter.ofPattern("MMM d, yyyy • h:mm a"))

private fun formatMoney(cents: Long): String =
    NumberFormat.getCurrencyInstance(Locale("en", "PH")).format(BigDecimal.valueOf(cents, 2))

private fun String.toCentsOrNull(): Long? =
    trim().toBigDecimalOrNull()?.movePointRight(2)?.let {
        try { it.longValueExact() } catch (_: ArithmeticException) { null }
    }
