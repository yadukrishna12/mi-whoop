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

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miwhoop.metrics.BmiBand
import com.miwhoop.metrics.BodyComposition
import com.miwhoop.ui.components.StatRow
import com.miwhoop.ui.theme.MiWhoopColors
import java.util.Locale
import kotlin.math.roundToInt

private fun colourFor(band: BmiBand): Color = when (band) {
    BmiBand.UNDERWEIGHT -> MiWhoopColors.Strain
    BmiBand.HEALTHY -> MiWhoopColors.RecoveryGreen
    BmiBand.OVERWEIGHT -> MiWhoopColors.RecoveryYellow
    BmiBand.OBESE -> MiWhoopColors.RecoveryRed
}

@Composable
fun BodyScreen(viewModel: MainViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val latest by viewModel.latestWeight.collectAsStateWithLifecycle()
    val history by viewModel.weightHistory.collectAsStateWithLifecycle()

    val heightCm = settings?.heightCm
    val weightKg = latest?.weightKg ?: settings?.weightKg
    val bmi = if (heightCm != null && weightKg != null) {
        BodyComposition.bmi(weightKg, heightCm)
    } else {
        null
    }

    val weights = history.map { it.weightKg }
    val trend = BodyComposition.trend(weights)
    val weekly = BodyComposition.weeklyChangeKg(weights)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        Text(
            "Body",
            style = MaterialTheme.typography.headlineSmall,
            color = MiWhoopColors.OnSurface,
        )

        if (heightCm == null) {
            HeightPrompt { viewModel.setHeightCm(it) }
        } else {
            BmiCard(bmi = bmi, heightCm = heightCm, weightKg = weightKg)
        }

        WeightCard(
            currentKg = weightKg,
            trendKg = trend,
            weeklyKg = weekly,
            entryCount = history.size,
            onLog = { viewModel.logWeight(it) },
        )

        WeeklyVolumeCard(viewModel)

        if (history.size >= 2) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "WEIGHT, LAST 90 DAYS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MiWhoopColors.RecoveryGreen,
                    )
                    Spacer(Modifier.height(12.dp))
                    WeightLine(weights)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * Weekly hard sets per muscle, counting indirect work fractionally.
 *
 * Deliberately not drawn as a box to stay inside. The dose-response is a square-root curve with
 * diminishing returns and no clear plateau, so there is a minimum worth clearing and no ceiling
 * to be scolded for crossing. See docs/evidence.md section 1.
 */
@Composable
private fun WeeklyVolumeCard(viewModel: MainViewModel) {
    val volume by viewModel.weeklyVolume.collectAsStateWithLifecycle()

    Card(
        colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    "HARD SETS THIS WEEK",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.Strain,
                )
                Text(
                    "indirect work counts half",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.Faint,
                )
            }
            Spacer(Modifier.height(12.dp))

            if (volume.isEmpty()) {
                Text(
                    "Nothing logged this week. Sets appear here as soon as you train.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MiWhoopColors.Faint,
                )
                return@Column
            }

            val scale = 24.0
            volume.entries
                .sortedByDescending { it.value }
                .forEach { (muscle, sets) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            muscle.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MiWhoopColors.Muted,
                            modifier = Modifier.width(78.dp),
                        )
                        Box(
                            Modifier
                                .weight(1f)
                                .height(10.dp)
                                .clip(RoundedCornerShape(3.dp)),
                        ) {
                            Canvas(Modifier.fillMaxWidth().height(10.dp)) {
                                drawRect(MiWhoopColors.SurfaceRaised)
                                // the productive region, open-ended on the right
                                drawRect(
                                    color = Color(0xFF1D2836),
                                    topLeft = Offset(size.width * (10f / scale.toFloat()), 0f),
                                    size = androidx.compose.ui.geometry.Size(
                                        size.width * (1f - 10f / scale.toFloat()),
                                        size.height,
                                    ),
                                )
                                val fraction = (sets / scale).coerceIn(0.0, 1.0).toFloat()
                                drawRect(
                                    color = if (sets < 4) {
                                        MiWhoopColors.RecoveryYellow
                                    } else {
                                        MiWhoopColors.Strain
                                    },
                                    size = androidx.compose.ui.geometry.Size(
                                        size.width * fraction,
                                        size.height,
                                    ),
                                )
                                // minimum effective dose marker
                                val markerX = size.width * (4f / scale.toFloat())
                                drawRect(
                                    color = MiWhoopColors.OnSurface,
                                    topLeft = Offset(markerX, 0f),
                                    size = androidx.compose.ui.geometry.Size(1.5f, size.height),
                                )
                            }
                        }
                        Text(
                            if (sets % 1.0 == 0.0) sets.roundToInt().toString()
                            else String.format(Locale.US, "%.1f", sets),
                            style = MaterialTheme.typography.bodySmall,
                            color = MiWhoopColors.OnSurface,
                            modifier = Modifier.width(34.dp),
                        )
                    }
                }

            Spacer(Modifier.height(8.dp))
            Text(
                "The line marks the minimum worth clearing. More keeps helping with diminishing " +
                    "returns, so there is no upper limit drawn here.",
                style = MaterialTheme.typography.bodySmall,
                color = MiWhoopColors.Faint,
            )
        }
    }
}

