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
 *
 * ATTRIBUTION: the Huami/Xiaomi wire protocol described in this file was derived by reading
 * Gadgetbridge (https://codeberg.org/Freeyourgadget/Gadgetbridge), which is licensed AGPL-3.0.
 * MiWhoop is AGPL-3.0 in turn. Gadgetbridge did the reverse-engineering work; this is an
 * independent Kotlin implementation of the same wire format.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.miwhoop.ble

import java.util.Calendar
import java.util.UUID

/**
 * Wire-level constants for the Huami/Xiaomi BLE protocol as spoken by the Mi Smart Band 5
 * (firmware V1.0.2.x).
 *
 * Values here were read off the Gadgetbridge implementation rather than guessed; the Mi Band 5
 * specifics (authFlags/cryptFlags, 8-byte activity samples) come from the MiBand5 ->  MiBand4 ->
 * MiBand3 support chain.
 */
object HuamiProtocol {

    private fun short(id: String) = UUID.fromString("0000$id-0000-1000-8000-00805f9b34fb")
    private fun huami(id: String) = UUID.fromString("$id-0000-3512-2118-0009af100700")

    // Advertised names are per-model; see BandModel.advertisedName.

    // --- Services -----------------------------------------------------------------------------
    val SERVICE_MIBAND: UUID = short("fee0")
    val SERVICE_MIBAND2: UUID = short("fee1")
    val SERVICE_HEART_RATE: UUID = short("180d")

    // --- Characteristics ----------------------------------------------------------------------
    /** Lives in SERVICE_MIBAND2. AES challenge/response. */
    val CHAR_AUTH: UUID = huami("00000009")

    val CHAR_RAW_SENSOR_CONTROL: UUID = huami("00000001")
    val CHAR_RAW_SENSOR_DATA: UUID = huami("00000002")
    val CHAR_CONFIGURATION: UUID = huami("00000003")

    /** Fetch control: we write commands here and the band answers with metadata. */
    val CHAR_ACTIVITY_CONTROL: UUID = huami("00000004")

    /** Fetch payload: the band streams counter-prefixed packets here. */
    val CHAR_ACTIVITY_DATA: UUID = huami("00000005")

    val CHAR_BATTERY: UUID = huami("00000006")
    val CHAR_REALTIME_STEPS: UUID = huami("00000007")
    val CHAR_USER_SETTINGS: UUID = huami("00000008")
    val CHAR_DEVICE_EVENT: UUID = huami("00000010")

    val CHAR_HR_MEASUREMENT: UUID = short("2a37")
    val CHAR_HR_CONTROL_POINT: UUID = short("2a39")

    val DESCRIPTOR_CCCD: UUID = short("2902")

    // --- Auth ---------------------------------------------------------------------------------
    const val AUTH_SEND_KEY: Byte = 0x01
    const val AUTH_REQUEST_RANDOM: Byte = 0x02
    const val AUTH_SEND_ENCRYPTED: Byte = 0x03
    const val AUTH_RESPONSE: Byte = 0x10
    const val AUTH_SUCCESS: Byte = 0x01
    const val AUTH_FAIL: Byte = 0x04

    /**
     * Bands 4, 5 and 6 all inherit authFlags 0x00 and cryptFlags 0x80.
     *
     * Because cryptFlags != 0, the band never accepts an AUTH_SEND_KEY handshake: it only ever
     * answers the challenge. The key therefore has to have been registered with the band already,
     * by Zepp Life at pairing time. That is why the app needs the account's auth key.
     */
    const val AUTH_FLAGS: Byte = 0x00
    const val CRYPT_FLAGS: Byte = -128 // 0x80

    /** First packet of the handshake: ask the band for its 16-byte challenge. */
    fun requestRandomNumber(): ByteArray =
        if (CRYPT_FLAGS.toInt() == 0) {
            byteArrayOf(AUTH_REQUEST_RANDOM, AUTH_FLAGS)
        } else {
            byteArrayOf(
                (CRYPT_FLAGS.toInt() or AUTH_REQUEST_RANDOM.toInt()).toByte(),
                AUTH_FLAGS, 0x02, 0x01, 0x00,
            )
        }

    /** Second packet: hand back the challenge encrypted under the auth key. */
    fun sendEncrypted(encrypted: ByteArray): ByteArray =
        byteArrayOf(
            (AUTH_SEND_ENCRYPTED.toInt() or CRYPT_FLAGS.toInt()).toByte(),
            AUTH_FLAGS,
        ) + encrypted

    // --- Activity fetch -----------------------------------------------------------------------
    const val CMD_ACTIVITY_START_DATE: Byte = 0x01
    const val CMD_FETCH_DATA: Byte = 0x02
    const val CMD_ACK_ACTIVITY_DATA: Byte = 0x03
    const val RESPONSE: Byte = 0x10
    const val SUCCESS: Byte = 0x01

    /** Payload kinds the band can replay. Only the ones the Mi Band 5 actually records. */
    enum class FetchType(val code: Byte) {
        ACTIVITY(0x01),
        MANUAL_HEART_RATE(0x02),
        SPORTS_SUMMARIES(0x05),
        PAI(0x0d),
        STRESS_MANUAL(0x12),
        STRESS_AUTOMATIC(0x13),
    }

    // Activity sample size varies by model and lives on BandModel: 4 bytes on a Band 4,
    // 8 on a Band 5 or 6 (the extra four carry the sleep-stage counters).

    /**
     * `[0x01, type, yearLo, yearHi, month, day, hour, minute, 0x00, tzQuarterHours]`
     *
     * Minute precision — the band truncates to the minute anyway and second-precision timestamps
     * are known to upset some firmwares.
     */
    fun fetchCommand(type: FetchType, since: Calendar): ByteArray {
        val year = since.get(Calendar.YEAR)
        return byteArrayOf(
            CMD_ACTIVITY_START_DATE,
            type.code,
            (year and 0xff).toByte(),
            ((year shr 8) and 0xff).toByte(),
            (since.get(Calendar.MONTH) + 1).toByte(),
            since.get(Calendar.DAY_OF_MONTH).toByte(),
            since.get(Calendar.HOUR_OF_DAY).toByte(),
            since.get(Calendar.MINUTE).toByte(),
            0x00,
            timeZoneByte(since),
        )
    }

    /** Signed count of quarter-hours offset from UTC, DST folded in. */
    fun timeZoneByte(calendar: Calendar): Byte {
        val offsetMillis = calendar.timeZone.getOffset(calendar.timeInMillis)
        return (offsetMillis / (1000 * 60 * 15)).toByte()
    }

    /** Parses the 7-or-8 byte timestamp the band returns in its fetch metadata. */
    fun parseTimestamp(bytes: ByteArray): Calendar {
        require(bytes.size >= 7) { "timestamp too short: ${bytes.size}" }
        val year = (bytes[0].toInt() and 0xff) or ((bytes[1].toInt() and 0xff) shl 8)
        val cal = Calendar.getInstance()
        cal.clear()
        cal.set(
            year,
            (bytes[2].toInt() and 0xff) - 1,
            bytes[3].toInt() and 0xff,
            bytes[4].toInt() and 0xff,
            bytes[5].toInt() and 0xff,
            bytes[6].toInt() and 0xff,
        )
        return cal
    }

    fun uint32(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xff) or
            ((bytes[offset + 1].toInt() and 0xff) shl 8) or
            ((bytes[offset + 2].toInt() and 0xff) shl 16) or
            ((bytes[offset + 3].toInt() and 0xff) shl 24)

    // --- Heart rate ---------------------------------------------------------------------------
    private const val HR_CMD: Byte = 0x15
    private const val HR_SLEEP: Byte = 0x00
    private const val HR_CONTINUOUS: Byte = 0x01
    private const val HR_MANUAL: Byte = 0x02

    val HR_START_MANUAL = byteArrayOf(HR_CMD, HR_MANUAL, 1)
    val HR_STOP_MANUAL = byteArrayOf(HR_CMD, HR_MANUAL, 0)
    val HR_START_CONTINUOUS = byteArrayOf(HR_CMD, HR_CONTINUOUS, 1)
    val HR_STOP_CONTINUOUS = byteArrayOf(HR_CMD, HR_CONTINUOUS, 0)
    val HR_ENABLE_SLEEP_MEASUREMENT = byteArrayOf(HR_CMD, HR_SLEEP, 1)
    val HR_DISABLE_SLEEP_MEASUREMENT = byteArrayOf(HR_CMD, HR_SLEEP, 0)

    /**
     * Background HR sampling cadence, written to the HR control point.
     * The Mi Band 5 accepts OFF/1/5/10/30 minutes (MiBand5Coordinator). 1 minute is what makes
     * continuous-ish strain tracking possible.
     */
    fun periodicHrInterval(minutes: Int): ByteArray =
        byteArrayOf(0x14, minutes.coerceIn(0, 120).toByte())

    /** Keep-alive the band expects during a long real-time HR session. */
    val HR_KEEPALIVE = byteArrayOf(HR_CMD, HR_MANUAL, 0)
}
