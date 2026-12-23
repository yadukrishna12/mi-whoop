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

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miwhoop.ble.BandModel
import com.miwhoop.ble.BandPermissions
import com.miwhoop.ble.DiscoveredBand
import com.miwhoop.ble.ScanState
import com.miwhoop.data.parseAuthKey
import com.miwhoop.ui.theme.MiWhoopColors

private val MAC_PATTERN = Regex("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$")

@Composable
fun SetupScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()

    var selected by remember { mutableStateOf<DiscoveredBand?>(null) }
    var manualMac by remember { mutableStateOf("") }
    var manualEntry by remember { mutableStateOf(false) }
    var authKey by remember { mutableStateOf("") }
    var hasPermission by remember { mutableStateOf(BandPermissions.granted(context)) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        hasPermission = result.values.all { it }
        if (hasPermission) viewModel.startScan()
    }

    // Leaving setup should not leave the radio scanning.
    LaunchedEffect(Unit) { if (hasPermission) viewModel.startScan() }

    val mac = selected?.address ?: manualMac.trim()
    val model = selected?.model ?: BandModel.MI_BAND_5
    val macValid = MAC_PATTERN.matches(mac)
    val keyValid = parseAuthKey(authKey) != null
    val canSave = macValid && keyValid

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Text(
            "Find your band",
            style = MaterialTheme.typography.displayMedium,
            color = MiWhoopColors.OnSurface,
        )
        Text(
            "MiWhoop works with the Mi Smart Band 4, 5 and 6. Wake the band so it starts " +
                "advertising, and it should appear below.",
            style = MaterialTheme.typography.bodyMedium,
            color = MiWhoopColors.Muted,
        )

        if (!hasPermission) {
            PermissionPrompt { permissionLauncher.launch(BandPermissions.required) }
        } else {
            ScanSection(
                scanState = scanState,
                selected = selected,
                onSelect = { band ->
                    selected = band
                    manualEntry = false
                    viewModel.stopScan()
                },
                onRescan = { viewModel.startScan() },
            )
        }

        TextButton(onClick = { manualEntry = !manualEntry; if (manualEntry) selected = null }) {
            Text(
                if (manualEntry) "Use the scan instead" else "Enter the address manually",
                color = MiWhoopColors.Strain,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        if (manualEntry) {
            OutlinedTextField(
                value = manualMac,
                onValueChange = { manualMac = it.uppercase() },
                label = { Text("Bluetooth address") },
                placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                singleLine = true,
                isError = manualMac.isNotBlank() && !macValid,
                textStyle = TextStyle(fontFamily = FontFamily.Monospace),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    imeAction = ImeAction.Next,
                ),
                colors = fieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        OutlinedTextField(
            value = authKey,
            onValueChange = { authKey = it },
            label = { Text("Auth key") },
            placeholder = { Text("32 hex characters") },
            singleLine = true,
            isError = authKey.isNotBlank() && !keyValid,
            supportingText = {
                Text(
                    if (authKey.isNotBlank() && !keyValid) "Expected 32 hex characters"
                    else "Stored only on this phone. Never sent anywhere.",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            textStyle = TextStyle(fontFamily = FontFamily.Monospace),
            colors = fieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "WHERE THE KEY COMES FROM",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.Strain,
                )
                Text(
                    "The band will not accept a new key over the air — it only answers a " +
                        "challenge signed with the key Zepp Life already gave it. Extract that " +
                        "key from your Zepp Life account and paste it above.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MiWhoopColors.Muted,
                )
            }
        }

        // Say what this particular model cannot do, before pairing rather than after.
        Card(
            colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "ON THE ${model.displayName.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.RecoveryYellow,
                )
                model.limitations.forEach { limitation ->
                    Text(
                        "•  $limitation",
                        style = MaterialTheme.typography.bodySmall,
                        color = MiWhoopColors.Muted,
                    )
                }
            }
        }

        Button(
            onClick = { viewModel.saveBand(mac, authKey.trim(), model) { } },
            enabled = canSave,
            colors = ButtonDefaults.buttonColors(
                containerColor = MiWhoopColors.Strain,
                contentColor = MiWhoopColors.Background,
                disabledContainerColor = MiWhoopColors.SurfaceRaised,
                disabledContentColor = MiWhoopColors.Faint,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Save and connect")
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PermissionPrompt(onGrant: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MiWhoopColors.Surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Bluetooth permission needed",
                style = MaterialTheme.typography.titleMedium,
                color = MiWhoopColors.OnSurface,
            )
            Text(
                "Android needs permission before the app can look for nearby bands. " +
                    "MiWhoop never uses scan results for location.",
                style = MaterialTheme.typography.bodySmall,
                color = MiWhoopColors.Muted,
            )
            Button(
                onClick = onGrant,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MiWhoopColors.SurfaceRaised,
                    contentColor = MiWhoopColors.Strain,
                ),
            ) {
                Text("Allow Bluetooth")
            }
        }
    }
}

@Composable
private fun ScanSection(
    scanState: ScanState,
    selected: DiscoveredBand?,
    onSelect: (DiscoveredBand) -> Unit,
    onRescan: () -> Unit,
) {
    val found = when (scanState) {
        is ScanState.Scanning -> scanState.found
        is ScanState.Finished -> scanState.found
        else -> emptyList()
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (scanState is ScanState.Scanning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = MiWhoopColors.Strain,
                    )
                    Spacer(Modifier.size(10.dp))
                }
                Text(
                    when (scanState) {
                        is ScanState.Scanning -> "Searching for bands"
                        is ScanState.Finished ->
                            if (found.isEmpty()) "No bands found" else "${found.size} found"
                        is ScanState.Failed -> "Scan stopped"
                        ScanState.Idle -> "Not searching"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MiWhoopColors.Muted,
                )
            }
            if (scanState !is ScanState.Scanning) {
                TextButton(onClick = onRescan) {
                    Text(
                        "Scan again",
                        color = MiWhoopColors.Strain,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        if (scanState is ScanState.Failed) {
            Text(
                scanState.message,
                style = MaterialTheme.typography.bodySmall,
                color = MiWhoopColors.RecoveryRed,
            )
        }

        found.forEach { band ->
            BandRow(band = band, selected = band.address == selected?.address) { onSelect(band) }
        }

        if (scanState is ScanState.Finished && found.isEmpty()) {
            Text(
                "Tap the band's screen to wake it, make sure it is not mid-sync with Zepp Life, " +
                    "then scan again.",
                style = MaterialTheme.typography.bodySmall,
                color = MiWhoopColors.Faint,
            )
        }
    }
}

@Composable
private fun BandRow(band: DiscoveredBand, selected: Boolean, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MiWhoopColors.SurfaceRaised else MiWhoopColors.Surface,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    band.model.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (selected) MiWhoopColors.Strain else MiWhoopColors.OnSurface,
                )
                Text(
                    band.address,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MiWhoopColors.Faint,
                )
            }
            Text(
                when {
                    band.rssi != null -> "${band.rssi} dBm"
                    band.bonded -> "Paired"
                    else -> ""
                },
                style = MaterialTheme.typography.bodySmall,
                color = MiWhoopColors.Muted,
            )
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MiWhoopColors.Strain,
    unfocusedBorderColor = MiWhoopColors.Outline,
    focusedTextColor = MiWhoopColors.OnSurface,
    unfocusedTextColor = MiWhoopColors.OnSurface,
    focusedLabelColor = MiWhoopColors.Strain,
    unfocusedLabelColor = MiWhoopColors.Muted,
    cursorColor = MiWhoopColors.Strain,
)
