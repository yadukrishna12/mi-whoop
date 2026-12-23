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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miwhoop.ui.components.LegendDot
import com.miwhoop.ui.components.MetricArc
import com.miwhoop.ui.components.MiniBars
import com.miwhoop.ui.components.SegmentBar
import com.miwhoop.ui.components.StatRow
import com.miwhoop.ui.theme.MiWhoopColors

@Composable
fun SleepScreen(viewModel: MainViewModel) {
    val metrics by viewModel.today.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        Text(
            "Sleep",
            style = MaterialTheme.typography.headlineSmall,
            color = MiWhoopColors.OnSurface,
        )

        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            MetricArc(
                progress = (metrics?.sleepPerformance ?: 0.0).toFloat(),
                color = MiWhoopColors.Sleep,
                size = 200.dp,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        (metrics?.sleepPerformance ?: 0.0).asPercent(),
                        style = MaterialTheme.typography.displayLarge,
                        color = MiWhoopColors.Sleep,
                    )
                    Text(
                        "PERFORMANCE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MiWhoopColors.Muted,
                    )
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "STAGES",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.Sleep,
                )
                Spacer(Modifier.height(12.dp))
                SegmentBar(
                    segments = listOf(
                        MiWhoopColors.SleepDeep to (metrics?.deepMinutes ?: 0).toFloat(),
                        MiWhoopColors.SleepRem to (metrics?.remMinutes ?: 0).toFloat(),
                        MiWhoopColors.SleepLight to (metrics?.lightMinutes ?: 0).toFloat(),
                        MiWhoopColors.SleepAwake to (metrics?.awakeMinutes ?: 0).toFloat(),
                    ),
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    LegendDot(
                        MiWhoopColors.SleepDeep, "Deep",
                        (metrics?.deepMinutes ?: 0).asDuration(),
                    )
                    LegendDot(
                        MiWhoopColors.SleepRem, "REM",
                        (metrics?.remMinutes ?: 0).asDuration(),
                    )
                    LegendDot(
                        MiWhoopColors.SleepLight, "Light",
                        (metrics?.lightMinutes ?: 0).asDuration(),
                    )
                    LegendDot(
                        MiWhoopColors.SleepAwake, "Awake",
                        (metrics?.awakeMinutes ?: 0).asDuration(),
                    )
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "THE NIGHT",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.Sleep,
                )
                Spacer(Modifier.height(8.dp))
                StatRow("Asleep", (metrics?.asleepMinutes ?: 0).asDuration())
                StatRow("Sleep need", (metrics?.sleepNeedMinutes ?: 0).asDuration())
                StatRow(
                    "Shortfall",
                    metrics?.let {
                        (it.sleepNeedMinutes - it.asleepMinutes).coerceAtLeast(0).asDuration()
                    } ?: "--",
                )
                StatRow("Disturbances", metrics?.disturbances?.toString() ?: "--")
                StatRow(
                    "Efficiency",
                    metrics?.let {
                        val inBed = it.asleepMinutes + it.awakeMinutes
                        if (inBed == 0) "--"
                        else (it.asleepMinutes.toDouble() / inBed).asPercent()
                    } ?: "--",
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "HOURS SLEPT, LAST 14 DAYS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.Sleep,
                )
                Spacer(Modifier.height(12.dp))
                MiniBars(
                    values = history.map { it.asleepMinutes / 60f },
                    maxValue = 10f,
                    color = MiWhoopColors.Sleep,
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
