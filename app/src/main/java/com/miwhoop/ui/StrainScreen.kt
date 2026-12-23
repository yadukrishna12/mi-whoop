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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.miwhoop.metrics.Strain
import com.miwhoop.ui.components.MetricArc
import com.miwhoop.ui.components.MiniBars
import com.miwhoop.ui.components.StatRow
import com.miwhoop.ui.theme.MiWhoopColors

@Composable
fun StrainScreen(viewModel: MainViewModel) {
    val metrics by viewModel.today.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val probe by viewModel.heartRateProbe.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        Text(
            "Strain",
            style = MaterialTheme.typography.headlineSmall,
            color = MiWhoopColors.OnSurface,
        )

        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MetricArc(
                progress = ((metrics?.strain ?: 0.0) / Strain.MAX_STRAIN).toFloat(),
                color = MiWhoopColors.Strain,
                size = 200.dp,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        (metrics?.strain ?: 0.0).oneDecimal(),
                        style = MaterialTheme.typography.displayLarge,
                        color = MiWhoopColors.Strain,
                    )
                    Text(
                        "OF 21",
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
                    "CARDIOVASCULAR LOAD",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.Strain,
                )
                Spacer(Modifier.height(8.dp))
                StatRow("Average heart rate", metrics?.averageHeartRate?.let { "$it bpm" } ?: "--")
                StatRow("Peak heart rate", metrics?.peakHeartRate?.let { "$it bpm" } ?: "--")
                StatRow("Resting heart rate", metrics?.restingHeartRate?.let { "$it bpm" } ?: "--")
                StatRow("Active calories", metrics?.let { "${it.activeCalories} kcal" } ?: "--")
                StatRow("Steps", metrics?.let { "%,d".format(it.steps) } ?: "--")
                StatRow("TRIMP", metrics?.trimp?.oneDecimal() ?: "--")
                Spacer(Modifier.height(4.dp))
                Text(
                    "Strain is a logarithmic transform of Banister TRIMP, so it compresses at the " +
                        "top end the same way perceived effort does.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MiWhoopColors.Faint,
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "LAST 14 DAYS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.Strain,
                )
                Spacer(Modifier.height(12.dp))
                MiniBars(
                    values = history.map { it.strain.toFloat() },
                    maxValue = Strain.MAX_STRAIN.toFloat(),
                    color = MiWhoopColors.Strain,
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "SPOT CHECK",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.Strain,
                )
                Text(
                    probe.bpm?.let { "$it bpm" }
                        ?: probe.error
                        ?: "Fires the band's PPG once and reads the result.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = when {
                        probe.error != null -> MiWhoopColors.RecoveryRed
                        probe.bpm != null -> MiWhoopColors.OnSurface
                        else -> MiWhoopColors.Muted
                    },
                )
                Button(
                    onClick = { viewModel.measureHeartRate() },
                    enabled = !probe.inProgress,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MiWhoopColors.SurfaceRaised,
                        contentColor = MiWhoopColors.Strain,
                    ),
                ) {
                    Text(if (probe.inProgress) "Measuring..." else "Measure heart rate now")
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
