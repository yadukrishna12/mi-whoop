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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miwhoop.data.LoggedSetEntity
import com.miwhoop.data.PlannedExercise
import com.miwhoop.data.ProgramDayEntity
import com.miwhoop.data.SplitTemplates
import com.miwhoop.metrics.Effort
import com.miwhoop.metrics.SetRecord
import com.miwhoop.metrics.Volume
import com.miwhoop.metrics.formatWeight
import com.miwhoop.ui.theme.MiWhoopColors
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TrainScreen(viewModel: MainViewModel) {
    val program by viewModel.activeProgram.collectAsStateWithLifecycle()
    val days by viewModel.programDays.collectAsStateWithLifecycle()
    val session by viewModel.openSession.collectAsStateWithLifecycle()
    val sets by viewModel.sessionSets.collectAsStateWithLifecycle()
    val planned by viewModel.plannedExercises.collectAsStateWithLifecycle()
    val targets by viewModel.progressionTargets.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(16.dp))

        when {
            program == null -> SplitPicker { viewModel.chooseTemplate(it) }

            session != null -> ActiveSession(
                label = session!!.label,
                planned = planned,
                sets = sets,
                targets = targets,
                onLog = { id, w, r, rir -> viewModel.logSet(id, w, r, rir) },
                onDeleteSet = { viewModel.deleteSet(it) },
                onFinish = { viewModel.finishSession() },
            )

            else -> DayList(
                programName = program!!.name,
                days = days,
                onStart = { viewModel.startSession(it) },
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SplitPicker(onChoose: (String) -> Unit) {
    Text(
        "Choose your split",
        style = MaterialTheme.typography.headlineSmall,
        color = MiWhoopColors.OnSurface,
    )
    Text(
        "Every one of these is editable afterwards. They exist so you do not start from an " +
            "empty screen, not because any one of them is uniquely correct.",
        style = MaterialTheme.typography.bodySmall,
        color = MiWhoopColors.Muted,
    )
    Spacer(Modifier.height(4.dp))
    SplitTemplates.all.forEach { template ->
        Card(
            colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onChoose(template.key) },
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        template.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MiWhoopColors.OnSurface,
                    )
                    Text(
                        "${template.daysPerWeek} days",
                        style = MaterialTheme.typography.labelSmall,
                        color = MiWhoopColors.Strain,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    template.suitedTo,
                    style = MaterialTheme.typography.bodySmall,
                    color = MiWhoopColors.Muted,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    template.days.joinToString(" · ") { it.label },
                    style = MaterialTheme.typography.bodySmall,
                    color = MiWhoopColors.Faint,
                )
            }
        }
    }
}

@Composable
private fun DayList(
    programName: String,
    days: List<ProgramDayEntity>,
    onStart: (ProgramDayEntity) -> Unit,
) {
    Text(
        programName,
        style = MaterialTheme.typography.headlineSmall,
        color = MiWhoopColors.OnSurface,
    )
    Text(
        "Pick today's session.",
        style = MaterialTheme.typography.bodySmall,
        color = MiWhoopColors.Muted,
    )
    Spacer(Modifier.height(4.dp))
    days.forEach { day ->
        Card(
            colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    day.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MiWhoopColors.OnSurface,
                )
                Button(
                    onClick = { onStart(day) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MiWhoopColors.Strain,
                        contentColor = MiWhoopColors.Background,
                    ),
                ) {
                    Text("Start")
                }
            }
        }
    }
}

