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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miwhoop.data.DailyMetricsEntity
import com.miwhoop.metrics.Strain
import com.miwhoop.ui.components.MiniBars
import com.miwhoop.ui.theme.MiWhoopColors
import kotlin.math.roundToInt

@Composable
fun TrendsScreen(viewModel: MainViewModel) {
    val history by viewModel.history.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        Text(
            "Trends",
            style = MaterialTheme.typography.headlineSmall,
            color = MiWhoopColors.OnSurface,
        )
        Text(
            "Fourteen days. These scores are only meaningful against your own baseline, so the " +
                "first week or two is the app learning what normal looks like for you.",
            style = MaterialTheme.typography.bodySmall,
            color = MiWhoopColors.Muted,
        )

        TrendCard(
            title = "RECOVERY",
            color = MiWhoopColors.RecoveryGreen,
            values = history.map { it.recovery.toFloat() },
            maxValue = 100f,
            summary = history.averageOrNull { it.recovery }?.let { "${it.roundToInt()}% avg" },
        )
        TrendCard(
            title = "STRAIN",
            color = MiWhoopColors.Strain,
            values = history.map { it.strain.toFloat() },
            maxValue = Strain.MAX_STRAIN.toFloat(),
            summary = history.averageOrNull { it.strain }?.oneDecimal()?.plus(" avg"),
        )
        TrendCard(
            title = "SLEEP PERFORMANCE",
            color = MiWhoopColors.Sleep,
            values = history.map { (it.sleepPerformance * 100).toFloat() },
            maxValue = 100f,
            summary = history.averageOrNull { it.sleepPerformance * 100 }
                ?.let { "${it.roundToInt()}% avg" },
        )
        TrendCard(
            title = "RESTING HEART RATE",
            color = MiWhoopColors.RecoveryYellow,
            values = history.map { (it.restingHeartRate ?: 0).toFloat() },
            maxValue = (history.mapNotNull { it.restingHeartRate }.maxOrNull() ?: 80).toFloat() * 1.2f,
            summary = history.mapNotNull { it.restingHeartRate }
                .takeIf { it.isNotEmpty() }
                ?.average()
                ?.let { "${it.roundToInt()} bpm avg" },
        )
        TrendCard(
            title = "HRV PROXY",
            color = MiWhoopColors.RecoveryGreen,
            values = history.map { (it.hrvProxy ?: 0.0).toFloat() },
            maxValue = 100f,
            summary = history.mapNotNull { it.hrvProxy }
                .takeIf { it.isNotEmpty() }
                ?.average()
                ?.let { "${it.roundToInt()} avg" },
            footnote = "Derived from the band's stress score, not from RR intervals.",
        )
        Spacer(Modifier.height(24.dp))
    }
}

private fun List<DailyMetricsEntity>.averageOrNull(selector: (DailyMetricsEntity) -> Double): Double? {
    val values = map(selector).filter { it > 0 }
    return if (values.isEmpty()) null else values.average()
}

@Composable
private fun TrendCard(
    title: String,
    color: Color,
    values: List<Float>,
    maxValue: Float,
    summary: String?,
    footnote: String? = null,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = color)
            summary?.let {
                Spacer(Modifier.height(4.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.titleMedium,
                    color = MiWhoopColors.OnSurface,
                )
            }
            Spacer(Modifier.height(12.dp))
            MiniBars(values = values, maxValue = maxValue, color = color)
            footnote?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = MiWhoopColors.Faint)
            }
        }
    }
}
