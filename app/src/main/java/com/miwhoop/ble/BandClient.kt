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
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

private const val TAG = "BandClient"

enum class BandState { DISCONNECTED, CONNECTING, DISCOVERING, AUTHENTICATING, READY, FAILED }

class BandException(message: String) : Exception(message)

/**
 * A single GATT connection to a Mi Smart Band 5.
 *
 * The Android GATT stack only tolerates one outstanding operation at a time, so every
 * read/write/descriptor-write runs under [opMutex] and suspends on a [CompletableDeferred] that
 * the callback completes. Notifications bypass that and land on [notifications].
 */
@SuppressLint("MissingPermission")
class BandClient(
    private val context: Context,
    private val address: String,
    private val authKey: ByteArray,
) {
    init {
        require(authKey.size == 16) { "auth key must be 16 bytes, was ${authKey.size}" }
    }

    private val _state = MutableStateFlow(BandState.DISCONNECTED)
    val state: StateFlow<BandState> = _state.asStateFlow()

    private val _notifications = MutableSharedFlow<Pair<UUID, ByteArray>>(extraBufferCapacity = 512)
    val notifications = _notifications.asSharedFlow()

    private var gatt: BluetoothGatt? = null
    private val opMutex = Mutex()
    private var pendingOp: CompletableDeferred<ByteArray>? = null
    private var connectionEvents = Channel<Int>(Channel.CONFLATED)

    /** Notifications that arrived for a characteristic we are actively waiting on. */
    private val authInbox = Channel<ByteArray>(Channel.BUFFERED)
    internal val controlInbox = Channel<ByteArray>(Channel.BUFFERED)
    internal val dataInbox = Channel<ByteArray>(Channel.UNLIMITED)
    private val hrInbox = Channel<ByteArray>(Channel.CONFLATED)

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            Log.d(TAG, "connection state=$newState status=$status")
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> connectionEvents.trySend(status)
                BluetoothProfile.STATE_DISCONNECTED -> {
                    _state.value = BandState.DISCONNECTED
                    failPending("disconnected")
                    connectionEvents.trySend(-1)
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            connectionEvents.trySend(status)
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            Log.d(TAG, "mtu=$mtu status=$status")
            completePending(ByteArray(0))
        }

        override fun onCharacteristicWrite(
            g: BluetoothGatt,
            c: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) completePending(ByteArray(0))
            else failPending("write to ${c.uuid} failed with status $status")
        }

        override fun onDescriptorWrite(
            g: BluetoothGatt,
            d: BluetoothGattDescriptor,
            status: Int,
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) completePending(ByteArray(0))
            else failPending("descriptor write failed with status $status")
        }

        // API 33+
        override fun onCharacteristicRead(
            g: BluetoothGatt,
            c: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) completePending(value)
            else failPending("read of ${c.uuid} failed with status $status")
        }

        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(
            g: BluetoothGatt,
            c: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            if (status == BluetoothGatt.GATT_SUCCESS) completePending(c.value ?: ByteArray(0))
            else failPending("read of ${c.uuid} failed with status $status")
        }

        // API 33+
        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            c: BluetoothGattCharacteristic,
            value: ByteArray,
        ) = dispatchNotification(c.uuid, value)

        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            c: BluetoothGattCharacteristic,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            dispatchNotification(c.uuid, c.value ?: return)
        }
    }

    private fun dispatchNotification(uuid: UUID, value: ByteArray) {
        _notifications.tryEmit(uuid to value)
        when (uuid) {
            HuamiProtocol.CHAR_AUTH -> authInbox.trySend(value)
            HuamiProtocol.CHAR_ACTIVITY_CONTROL -> controlInbox.trySend(value)
            HuamiProtocol.CHAR_ACTIVITY_DATA -> dataInbox.trySend(value)
            HuamiProtocol.CHAR_HR_MEASUREMENT -> hrInbox.trySend(value)
        }
    }

    private fun completePending(value: ByteArray) {
        pendingOp?.complete(value)
    }

    private fun failPending(reason: String) {
        pendingOp?.completeExceptionally(BandException(reason))
    }

    // --- Connection ---------------------------------------------------------------------------

    suspend fun connect() {
        val manager = context.getSystemService(BluetoothManager::class.java)
            ?: throw BandException("Bluetooth unavailable on this device")
        val adapter = manager.adapter ?: throw BandException("No Bluetooth adapter")
        if (!adapter.isEnabled) throw BandException("Bluetooth is off")

        val device = adapter.getRemoteDevice(address)
        _state.value = BandState.CONNECTING
        connectionEvents = Channel(Channel.CONFLATED)

        gatt = device.connectGatt(context, false, callback, android.bluetooth.BluetoothDevice.TRANSPORT_LE)

        val status = withTimeout(20_000) { connectionEvents.receive() }
        if (status != BluetoothGatt.GATT_SUCCESS) {
            _state.value = BandState.FAILED
            throw BandException("Connect failed with status $status")
        }

        _state.value = BandState.DISCOVERING
        // The band is flaky if services are discovered the instant the link comes up.
        kotlinx.coroutines.delay(600)
        if (gatt?.discoverServices() != true) throw BandException("discoverServices() refused")
        val discovery = withTimeout(20_000) { connectionEvents.receive() }
        if (discovery != BluetoothGatt.GATT_SUCCESS) {
            _state.value = BandState.FAILED
            throw BandException("Service discovery failed with status $discovery")
        }

        runCatching { requestMtu(247) }
    }

    fun close() {
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
        _state.value = BandState.DISCONNECTED
    }

    // --- Primitive operations -----------------------------------------------------------------

    private fun characteristic(service: UUID, char: UUID): BluetoothGattCharacteristic =
        gatt?.getService(service)?.getCharacteristic(char)
            ?: throw BandException("Characteristic $char not found in service $service")

    private suspend fun op(timeoutMs: Long = 10_000, block: () -> Unit): ByteArray =
        opMutex.withLock {
            val deferred = CompletableDeferred<ByteArray>()
            pendingOp = deferred
            try {
                block()
                withTimeout(timeoutMs) { deferred.await() }
            } catch (e: TimeoutCancellationException) {
                throw BandException("GATT operation timed out")
            } finally {
                pendingOp = null
            }
        }

    private suspend fun requestMtu(mtu: Int) = op {
        gatt?.requestMtu(mtu)
    }

    @Suppress("DEPRECATION")
    suspend fun write(service: UUID, char: UUID, value: ByteArray, withResponse: Boolean = true) {
        val c = characteristic(service, char)
        // Honour what the characteristic actually advertises. Forcing write-with-response on a
        // characteristic that only supports write-without-response makes the band answer
        // GATT_REQUEST_NOT_SUPPORTED (6), which is a rejection of the procedure, not the data.
        val canWriteWithResponse =
            c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0
        val canWriteNoResponse =
            c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0
        val type = when {
            withResponse && canWriteWithResponse -> BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            canWriteNoResponse -> BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            canWriteWithResponse -> BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            else -> BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }
        Log.d(
            TAG,
            "write $char props=0x%02x withResponse=%b type=%d len=%d"
                .format(c.properties, withResponse, type, value.size),
        )
        op {
            val g = gatt ?: throw BandException("Not connected")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val rc = g.writeCharacteristic(c, value, type)
                if (rc != BluetoothStatusCodes.SUCCESS) {
                    throw BandException("writeCharacteristic($char) refused locally, code $rc")
                }
            } else {
                c.writeType = type
                c.value = value
                if (!g.writeCharacteristic(c)) {
                    throw BandException("writeCharacteristic($char) refused locally")
                }
            }
        }
    }

    suspend fun read(service: UUID, char: UUID): ByteArray {
        val c = characteristic(service, char)
        return op { gatt?.readCharacteristic(c) }
    }

    @Suppress("DEPRECATION")
    suspend fun setNotify(service: UUID, char: UUID, enable: Boolean) {
        val c = characteristic(service, char)
        val g = gatt ?: throw BandException("Not connected")
        if (!g.setCharacteristicNotification(c, enable)) {
            throw BandException("setCharacteristicNotification failed for $char")
        }
        val cccd = c.getDescriptor(HuamiProtocol.DESCRIPTOR_CCCD) ?: return
        val value = when {
            !enable -> BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
            c.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0 ->
                BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            else -> BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        }
        op {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(cccd, value)
            } else {
                cccd.value = value
                g.writeDescriptor(cccd)
            }
        }
    }

    // --- Authentication -----------------------------------------------------------------------

    /**
     * Runs the Mi Band 5 AES-ECB challenge/response.
     *
     * Note there is no "send key" step: with cryptFlags 0x80 the band refuses to learn a new key
     * over the air, so this only succeeds if [authKey] is the key Zepp Life already registered.
     * A wrong key surfaces as an explicit AUTH_FAIL rather than a timeout.
     */
    suspend fun authenticate() {
        _state.value = BandState.AUTHENTICATING
        while (authInbox.tryReceive().isSuccess) { /* drain stale frames */ }

        setNotify(HuamiProtocol.SERVICE_MIBAND2, HuamiProtocol.CHAR_AUTH, true)
        write(
            HuamiProtocol.SERVICE_MIBAND2,
            HuamiProtocol.CHAR_AUTH,
            HuamiProtocol.requestRandomNumber(),
        )

        Log.d(TAG, "auth: challenge requested")
        val challenge = withTimeout(10_000) { authInbox.receive() }
        Log.d(TAG, "auth: challenge frame ${challenge.toHex()}")
        if (challenge.size < 19 ||
            challenge[0] != HuamiProtocol.AUTH_RESPONSE ||
            (challenge[1].toInt() and 0x0f).toByte() != HuamiProtocol.AUTH_REQUEST_RANDOM ||
            challenge[2] != HuamiProtocol.AUTH_SUCCESS
        ) {
            _state.value = BandState.FAILED
            throw BandException("Unexpected challenge frame: ${challenge.toHex()}")
        }

        val random = challenge.copyOfRange(3, 19)
        val encrypted = encrypt(random)
        write(
            HuamiProtocol.SERVICE_MIBAND2,
            HuamiProtocol.CHAR_AUTH,
            HuamiProtocol.sendEncrypted(encrypted),
        )

        Log.d(TAG, "auth: encrypted response sent")
        val result = withTimeout(10_000) { authInbox.receive() }
        Log.d(TAG, "auth: result frame ${result.toHex()}")
        val isSendEncrypted = (result[1].toInt() and 0x0f).toByte() == HuamiProtocol.AUTH_SEND_ENCRYPTED
        when {
            result[0] == HuamiProtocol.AUTH_RESPONSE && isSendEncrypted &&
                result[2] == HuamiProtocol.AUTH_SUCCESS -> _state.value = BandState.READY

            result[0] == HuamiProtocol.AUTH_RESPONSE && isSendEncrypted &&
                result[2] == HuamiProtocol.AUTH_FAIL -> {
                _state.value = BandState.FAILED
                throw BandException("Band rejected the auth key. Check the key matches this band.")
            }

            else -> {
                _state.value = BandState.FAILED
                throw BandException("Unexpected auth result: ${result.toHex()}")
            }
        }
    }

    private fun encrypt(challenge: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(authKey, "AES"))
        return cipher.doFinal(challenge)
    }

    // --- Device info --------------------------------------------------------------------------

    /** Battery percentage, 0..100. Byte 1 of the battery characteristic. */
    suspend fun readBattery(): Int {
        val raw = read(HuamiProtocol.SERVICE_MIBAND, HuamiProtocol.CHAR_BATTERY)
        if (raw.size < 2) throw BandException("Short battery payload: ${raw.toHex()}")
        return raw[1].toInt() and 0xff
    }

    /** Steps so far today, from the realtime-steps characteristic (uint32 at offset 1). */
    suspend fun readRealtimeSteps(): Int {
        val raw = read(HuamiProtocol.SERVICE_MIBAND, HuamiProtocol.CHAR_REALTIME_STEPS)
        if (raw.size < 5) throw BandException("Short steps payload: ${raw.toHex()}")
        return HuamiProtocol.uint32(raw, 1)
    }

    // --- Heart rate ---------------------------------------------------------------------------

    /** Tells the band how often to sample HR in the background. 1 minute = densest supported. */
    suspend fun setPeriodicHrInterval(minutes: Int) {
        write(
            HuamiProtocol.SERVICE_HEART_RATE,
            HuamiProtocol.CHAR_HR_CONTROL_POINT,
            HuamiProtocol.periodicHrInterval(minutes),
        )
    }

    suspend fun setSleepHrMeasurement(enabled: Boolean) {
        write(
            HuamiProtocol.SERVICE_HEART_RATE,
            HuamiProtocol.CHAR_HR_CONTROL_POINT,
            if (enabled) HuamiProtocol.HR_ENABLE_SLEEP_MEASUREMENT
            else HuamiProtocol.HR_DISABLE_SLEEP_MEASUREMENT,
        )
    }

    /** Fires the PPG once and returns the reading. Takes a few seconds on the wrist. */
    suspend fun measureHeartRateNow(timeoutMs: Long = 30_000): Int {
        while (hrInbox.tryReceive().isSuccess) { /* drain */ }
        setNotify(HuamiProtocol.SERVICE_HEART_RATE, HuamiProtocol.CHAR_HR_MEASUREMENT, true)
        val hrService = HuamiProtocol.SERVICE_HEART_RATE
        val cp = HuamiProtocol.CHAR_HR_CONTROL_POINT
        write(hrService, cp, HuamiProtocol.HR_STOP_CONTINUOUS)
        write(hrService, cp, HuamiProtocol.HR_STOP_MANUAL)
        write(hrService, cp, HuamiProtocol.HR_START_MANUAL)

        return try {
            withTimeout(timeoutMs) {
                var bpm = 0
                while (bpm <= 0) bpm = parseHeartRate(hrInbox.receive())
                bpm
            }
        } catch (e: TimeoutCancellationException) {
            throw BandException("No heart-rate reading — is the band on your wrist?")
        } finally {
            runCatching { write(hrService, cp, HuamiProtocol.HR_STOP_MANUAL) }
        }
    }

    /** Standard GATT 0x2A37: flags byte, then uint8 or uint16 BPM. */
    private fun parseHeartRate(frame: ByteArray): Int {
        if (frame.size < 2) return 0
        val uint16 = (frame[0].toInt() and 0x01) != 0
        return if (uint16 && frame.size >= 3) {
            (frame[1].toInt() and 0xff) or ((frame[2].toInt() and 0xff) shl 8)
        } else {
            frame[1].toInt() and 0xff
        }
    }

    // --- Bulk history fetch -------------------------------------------------------------------

    internal suspend fun prepareFetch() {
        setNotify(HuamiProtocol.SERVICE_MIBAND, HuamiProtocol.CHAR_ACTIVITY_CONTROL, true)
        setNotify(HuamiProtocol.SERVICE_MIBAND, HuamiProtocol.CHAR_ACTIVITY_DATA, true)
    }

    internal suspend fun writeControl(value: ByteArray) =
        write(HuamiProtocol.SERVICE_MIBAND, HuamiProtocol.CHAR_ACTIVITY_CONTROL, value)

    internal suspend fun awaitControl(timeoutMs: Long = 15_000): ByteArray =
        withTimeout(timeoutMs) { controlInbox.receive() }

    internal fun drainInboxes() {
        while (controlInbox.tryReceive().isSuccess) { /* drain */ }
        while (dataInbox.tryReceive().isSuccess) { /* drain */ }
    }

}

internal fun ByteArray.toHex(): String = joinToString(" ") { "%02x".format(it) }
