package com.spendwise.app

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

private data class AppTab(val label: String, val icon: ImageVector)

@Composable
fun SpendWiseShell(
    model: SpendWiseViewModel,
    userId: String,
    displayName: String,
    email: String,
    onSignOut: () -> Unit
) {
    DisposableEffect(userId, model) {
        onDispose { model.deactivateUser(userId) }
    }
    LaunchedEffect(userId) {
        model.activateUser(userId)
        model.syncWithBackend()
    }
    val tabs = listOf(
        AppTab("Home", Icons.Filled.Home),
        AppTab("Activity", Icons.AutoMirrored.Filled.ReceiptLong),
        AppTab("Savings", Icons.Filled.Savings),
        AppTab("Profile", Icons.Filled.Person)
    )
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp
            ) {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    )
                }
            }
        }
    ) { padding ->
        when (selectedTab) {
            0 -> DashboardScreen(model, displayName, Modifier.padding(padding))
            1 -> ActivityScreen(model, Modifier.padding(padding))
            2 -> SavingsScreen(model, Modifier.padding(padding))
            else -> ProfileScreen(model, displayName, email, Modifier.padding(padding), onSignOut)
        }
    }
}
