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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miwhoop.metrics.SleepStage
import com.miwhoop.ui.components.Hypnogram
import com.miwhoop.ui.components.HypnogramLanes
import com.miwhoop.ui.components.LegendDot
import com.miwhoop.ui.components.MetricArc
import com.miwhoop.ui.components.MiniBars
import com.miwhoop.ui.components.StatRow
import com.miwhoop.ui.theme.MiWhoopColors
import kotlin.math.roundToInt

@Composable
fun SleepScreen(viewModel: MainViewModel) {
    val metrics by viewModel.today.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val session by viewModel.sleepSession.collectAsStateWithLifecycle()
    val day by viewModel.day.collectAsStateWithLifecycle()
    val canGoForward by viewModel.canGoForward.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(12.dp))

        // Any night, not just last night.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { viewModel.previousDay() }) {
                Icon(
                    Icons.Filled.ChevronLeft,
                    contentDescription = "Previous night",
                    tint = MiWhoopColors.Muted,
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Sleep",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MiWhoopColors.OnSurface,
                )
                Text(
                    day.dayLabel(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MiWhoopColors.Muted,
                )
            }
            IconButton(onClick = { viewModel.nextDay() }, enabled = canGoForward) {
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = "Next night",
                    tint = if (canGoForward) MiWhoopColors.Muted else MiWhoopColors.Outline,
                )
            }
        }

        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            MetricArc(
                progress = (metrics?.sleepPerformance ?: 0.0).toFloat(),
                color = MiWhoopColors.Sleep,
                size = 190.dp,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        (metrics?.sleepPerformance ?: 0.0).asPercent(),
                        style = MaterialTheme.typography.displayMedium,
                        color = MiWhoopColors.Sleep,
                    )
                    Text(
                        "PERFORMANCE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MiWhoopColors.Muted,
                    )
                }
            }
            Text(
                "${(metrics?.asleepMinutes ?: 0).asDuration()} of the " +
                    "${(metrics?.sleepNeedMinutes ?: 0).asDuration()} you needed",
                style = MaterialTheme.typography.bodyMedium,
                color = MiWhoopColors.Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        // The night in order: when you fell asleep, when you woke, where the deep blocks fell.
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
                Spacer(Modifier.height(12.dp))

                if (session == null) {
                    Text(
                        "No sleep recorded for this night. The band has to be worn while you " +
                            "sleep, and the night has to be synced before it appears here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MiWhoopColors.Faint,
                    )
                } else {
                    Row(Modifier.fillMaxWidth()) {
                        HypnogramLanes()
                        Spacer(Modifier.width(10.dp))
                        Hypnogram(minutes = session!!.minutes, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "Asleep ${session!!.startEpochSeconds.asClockTime()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MiWhoopColors.Muted,
                        )
                        Text(
                            "Awake ${session!!.endEpochSeconds.asClockTime()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MiWhoopColors.Muted,
                        )
                    }

                    if (!session!!.stagesKnown) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "This band records sleep as a single stage, so deep and REM are not " +
                                "broken out.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MiWhoopColors.RecoveryYellow,
                        )
                    }

                    Spacer(Modifier.height(16.dp))
                    val asleep = session!!.asleepMinutes.coerceAtLeast(1)
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        StageKey("Deep", session!!.deepMinutes, asleep, MiWhoopColors.SleepDeep)
                        StageKey("REM", session!!.remMinutes, asleep, MiWhoopColors.SleepRem)
                        StageKey("Light", session!!.lightMinutes, asleep, MiWhoopColors.SleepLight)
                        StageKey("Awake", session!!.awakeMinutes, asleep, MiWhoopColors.SleepAwake)
                    }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "QUALITY",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.Sleep,
                )
                Spacer(Modifier.height(8.dp))
                StatRow("Time in bed", (session?.timeInBedMinutes ?: 0).asDuration())
                StatRow("Asleep", (session?.asleepMinutes ?: 0).asDuration())
                StatRow(
                    "Efficiency",
                    session?.let { it.efficiency.asPercent() } ?: "--",
                )
                StatRow("Disturbances", session?.disturbances?.toString() ?: "--")
                StatRow(
                    "Shortfall",
                    metrics?.let {
                        (it.sleepNeedMinutes - it.asleepMinutes).coerceAtLeast(0).asDuration()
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
                    "HOURS SLEPT, LAST 14 NIGHTS",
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

@Composable
private fun StageKey(
    label: String,
    minutes: Int,
    asleepTotal: Int,
    colour: androidx.compose.ui.graphics.Color,
) {
    val percent = (minutes * 100.0 / asleepTotal).roundToInt()
    LegendDot(
        color = colour,
        label = "$label  $percent%",
        value = minutes.asDuration(),
    )
}
