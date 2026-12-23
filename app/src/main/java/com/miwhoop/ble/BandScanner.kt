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
package com.miwhoop.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import android.util.Log
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

private const val TAG = "BandScanner"

/** A band the scan turned up, already identified down to the model. */
data class DiscoveredBand(
    val address: String,
    val name: String,
    val model: BandModel,
    /** Signal strength in dBm; null for a paired band we listed without seeing an advert. */
    val rssi: Int?,
    /** Already paired at the OS level — usually means Zepp Life has had hold of it. */
    val bonded: Boolean,
)

sealed interface ScanState {
    data object Idle : ScanState
    data class Scanning(val found: List<DiscoveredBand>) : ScanState
    data class Finished(val found: List<DiscoveredBand>) : ScanState
    data class Failed(val message: String) : ScanState
}

/**
 * Finds nearby Mi Bands and works out which model each one is.
 *
 * The band advertises the Huami service and its product name, so a scan gives us both the address
 * and the model without asking the user for either. Already-paired bands are listed up front,
 * because a band currently held by Zepp Life may not be advertising at all.
 *
 * Callers must hold BLUETOOTH_SCAN and BLUETOOTH_CONNECT (API 31+), or ACCESS_FINE_LOCATION below
 * that. [hasScanPermission] checks for exactly those.
 */
@SuppressLint("MissingPermission")
class BandScanner(private val context: Context) {

    private fun adapter() = context.getSystemService(BluetoothManager::class.java)?.adapter

    /** Paired bands, listed before the radio scan returns anything. */
    fun bondedBands(): List<DiscoveredBand> =
        runCatching {
            adapter()?.bondedDevices.orEmpty().mapNotNull { device ->
                val name = device.name ?: return@mapNotNull null
                val model = BandModel.fromAdvertisedName(name) ?: return@mapNotNull null
                DiscoveredBand(
                    address = device.address,
                    name = name,
                    model = model,
                    rssi = null,
                    bonded = true,
                )
            }
        }.onFailure { Log.w(TAG, "could not read bonded devices", it) }
            .getOrDefault(emptyList())

    /**
     * Emits a growing list of bands until [timeoutMs] elapses or the flow is cancelled.
     *
     * Filters are OR'd: anything advertising the Huami service, plus anything advertising one of
     * the product names. Results that do not resolve to a known model are dropped, so other
     * fee0 devices never reach the UI.
     */
    fun scan(timeoutMs: Long = 12_000): Flow<ScanState> = callbackFlow {
        val adapter = adapter()
        if (adapter == null) {
            trySend(ScanState.Failed("This device has no Bluetooth adapter"))
            close(); return@callbackFlow
        }
        if (!adapter.isEnabled) {
            trySend(ScanState.Failed("Bluetooth is off"))
            close(); return@callbackFlow
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            trySend(ScanState.Failed("Bluetooth LE scanning is unavailable"))
            close(); return@callbackFlow
        }

        // Keyed by address so repeated adverts update rather than duplicate.
        val found = LinkedHashMap<String, DiscoveredBand>()
        bondedBands().forEach { found[it.address] = it }
        trySend(ScanState.Scanning(found.values.toList()))

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName
                    ?: runCatching { result.device.name }.getOrNull()
                    ?: return
                val model = BandModel.fromAdvertisedName(name) ?: return
                val address = result.device.address
                found[address] = DiscoveredBand(
                    address = address,
                    name = name,
                    model = model,
                    rssi = result.rssi,
                    bonded = found[address]?.bonded ?: false,
                )
                trySend(ScanState.Scanning(found.values.toList()))
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { onScanResult(ScanSettings.CALLBACK_TYPE_ALL_MATCHES, it) }
            }

            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "scan failed with code $errorCode")
                trySend(ScanState.Failed(describeScanFailure(errorCode)))
                close()
            }
        }

        val filters = buildList {
            add(
                ScanFilter.Builder()
                    .setServiceUuid(ParcelUuid(HuamiProtocol.SERVICE_MIBAND))
                    .build(),
            )
            BandModel.entries.forEach { model ->
                add(ScanFilter.Builder().setDeviceName(model.advertisedName).build())
            }
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        try {
            scanner.startScan(filters, settings, callback)
        } catch (e: SecurityException) {
            trySend(ScanState.Failed("Bluetooth permission was not granted"))
            close(); return@callbackFlow
        }

        val timer = launch {
            delay(timeoutMs)
            trySend(ScanState.Finished(found.values.toList()))
            close()
        }

        awaitClose {
            timer.cancel()
            runCatching { scanner.stopScan(callback) }
        }
    }

    private fun describeScanFailure(errorCode: Int): String = when (errorCode) {
        SCAN_FAILED_ALREADY_STARTED -> "A scan is already running"
        SCAN_FAILED_APPLICATION_REGISTRATION_FAILED -> "Android refused the scan registration"
        SCAN_FAILED_FEATURE_UNSUPPORTED -> "This phone does not support the scan settings used"
        SCAN_FAILED_INTERNAL_ERROR -> "Bluetooth reported an internal error"
        else -> "Scan failed (code $errorCode)"
    }

    private companion object {
        const val SCAN_FAILED_ALREADY_STARTED = 1
        const val SCAN_FAILED_APPLICATION_REGISTRATION_FAILED = 2
        const val SCAN_FAILED_INTERNAL_ERROR = 3
        const val SCAN_FAILED_FEATURE_UNSUPPORTED = 4
    }
}