@Composable
private fun HeightPrompt(onSet: (Double) -> Unit) {
    var height by remember { mutableStateOf("") }
    Card(
        colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "How tall are you?",
                style = MaterialTheme.typography.titleMedium,
                color = MiWhoopColors.OnSurface,
            )
            Text(
                "Needed for BMI. Without it the number would be a guess, so it stays hidden.",
                style = MaterialTheme.typography.bodySmall,
                color = MiWhoopColors.Muted,
            )
            OutlinedTextField(
                value = height,
                onValueChange = { height = it },
                label = { Text("Height (cm)") },
                singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                ),
                colors = bodyFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { height.toDoubleOrNull()?.let(onSet) },
                enabled = (height.toDoubleOrNull() ?: 0.0) in 100.0..250.0,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MiWhoopColors.Strain,
                    contentColor = MiWhoopColors.Background,
                    disabledContainerColor = MiWhoopColors.SurfaceRaised,
                    disabledContentColor = MiWhoopColors.Faint,
                ),
            ) {
                Text("Save height")
            }
        }
    }
}

@Composable
private fun BmiCard(bmi: Double?, heightCm: Double, weightKg: Double?) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "BODY MASS INDEX",
                style = MaterialTheme.typography.labelSmall,
                color = MiWhoopColors.RecoveryGreen,
            )
            Spacer(Modifier.height(10.dp))

            if (bmi == null) {
                Text(
                    "Log a weight to see your BMI.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MiWhoopColors.Muted,
                )
                return@Column
            }

            val band = BmiBand.of(bmi)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    BodyComposition.format(bmi),
                    style = MaterialTheme.typography.displayMedium,
                    color = colourFor(band),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    band.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = colourFor(band),
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }

            Spacer(Modifier.height(14.dp))
            BmiScale(bmi)
            Spacer(Modifier.height(16.dp))

            BodyComposition.healthyWeightRange(heightCm)?.let { range ->
                StatRow(
                    "Healthy range for ${heightCm.roundToInt()} cm",
                    String.format(
                        Locale.US, "%.0f–%.0f kg", range.start, range.endInclusive,
                    ),
                )
            }
            weightKg?.let {
                StatRow("Current weight", String.format(Locale.US, "%.1f kg", it))
            }

            Spacer(Modifier.height(6.dp))
            Text(
                "BMI ignores how much of your weight is muscle, so it reads high for lifters. " +
                    "Treat it as one coarse marker, not a verdict.",
                style = MaterialTheme.typography.bodySmall,
                color = MiWhoopColors.Faint,
            )
        }
    }
}