@Composable
private fun ActiveSession(
    label: String,
    planned: List<PlannedExercise>,
    sets: List<LoggedSetEntity>,
    targets: Map<String, com.miwhoop.metrics.ProgressionTarget>,
    onLog: (String, Double, Int, Int?) -> Unit,
    onDeleteSet: (Long) -> Unit,
    onFinish: () -> Unit,
) {
    val records = sets.map { SetRecord(it.exerciseId, it.weightKg, it.reps, it.rir) }
    val hardSets = sets.count { Effort.isHardSet(it.rir) }

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(
                label,
                style = MaterialTheme.typography.headlineSmall,
                color = MiWhoopColors.OnSurface,
            )
            Text(
                "$hardSets hard sets · ${Volume.load(records).roundToInt()} kg volume",
                style = MaterialTheme.typography.bodySmall,
                color = MiWhoopColors.Muted,
            )
        }
        TextButton(onClick = onFinish) {
            Text("Finish", color = MiWhoopColors.Strain)
        }
    }

    planned.forEach { item ->
        ExerciseCard(
            item = item,
            logged = sets.filter { it.exerciseId == item.exercise.id },
            target = targets[item.exercise.id],
            onLog = { w, r, rir -> onLog(item.exercise.id, w, r, rir) },
            onDeleteSet = onDeleteSet,
        )
    }

    if (planned.isEmpty()) {
        Text(
            "This session has no exercises planned.",
            style = MaterialTheme.typography.bodySmall,
            color = MiWhoopColors.Faint,
        )
    }
}

@Composable
private fun ExerciseCard(
    item: PlannedExercise,
    logged: List<LoggedSetEntity>,
    target: com.miwhoop.metrics.ProgressionTarget?,
    onLog: (Double, Int, Int?) -> Unit,
    onDeleteSet: (Long) -> Unit,
) {
    var weight by remember(item.exercise.id) {
        mutableStateOf(target?.weightKg?.let { formatPlain(it) } ?: "")
    }
    var reps by remember(item.exercise.id) { mutableStateOf(target?.reps?.toString() ?: "") }
    var rir by remember(item.exercise.id) { mutableStateOf("") }

    val plan = item.planned
    Card(
        colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    item.exercise.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MiWhoopColors.OnSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${logged.size} of ${plan.targetSets}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.Muted,
                )
            }
            Text(
                "${plan.targetSets} × ${plan.repLow}–${plan.repHigh} @ RIR ${plan.targetRir}",
                style = MaterialTheme.typography.bodySmall,
                color = MiWhoopColors.Faint,
            )

            // The point of the screen: beat last time, stated as a number.
            target?.let {
                Spacer(Modifier.height(10.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = MiWhoopColors.SurfaceRaised),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        it.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MiWhoopColors.RecoveryGreen,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            if (logged.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                logged.forEach { set ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onDeleteSet(set.id) }
                            .padding(vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "Set ${set.setIndex + 1}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MiWhoopColors.Muted,
                        )
                        Text(
                            buildString {
                                append("${formatWeight(set.weightKg)} × ${set.reps}")
                                set.rir?.let { append("  ·  RIR $it") }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MiWhoopColors.OnSurface,
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                NumberBox("kg", weight, { weight = it }, Modifier.weight(1.2f))
                Spacer(Modifier.width(8.dp))
                NumberBox("reps", reps, { reps = it }, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                NumberBox("RIR", rir, { rir = it }, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        val w = weight.toDoubleOrNull() ?: 0.0
                        val r = reps.toIntOrNull() ?: 0
                        onLog(w, r, rir.toIntOrNull())
                        rir = ""
                    },
                    enabled = (reps.toIntOrNull() ?: 0) > 0,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MiWhoopColors.Strain,
                        contentColor = MiWhoopColors.Background,
                        disabledContainerColor = MiWhoopColors.SurfaceRaised,
                        disabledContentColor = MiWhoopColors.Faint,
                    ),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 14.dp,
                        vertical = 8.dp,
                    ),
                ) {
                    Text("Log")
                }
            }
            Text(
                "RIR is optional — leave it blank if you did not track it.",
                style = MaterialTheme.typography.labelSmall,
                color = MiWhoopColors.Faint,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun NumberBox(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = KeyboardType.Decimal,
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MiWhoopColors.Strain,
            unfocusedBorderColor = MiWhoopColors.Outline,
            focusedTextColor = MiWhoopColors.OnSurface,
            unfocusedTextColor = MiWhoopColors.OnSurface,
            focusedLabelColor = MiWhoopColors.Strain,
            unfocusedLabelColor = MiWhoopColors.Muted,
            cursorColor = MiWhoopColors.Strain,
        ),
        modifier = modifier,
    )
}

private fun formatPlain(kg: Double): String =
    if (kg % 1.0 == 0.0) kg.roundToInt().toString() else String.format(Locale.US, "%.1f", kg)
