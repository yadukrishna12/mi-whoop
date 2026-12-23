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

/**
 * The bands this app speaks to, and how they differ.
 *
 * Bands 4, 5 and 6 share the same authentication handshake and the same bulk-replay protocol;
 * what varies is the size of an activity sample and which extra channels the firmware records.
 * Everything downstream reads its capabilities from here rather than assuming a Band 5.
 */
enum class BandModel(
    val displayName: String,
    val advertisedName: String,
    /** Bytes per recorded minute in the ACTIVITY payload. */
    val activitySampleSize: Int,
    /** The firmware's own stress channel — our only route to an HRV proxy. */
    val hasStress: Boolean,
    val hasSpo2: Boolean,
    val hasPai: Boolean,
) {
    MI_BAND_4(
        displayName = "Mi Smart Band 4",
        advertisedName = "Mi Smart Band 4",
        activitySampleSize = 4,
        hasStress = false,
        hasSpo2 = false,
        hasPai = false,
    ),
    MI_BAND_5(
        displayName = "Mi Smart Band 5",
        advertisedName = "Mi Smart Band 5",
        activitySampleSize = 8,
        hasStress = true,
        hasSpo2 = false,
        hasPai = true,
    ),
    MI_BAND_6(
        displayName = "Mi Smart Band 6",
        advertisedName = "Mi Smart Band 6",
        activitySampleSize = 8,
        hasStress = true,
        hasSpo2 = true,
        hasPai = true,
    ),
    ;

    /**
     * Per-minute deep and REM counters live in bytes 6 and 7, so they exist only in the 8-byte
     * sample. On a Band 4 we can tell asleep from awake and nothing finer.
     */
    val hasSleepStages: Boolean get() = activitySampleSize >= 8

    /**
     * Whether a recovery score can use an HRV term at all. Without it the score falls back to
     * resting heart rate and sleep, and is reported with lower confidence.
     */
    val hasHrvProxy: Boolean get() = hasStress

    /** What this model cannot do, in words a user can read. */
    val limitations: List<String>
        get() = buildList {
            if (!hasSleepStages) {
                add("No deep or REM breakdown — this band records sleep as a single stage.")
            }
            if (!hasStress) {
                add("No stress channel, so there is no HRV estimate. Recovery uses resting heart rate and sleep only.")
            }
            if (!hasSpo2) add("No blood-oxygen sensor.")
            add("No skin temperature, no respiratory rate, and no RR intervals.")
        }

    companion object {
        /** Background heart-rate cadences every one of these bands accepts, in minutes. */
        val heartRateIntervals = listOf(0, 1, 5, 10, 30)

        /** Matches the name the band advertises over BLE, so a scan can identify the model. */
        fun fromAdvertisedName(name: String?): BandModel? {
            val trimmed = name?.trim() ?: return null
            return entries.firstOrNull { it.advertisedName.equals(trimmed, ignoreCase = true) }
        }

        fun fromNameOrNull(stored: String?): BandModel? =
            entries.firstOrNull { it.name == stored }
    }
}
