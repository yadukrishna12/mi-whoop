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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miwhoop.data.DailyMetricsEntity
import com.miwhoop.data.SyncStatus
import com.miwhoop.metrics.Recovery
import com.miwhoop.metrics.Strain
import com.miwhoop.ui.components.MetricArc
import com.miwhoop.ui.components.StatRow
import com.miwhoop.ui.theme.MiWhoopColors
import kotlin.math.roundToInt

@Composable
fun TodayScreen(
    viewModel: MainViewModel,
    onOpenSettings: () -> Unit = {},
    onOpenStrain: () -> Unit = {},
) {
    val metrics by viewModel.today.collectAsStateWithLifecycle()
    val day by viewModel.day.collectAsStateWithLifecycle()
    val status by viewModel.syncStatus.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                day.dayLabel(),
                style = MaterialTheme.typography.headlineSmall,
                color = MiWhoopColors.OnSurface,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                SyncChip(status) { viewModel.syncNow() }
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = "Settings",
                        tint = MiWhoopColors.Muted,
                    )
                }
            }
        }

        if (metrics == null) {
            EmptyState()
        } else {
            RecoveryHero(metrics!!)
            StrainAndSleep(metrics!!, onOpenStrain)
            VitalsCard(metrics!!)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SyncChip(status: SyncStatus, onSync: () -> Unit) {
    val label = when (status) {
        is SyncStatus.Running -> status.step
        is SyncStatus.Failed -> "Retry"
        else -> "Sync"
    }
    val color = when (status) {
        is SyncStatus.Failed -> MiWhoopColors.RecoveryRed
        is SyncStatus.Running -> MiWhoopColors.Muted
        else -> MiWhoopColors.Strain
    }
    TextButton(onClick = onSync, enabled = status !is SyncStatus.Running) {
        Text(label, color = color, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun EmptyState() {
    Card(
        colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Nothing synced yet",
                style = MaterialTheme.typography.titleMedium,
                color = MiWhoopColors.OnSurface,
            )
            Text(
                "Wear the band, then tap Sync. The band stores everything it records, so the " +
                    "first sync will backfill the last few days.",
                style = MaterialTheme.typography.bodySmall,
                color = MiWhoopColors.Muted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun RecoveryHero(metrics: DailyMetricsEntity) {
    val band = Recovery.bandFor(metrics.recovery)
    val color = MiWhoopColors.recovery(band)
    val suggested = Recovery.suggestedStrain(metrics.recovery)

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MetricArc(
            progress = (metrics.recovery / 100.0).toFloat(),
            color = color,
            size = 220.dp,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "${metrics.recovery.roundToInt()}%",
                    style = MaterialTheme.typography.displayLarge,
                    color = color,
                )
                Text(
                    "RECOVERY",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.Muted,
                )
            }
        }
        Text(
            "${band.label} recovery - target strain ${suggested.start.oneDecimal()}" +
                " to ${suggested.endInclusive.oneDecimal()}",
            style = MaterialTheme.typography.bodyMedium,
            color = MiWhoopColors.Muted,
            textAlign = TextAlign.Center,
        )
        if (metrics.recoveryConfidence < 0.75) {
            Text(
                "Partial data - score is an estimate",
                style = MaterialTheme.typography.bodySmall,
                color = MiWhoopColors.RecoveryYellow,
            )
        }
    }
}

@Composable
private fun StrainAndSleep(metrics: DailyMetricsEntity, onOpenStrain: () -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        MiniMetricCard(
            modifier = Modifier.weight(1f).clickable(onClick = onOpenStrain),
            title = "STRAIN",
            value = metrics.strain.oneDecimal(),
            caption = strainDescriptor(metrics.strain),
            progress = (metrics.strain / Strain.MAX_STRAIN).toFloat(),
            color = MiWhoopColors.Strain,
        )
        MiniMetricCard(
            modifier = Modifier.weight(1f),
            title = "SLEEP",
            value = metrics.sleepPerformance.asPercent(),
            caption = metrics.asleepMinutes.asDuration(),
            progress = metrics.sleepPerformance.toFloat(),
            color = MiWhoopColors.Sleep,
        )
    }
}

private fun strainDescriptor(strain: Double) = when {
    strain < 4 -> "Minimal"
    strain < 10 -> "Light"
    strain < 14 -> "Moderate"
    strain < 18 -> "Strenuous"
    else -> "All out"
}

@Composable
private fun MiniMetricCard(
    title: String,
    value: String,
    caption: String,
    progress: Float,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
        modifier = modifier,
    ) {
        Column(
            Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = MiWhoopColors.Muted)
            MetricArc(progress = progress, color = color, size = 108.dp, strokeWidth = 9.dp) {
                Text(
                    value,
                    style = MaterialTheme.typography.headlineSmall,
                    color = color,
                )
            }
            Text(caption, style = MaterialTheme.typography.bodySmall, color = MiWhoopColors.Muted)
        }
    }
}

@Composable
private fun VitalsCard(metrics: DailyMetricsEntity) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "VITALS",
                style = MaterialTheme.typography.labelSmall,
                color = MiWhoopColors.Strain,
            )
            Spacer(Modifier.height(8.dp))
            StatRow("Resting heart rate", metrics.restingHeartRate?.let { "$it bpm" } ?: "--")
            StatRow(
                "HRV proxy",
                metrics.hrvProxy?.let { it.roundToInt().toString() } ?: "--",
            )
            StatRow("Steps", if (metrics.steps > 0) "%,d".format(metrics.steps) else "--")
            StatRow(
                "Active calories",
                if (metrics.activeCalories > 0) "${metrics.activeCalories} kcal" else "--",
            )
            StatRow(
                "HR coverage",
                "${metrics.hrCoverageMinutes} min of 1440",
            )
        }
    }
}
