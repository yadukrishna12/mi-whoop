/*
 * Copyright (C) 2026 Yadukrishna S P and MiWhoop contributors
 *
 * This file is part of MiWhoop.
 *
 * MiWhoop is free software: you can redistribute it and/or modify it under the
 * terms of the GNU Affero General Public License as published by the Free
 * Software Foundation, either version 3 of the License, or (at your option) any
 * later version.
 *
 * MiWhoop is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR
 * A PARTICULAR PURPOSE. See the GNU Affero General Public License for more
 * details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.miwhoop.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.miwhoop.ui.theme.MiWhoopColors

// Settings is reached from the gear on Today rather than a tab — it is visited twice a month,
// and a sixth tab would make the other five harder to hit.
private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    TODAY("today", "Today", Icons.Filled.Today),
    TRAIN("train", "Train", Icons.Filled.FitnessCenter),
    SLEEP("sleep", "Sleep", Icons.Filled.Bedtime),
    BODY("body", "Body", Icons.Filled.MonitorWeight),
    TRENDS("trends", "Trends", Icons.Filled.Insights),
}

// Reached from Today rather than the tab bar: Strain is a detail view of a card already there,
// and Settings is visited twice a month.
private const val SETTINGS_ROUTE = "settings"
private const val STRAIN_ROUTE = "strain"

@Composable
fun MiWhoopRoot(viewModel: MainViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    when {
        settings == null -> Unit // first composition, before DataStore has emitted
        !settings!!.isConfigured -> SetupScreen(viewModel)
        else -> MainScaffold(viewModel)
    }
}

@Composable
private fun MainScaffold(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    Scaffold(
        containerColor = MiWhoopColors.Background,
        bottomBar = {
            NavigationBar(containerColor = MiWhoopColors.Surface) {
                Tab.entries.forEach { tab ->
                    val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MiWhoopColors.Background,
                            selectedTextColor = MiWhoopColors.OnSurface,
                            indicatorColor = MiWhoopColors.Strain,
                            unselectedIconColor = MiWhoopColors.Faint,
                            unselectedTextColor = MiWhoopColors.Faint,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Tab.TODAY.route,
            modifier = Modifier.padding(padding),
        ) {
            composable(Tab.TODAY.route) {
                TodayScreen(
                    viewModel = viewModel,
                    onOpenSettings = { navController.navigate(SETTINGS_ROUTE) },
                    onOpenStrain = { navController.navigate(STRAIN_ROUTE) },
                )
            }
            composable(Tab.TRAIN.route) { TrainScreen(viewModel) }
            composable(Tab.SLEEP.route) { SleepScreen(viewModel) }
            composable(Tab.BODY.route) { BodyScreen(viewModel) }
            composable(Tab.TRENDS.route) { TrendsScreen(viewModel) }
            composable(SETTINGS_ROUTE) { SettingsScreen(viewModel) }
            composable(STRAIN_ROUTE) { StrainScreen(viewModel) }
        }
    }
}
