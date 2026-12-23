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

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.miwhoop.ui.theme.MiWhoopColors

/**
 * The app's primary read: a single number inside an arc.
 *
 * The arc is a 270-degree sweep opening at the bottom, so the gap itself reads as the "empty"
 * direction and a full ring is unambiguous.
 */
@Composable
fun MetricArc(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 200.dp,
    strokeWidth: Dp = 14.dp,
    trackColor: Color = MiWhoopColors.SurfaceRaised,
    content: @Composable () -> Unit,
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 900),
        label = "metric-arc",
    )

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)

            drawArc(
                color = trackColor,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = color,
                startAngle = 135f,
                sweepAngle = 270f * animated,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        content()
    }
}

/** Horizontal proportion bar — used for sleep stages and HR zones. */
@Composable
fun SegmentBar(
    segments: List<Pair<Color, Float>>,
    modifier: Modifier = Modifier,
    height: Dp = 10.dp,
) {
    val total = segments.sumOf { it.second.toDouble() }.toFloat()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2)),
    ) {
        if (total <= 0f) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .height(height),
            ) {
                Canvas(Modifier.fillMaxWidth().height(height)) {
                    drawRect(MiWhoopColors.SurfaceRaised)
                }
            }
            return@Row
        }
        segments.filter { it.second > 0f }.forEach { (color, value) ->
            Box(
                Modifier
                    .weight(value / total)
                    .height(height),
            ) {
                Canvas(Modifier.fillMaxWidth().height(height)) { drawRect(color) }
            }
        }
    }
}

@Composable
fun LegendDot(color: Color, label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(4.dp)),
        ) {
            Canvas(Modifier.size(8.dp)) { drawRect(color) }
        }
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                label,
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = MiWhoopColors.Muted,
            )
            Text(
                value,
                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                color = MiWhoopColors.OnSurface,
            )
        }
    }
}

/** Compact day-over-day history, newest on the right. */
@Composable
fun MiniBars(
    values: List<Float>,
    maxValue: Float,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 56.dp,
) {
    Row(
        modifier = modifier.fillMaxWidth().height(height),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        if (values.isEmpty()) {
            Text(
                "Not enough history yet",
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = MiWhoopColors.Faint,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            return@Row
        }
        values.forEach { value ->
            val fraction = if (maxValue <= 0f) 0f else (value / maxValue).coerceIn(0f, 1f)
            Box(
                Modifier
                    .weight(1f)
                    .height((height.value * fraction.coerceAtLeast(0.04f)).dp)
                    .clip(RoundedCornerShape(3.dp)),
            ) {
                Canvas(Modifier.fillMaxWidth().height(height)) {
                    drawRect(if (value > 0f) color else MiWhoopColors.SurfaceRaised)
                }
            }
        }
    }
}

@Composable
fun StatRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = MiWhoopColors.Muted,
        )
        Text(
            value,
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = MiWhoopColors.OnSurface,
        )
    }
}
