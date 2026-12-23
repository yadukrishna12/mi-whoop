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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import com.miwhoop.ble.BandModel
import com.miwhoop.data.SyncStatus
import com.miwhoop.metrics.Sex
import com.miwhoop.metrics.UserProfile
import com.miwhoop.ui.components.StatRow
import com.miwhoop.ui.theme.MiWhoopColors

@Composable
fun SettingsScreen(viewModel: MainViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val status by viewModel.syncStatus.collectAsStateWithLifecycle()
    val profile = settings?.profile ?: UserProfile()

    var age by remember(profile.age) { mutableStateOf(profile.age.toString()) }
    var sex by remember(profile.sex) { mutableStateOf(profile.sex) }
    var maxHr by remember(profile.maxHeartRateOverride) {
        mutableStateOf(profile.maxHeartRateOverride?.toString() ?: "")
    }
    var sleepNeed by remember(profile.baselineSleepNeedHours) {
        mutableStateOf(profile.baselineSleepNeedHours.toString())
    }
    var weight by remember(settings?.weightKg) {
        mutableStateOf((settings?.weightKg ?: 70.0).toString())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        Text(
            "Settings",
            style = MaterialTheme.typography.headlineSmall,
            color = MiWhoopColors.OnSurface,
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "YOU",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.Strain,
                )
                Spacer(Modifier.height(12.dp))

                NumberField("Age", age, { age = it })
                Spacer(Modifier.height(8.dp))

                Text(
                    "Sex",
                    style = MaterialTheme.typography.bodySmall,
                    color = MiWhoopColors.Muted,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Sex.entries.forEach { option ->
                        FilterChip(
                            selected = sex == option,
                            onClick = { sex = option },
                            label = {
                                Text(
                                    option.name.lowercase().replaceFirstChar { it.uppercase() },
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MiWhoopColors.Strain,
                                selectedLabelColor = MiWhoopColors.Background,
                                containerColor = MiWhoopColors.SurfaceRaised,
                                labelColor = MiWhoopColors.Muted,
                            ),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                NumberField("Weight (kg)", weight, { weight = it })
                Spacer(Modifier.height(8.dp))
                NumberField("Sleep need (hours)", sleepNeed, { sleepNeed = it })
                Spacer(Modifier.height(8.dp))
                NumberField(
                    "Max heart rate (blank to estimate)",
                    maxHr,
                    { maxHr = it },
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Estimated as 211 - 0.64 x age = ${UserProfile(age = age.toIntOrNull() ?: 30).maxHeartRate} bpm",
                    style = MaterialTheme.typography.bodySmall,
                    color = MiWhoopColors.Faint,
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        viewModel.saveProfile(
                            UserProfile(
                                age = age.toIntOrNull() ?: 30,
                                sex = sex,
                                maxHeartRateOverride = maxHr.toIntOrNull(),
                                baselineSleepNeedHours = sleepNeed.toDoubleOrNull() ?: 8.0,
                            ),
                            weight.toDoubleOrNull() ?: 70.0,
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MiWhoopColors.Strain,
                        contentColor = MiWhoopColors.Background,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Save and recompute")
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "BAND",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.Strain,
                )
                Spacer(Modifier.height(8.dp))
                StatRow("Band", settings?.model?.displayName ?: "--")
                StatRow("Address", settings?.macAddress ?: "--")
                StatRow("Auth key", if (settings?.authKeyBytes != null) "Stored" else "Missing")
                StatRow("Background HR", "every ${settings?.periodicHrMinutes ?: 1} min")
                // The default protects the vendor app's data; turning it off is a deliberate act.
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            "Keep data on the band",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MiWhoopColors.Muted,
                        )
                        Text(
                            if (settings?.keepDataOnBand != false) {
                                "Zepp Life can still read it. Costs a little sync time."
                            } else {
                                "The band discards data once synced — Zepp Life will miss it."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MiWhoopColors.Faint,
                        )
                    }
                    Switch(
                        checked = settings?.keepDataOnBand != false,
                        onCheckedChange = { viewModel.setKeepDataOnBand(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MiWhoopColors.Background,
                            checkedTrackColor = MiWhoopColors.Strain,
                            uncheckedThumbColor = MiWhoopColors.Muted,
                            uncheckedTrackColor = MiWhoopColors.SurfaceRaised,
                        ),
                    )
                }
                StatRow(
                    "Last sync",
                    when (val s = status) {
                        is SyncStatus.Success ->
                            "${s.activityMinutes} min of activity" +
                                (s.batteryPercent?.let { ", battery $it%" } ?: "")
                        is SyncStatus.Failed -> s.message
                        is SyncStatus.Running -> s.step
                        SyncStatus.Idle -> "--"
                    },
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { viewModel.syncNow() },
                    enabled = status !is SyncStatus.Running,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MiWhoopColors.SurfaceRaised,
                        contentColor = MiWhoopColors.Strain,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Sync now")
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { viewModel.forgetBand() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MiWhoopColors.SurfaceRaised,
                        contentColor = MiWhoopColors.RecoveryRed,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Forget band")
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "WHAT THIS BAND CANNOT DO",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.RecoveryYellow,
                )
                // Read off the paired model, so a Band 4 owner is told about its own gaps.
                (settings?.model ?: BandModel.MI_BAND_5).limitations.forEach { limitation ->
                    Text(
                        "\u2022  " + limitation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MiWhoopColors.Muted,
                    )
                }
                if (settings?.model?.hasHrvProxy == true) {
                    Text(
                        "The HRV index comes from the band's own stress score. Useful as a trend " +
                            "against your own baseline, not as a clinical number.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MiWhoopColors.Muted,
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun NumberField(label: String, value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = KeyboardType.Number,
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
        modifier = Modifier.fillMaxWidth(),
    )
}
