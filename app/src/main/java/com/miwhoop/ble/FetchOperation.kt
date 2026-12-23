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

import android.util.Log
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.Calendar

private const val TAG = "FetchOperation"

/** One minute of recorded activity, as the Mi Band 5 stores it (8 bytes per minute). */
data class ActivityMinute(
    val epochSeconds: Long,
    val rawKind: Int,
    val intensity: Int,
    val steps: Int,
    val heartRate: Int,
    val sleep: Int,
    val deepSleep: Int,
    val remSleep: Int,
) {
    /** The band reports 255 when the PPG could not get a reading that minute. */
    val hasHeartRate: Boolean get() = heartRate in 25..220
}

/** One minute of the band's internal stress estimate (0..100), its only HRV-derived output. */
data class StressMinute(val epochSeconds: Long, val stress: Int)

/** Raw bytes for one replayed window, plus the timestamp the band says the window starts at. */
private data class Chunk(val start: Calendar, val payload: ByteArray)

/**
 * Drives the Huami bulk-replay protocol:
 *
 *   -> [0x01, type, <timestamp>]      "replay everything you have since then"
 *   <- [0x10, 0x01, 0x01, count, ts]  metadata, count == 0 means nothing left
 *   -> [0x02]                         "go"
 *   <- counter-prefixed packets on the data characteristic
 *   <- [0x10, 0x02, 0x01, (crc32)]    end of window
 *   -> [0x03]                         ack
 *
 * The band only hands back one window per round trip, so this repeats until it reports nothing
 * left or [maxWindows] is hit.
 */
