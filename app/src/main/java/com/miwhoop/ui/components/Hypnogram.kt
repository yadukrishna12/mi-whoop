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
package com.miwhoop.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.miwhoop.metrics.SleepStage
import com.miwhoop.metrics.StagedMinute
import com.miwhoop.ui.theme.MiWhoopColors

private fun colourFor(stage: SleepStage): Color = when (stage) {
    SleepStage.DEEP -> MiWhoopColors.SleepDeep
    SleepStage.REM -> MiWhoopColors.SleepRem
    SleepStage.LIGHT -> MiWhoopColors.SleepLight
    SleepStage.AWAKE -> MiWhoopColors.SleepAwake
}

/** How high up the band each stage sits — deep at the bottom, awake at the top. */
private fun levelFor(stage: SleepStage): Int = when (stage) {
    SleepStage.AWAKE -> 3
    SleepStage.REM -> 2
    SleepStage.LIGHT -> 1
    SleepStage.DEEP -> 0
}

private data class Run(val stage: SleepStage, val minutes: Int)

private fun runsOf(minutes: List<StagedMinute>): List<Run> {
    if (minutes.isEmpty()) return emptyList()
    val runs = mutableListOf<Run>()
    var stage = minutes.first().stage
    var count = 0
    for (m in minutes) {
        if (m.stage == stage) {
            count++
        } else {
            runs += Run(stage, count)
            stage = m.stage
            count = 1
        }
    }
    runs += Run(stage, count)
    return runs
}

/**
 * The night as it actually happened, in order.
 *
 * Each stage occupies its own vertical band — deep lowest, awake highest — so the shape of the
 * night is readable at a glance: when you dropped into deep sleep, when REM clustered, where you
 * woke. A proportion bar cannot show any of that.
 */
@Composable
fun Hypnogram(
    minutes: List<StagedMinute>,
    modifier: Modifier = Modifier,
    height: Dp = 104.dp,
) {
    val runs = runsOf(minutes)
    if (runs.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(8.dp)),
        ) {
            Canvas(Modifier.fillMaxWidth().height(height)) {
                drawRect(MiWhoopColors.SurfaceRaised)
            }
        }
        return
    }

    val total = runs.sumOf { it.minutes }.toFloat()
    val laneCount = 4

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(6.dp)),
    ) {
        runs.forEach { run ->
            // Each run is a full-height column with the block drawn in its stage's lane.
            Column(
                modifier = Modifier
                    .weight((run.minutes / total).coerceAtLeast(0.0005f))
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Bottom,
            ) {
                val level = levelFor(run.stage)
                val lanesAbove = (laneCount - 1) - level
                if (lanesAbove > 0) {
                    Box(Modifier.weight(lanesAbove.toFloat()).fillMaxWidth())
                }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 1.dp),
                ) {
                    Canvas(Modifier.fillMaxWidth().fillMaxHeight()) {
                        drawRect(colourFor(run.stage))
                    }
                }
                if (level > 0) {
                    Box(Modifier.weight(level.toFloat()).fillMaxWidth())
                }
            }
        }
    }
}

/** Stage names down the side of the hypnogram, aligned to its lanes. */
@Composable
fun HypnogramLanes(modifier: Modifier = Modifier, height: Dp = 104.dp) {
    Column(
        modifier = modifier.height(height),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        listOf("Awake", "REM", "Light", "Deep").forEach {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                color = MiWhoopColors.Faint,
            )
        }
    }
}