/** The four bands drawn to scale from 15 to 35, with a marker where the user sits. */
@Composable
private fun BmiScale(bmi: Double) {
    val low = 15.0
    val high = 35.0
    val fraction = ((bmi - low) / (high - low)).coerceIn(0.0, 1.0).toFloat()

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp)),
        ) {
            // widths proportional to each band's span across 15..35
            listOf(
                colourFor(BmiBand.UNDERWEIGHT) to 3.5f,
                colourFor(BmiBand.HEALTHY) to 6.5f,
                colourFor(BmiBand.OVERWEIGHT) to 5f,
                colourFor(BmiBand.OBESE) to 5f,
            ).forEach { (colour, span) ->
                Box(Modifier.weight(span).height(12.dp)) {
                    Canvas(Modifier.fillMaxWidth().height(12.dp)) { drawRect(colour) }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(10.dp),
        ) {
            val x = size.width * fraction
            val path = Path().apply {
                moveTo(x, 0f)
                lineTo(x - 6f, 10f)
                lineTo(x + 6f, 10f)
                close()
            }
            drawPath(path, MiWhoopColors.OnSurface)
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf("15", "18.5", "25", "30", "35").forEach {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.Faint,
                )
            }
        }
    }
}

@Composable
private fun WeightCard(
    currentKg: Double?,
    trendKg: Double?,
    weeklyKg: Double?,
    entryCount: Int,
    onLog: (Double) -> Unit,
) {
    var entry by remember { mutableStateOf("") }
    Card(
        colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "WEIGHT",
                style = MaterialTheme.typography.labelSmall,
                color = MiWhoopColors.RecoveryGreen,
            )
            Spacer(Modifier.height(8.dp))
            StatRow(
                "Latest",
                currentKg?.let { String.format(Locale.US, "%.1f kg", it) } ?: "--",
            )
            StatRow(
                "7-day trend",
                trendKg?.let { String.format(Locale.US, "%.1f kg", it) } ?: "needs more entries",
            )
            StatRow(
                "Change per week",
                weeklyKg?.let { String.format(Locale.US, "%+.2f kg", it) }
                    ?: "needs 14 days of entries",
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (entryCount < 14) {
                    "Daily weight swings on water and food. The trend is the number to read, " +
                        "and it needs a couple of weeks before it means anything."
                } else {
                    "Read the trend, not today's entry."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MiWhoopColors.Faint,
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = entry,
                    onValueChange = { entry = it },
                    label = { Text("Today's weight (kg)") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                    ),
                    colors = bodyFieldColors(),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                Button(
                    onClick = {
                        entry.toDoubleOrNull()?.let { onLog(it); entry = "" }
                    },
                    enabled = (entry.toDoubleOrNull() ?: 0.0) in 20.0..300.0,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MiWhoopColors.Strain,
                        contentColor = MiWhoopColors.Background,
                        disabledContainerColor = MiWhoopColors.SurfaceRaised,
                        disabledContentColor = MiWhoopColors.Faint,
                    ),
                ) {
                    Text("Log")
                }
            }
        }
    }
}

@Composable
private fun WeightLine(weights: List<Double>) {
    val min = (weights.minOrNull() ?: 0.0) - 0.5
    val max = (weights.maxOrNull() ?: 1.0) + 0.5
    val span = (max - min).coerceAtLeast(0.1)

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(96.dp),
    ) {
        if (weights.size < 2) return@Canvas
        val stepX = size.width / (weights.size - 1)
        val path = Path()
        weights.forEachIndexed { index, value ->
            val x = stepX * index
            val y = size.height * (1f - ((value - min) / span).toFloat())
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = MiWhoopColors.RecoveryGreen,
            style = Stroke(width = 3f, cap = StrokeCap.Round),
        )
        val lastX = stepX * (weights.size - 1)
        val lastY = size.height * (1f - ((weights.last() - min) / span).toFloat())
        drawCircle(MiWhoopColors.RecoveryGreen, radius = 6f, center = Offset(lastX, lastY))
    }
}

@Composable
private fun bodyFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MiWhoopColors.Strain,
    unfocusedBorderColor = MiWhoopColors.Outline,
    focusedTextColor = MiWhoopColors.OnSurface,
    unfocusedTextColor = MiWhoopColors.OnSurface,
    focusedLabelColor = MiWhoopColors.Strain,
    unfocusedLabelColor = MiWhoopColors.Muted,
    cursorColor = MiWhoopColors.Strain,
)