class FetchOperation(
    private val client: BandClient,
    private val model: BandModel,
    /**
     * When true, finished windows are not acknowledged. The band treats an acknowledgement as
     * "you have this now" and stops replaying it, so acking silently takes the data away from
     * any other app — Zepp Life included.
     */
    private val keepDataOnBand: Boolean = true,
) {

    suspend fun fetchActivity(since: Calendar, maxWindows: Int = 40): List<ActivityMinute> {
        val out = ArrayList<ActivityMinute>(1440)
        for (chunk in fetchWindows(HuamiProtocol.FetchType.ACTIVITY, since, maxWindows)) {
            out += parseActivity(chunk)
        }
        return out
    }

    suspend fun fetchStress(since: Calendar, maxWindows: Int = 40): List<StressMinute> {
        if (!model.hasStress) return emptyList()
        val out = ArrayList<StressMinute>(1440)
        for (chunk in fetchWindows(HuamiProtocol.FetchType.STRESS_AUTOMATIC, since, maxWindows)) {
            out += parseStress(chunk)
        }
        return out
    }

    private fun parseActivity(chunk: Chunk): List<ActivityMinute> {
        val size = model.activitySampleSize
        val bytes = chunk.payload
        if (bytes.size % size != 0) {
            Log.w(TAG, "activity payload ${bytes.size} is not a multiple of $size; truncating")
        }
        val minutes = ArrayList<ActivityMinute>(bytes.size / size)
        var epoch = chunk.start.timeInMillis / 1000
        var i = 0
        while (i + size <= bytes.size) {
            // The 4-byte sample stops after heart rate; a Band 4 simply has no stage counters.
            val extended = size >= 8
            minutes += ActivityMinute(
                epochSeconds = epoch,
                rawKind = bytes[i].toInt() and 0xff,
                intensity = bytes[i + 1].toInt() and 0xff,
                steps = bytes[i + 2].toInt() and 0xff,
                heartRate = bytes[i + 3].toInt() and 0xff,
                // byte 4 is unknown/unused on these firmwares
                sleep = if (extended) bytes[i + 5].toInt() and 0xff else 0,
                deepSleep = if (extended) bytes[i + 6].toInt() and 0xff else 0,
                remSleep = if (extended) bytes[i + 7].toInt() and 0xff else 0,
            )
            epoch += 60
            i += size
        }
        return minutes
    }

    private fun parseStress(chunk: Chunk): List<StressMinute> {
        val out = ArrayList<StressMinute>(chunk.payload.size)
        var epoch = chunk.start.timeInMillis / 1000
        for (b in chunk.payload) {
            // 0xff marks a minute with no usable estimate; the slot still advances.
            if (b != 0xff.toByte()) out += StressMinute(epoch, b.toInt() and 0xff)
            epoch += 60
        }
        return out
    }

    private suspend fun fetchWindows(
        type: HuamiProtocol.FetchType,
        since: Calendar,
        maxWindows: Int,
    ): List<Chunk> {
        client.prepareFetch()
        val chunks = mutableListOf<Chunk>()
        val cursor = since.clone() as Calendar

        try {
        repeat(maxWindows) { window ->
            client.drainInboxes()
            client.writeControl(HuamiProtocol.fetchCommand(type, cursor))

            val meta = awaitMetadata(type)

            if (meta.size < 3 || meta[0] != HuamiProtocol.RESPONSE) {
                throw BandException("Bad fetch metadata: ${meta.toHex()}")
            }
            if (meta[1] != HuamiProtocol.CMD_ACTIVITY_START_DATE) {
                throw BandException("Unexpected fetch reply: ${meta.toHex()}")
            }
            if (meta[2] != HuamiProtocol.SUCCESS) {
                Log.i(TAG, "${type.name}: band declined window $window (${meta.toHex()})")
                return chunks
            }
            if (meta.size < 14) throw BandException("Short fetch metadata: ${meta.toHex()}")

            val expected = HuamiProtocol.uint32(meta, 3)
            val start = HuamiProtocol.parseTimestamp(meta.copyOfRange(7, meta.size))
            if (expected == 0) {
                Log.i(TAG, "${type.name}: nothing left to replay")
                ack()
                return chunks
            }

            val payload = streamWindow(type)
            if (payload.isEmpty()) {
                ack()
                return chunks
            }
            chunks += Chunk(start, payload)
            ack()

            // Advance past what we just read. Both payload kinds are one record per minute.
            val minutes = when (type) {
                HuamiProtocol.FetchType.ACTIVITY -> payload.size / model.activitySampleSize
                else -> payload.size
            }
            if (minutes == 0) return chunks

            val next = start.timeInMillis + minutes * 60_000L
            if (next <= cursor.timeInMillis) {
                // The window did not advance us. Without this the loop would re-request the same
                // span forever, which matters far more now that we no longer ack.
                Log.w(TAG, "${'$'}{type.name} window ${'$'}window did not advance the cursor; stopping")
                return chunks
            }
            if (next >= System.currentTimeMillis()) {
                cursor.timeInMillis = next
                return chunks
            }
            cursor.timeInMillis = next
        }
        } catch (e: BandException) {
            // Keep whatever transferred cleanly; losing six good days because window seven
            // misbehaved would be worse than a short sync.
            if (chunks.isEmpty()) throw e
            Log.w(TAG, "${type.name} fetch stopped early after ${chunks.size} window(s): ${e.message}")
        }
        return chunks
    }

    /** Collects counter-prefixed packets until the control characteristic says the window ended. */
    private suspend fun streamWindow(type: HuamiProtocol.FetchType): ByteArray {
        client.writeControl(byteArrayOf(HuamiProtocol.CMD_FETCH_DATA))

        val buffer = ByteArrayOutputStream(4096)
        var lastCounter = -1

        try {
            withTimeout(120_000) {
                while (true) {
                    val finished = select<Boolean> {
                        client.dataInbox.onReceive { packet ->
                            if (packet.isEmpty()) return@onReceive false
                            val counter = packet[0].toInt() and 0xff
                            val expected = (lastCounter + 1) and 0xff
                            if (counter != expected) {
                                throw BandException(
                                    "Lost a ${type.name} packet: got $counter, expected $expected",
                                )
                            }
                            lastCounter = counter
                            buffer.write(packet, 1, packet.size - 1)
                            false
                        }
                        client.controlInbox.onReceive { control ->
                            if (control.size >= 3 &&
                                control[0] == HuamiProtocol.RESPONSE &&
                                control[1] == HuamiProtocol.CMD_FETCH_DATA
                            ) {
                                if (control[2] != HuamiProtocol.SUCCESS) {
                                    throw BandException("Transfer failed: ${control.toHex()}")
                                }
                                true
                            } else {
                                Log.w(TAG, "ignoring control frame mid-transfer: ${control.toHex()}")
                                false
                            }
                        }
                    }
                    if (finished) break
                }
            }
        } catch (e: TimeoutCancellationException) {
            throw BandException("${type.name} transfer stalled after ${buffer.size()} bytes")
        }

        return buffer.toByteArray()
    }

    /**
     * Waits for the band's answer to a start-date request.
     *
     * The band echoes an acknowledgement frame (`10 03 01`) a moment after we ack a finished
     * window. That echo can land after we have already asked for the next window, so it has to be
     * skipped here rather than mistaken for the next window's metadata.
     */
    private suspend fun awaitMetadata(
        type: HuamiProtocol.FetchType,
        timeoutMs: Long = 15_000,
    ): ByteArray {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0) {
                throw BandException("Band did not answer the ${type.name} fetch request")
            }
            val frame = try {
                client.awaitControl(remaining)
            } catch (e: TimeoutCancellationException) {
                throw BandException("Band did not answer the ${type.name} fetch request")
            }
            val isAckEcho = frame.size >= 2 &&
                frame[0] == HuamiProtocol.RESPONSE &&
                frame[1] == HuamiProtocol.CMD_ACK_ACTIVITY_DATA
            if (isAckEcho) {
                Log.d(TAG, "skipping late ack echo: ${frame.toHex()}")
                continue
            }
            return frame
        }
    }

    /**
     * Acknowledges a finished window, unless the band is meant to keep its copy.
     *
     * Not acking does not stop the next window: each round re-issues a start-date request with an
     * advanced cursor, so the band serves from wherever we ask regardless. The acknowledgement
     * only decides whether it discards what it has already handed over.
     */
    private suspend fun ack() {
        if (keepDataOnBand) return
        runCatching {
            client.writeControl(byteArrayOf(HuamiProtocol.CMD_ACK_ACTIVITY_DATA))
            // Consume the echo here when it is prompt, so it cannot be mistaken for the next
            // window's metadata. awaitMetadata() skips it too, for when it is not.
            withTimeoutOrNull(1_500) { client.awaitControl(1_500) }
        }
    }
}
