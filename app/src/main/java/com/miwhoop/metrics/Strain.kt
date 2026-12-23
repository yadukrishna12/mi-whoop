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
package com.miwhoop.metrics

import com.miwhoop.ble.ActivityMinute
import kotlin.math.ln

/** Per-day cardiovascular load, on the same 0..21 logarithmic scale Whoop popularised. */
data class StrainResult(
    val strain: Double,
    val trimp: Double,
    val zoneMinutes: Map<HrZone, Int>,
    val minutesWithHeartRate: Int,
    val averageHeartRate: Int?,
    val peakHeartRate: Int?,
    val steps: Int,
    val activeCalories: Int,
) {
    val coverage: Double get() = minutesWithHeartRate / 1440.0

    val descriptor: String get() = when {
        strain < 4 -> "Minimal"
        strain < 10 -> "Light"
        strain < 14 -> "Moderate"
        strain < 18 -> "Strenuous"
        else -> "All out"
    }
}

object Strain {

    /**
     * Shape of the strain curve. Load accumulates linearly as TRIMP but the score is logarithmic,
     * so the difference between a hard day and a very hard day is deliberately compressed - the
     * same perceptual shape as a Borg scale.
     *
     * [SCALE_KNEE] sets how quickly early load registers; [SCALE_CEILING] is the TRIMP that maps
     * to a full 21.0.
     */
    private const val SCALE_KNEE = 35.0
    private const val SCALE_CEILING = 500.0
    const val MAX_STRAIN = 21.0

    fun fromTrimp(trimp: Double): Double {
        if (trimp <= 0) return 0.0
        val raw = ln(1 + trimp / SCALE_KNEE) / ln(1 + SCALE_CEILING / SCALE_KNEE)
        return (raw * MAX_STRAIN).coerceIn(0.0, MAX_STRAIN)
    }

    /**
     * @param minutes the day's activity minutes, in any order
     * @param restingHr the wearer's current resting HR; strain is meaningless without it
     * @param weightKg used only for the calorie estimate
     */
    fun compute(
        minutes: List<ActivityMinute>,
        profile: UserProfile,
        restingHr: Int,
        weightKg: Double = 70.0,
    ): StrainResult {
        val maxHr = profile.maxHeartRate
        val withHr = minutes.filter { it.hasHeartRate }

        var trimp = 0.0
        val zoneMinutes = mutableMapOf<HrZone, Int>()
        var peak: Int? = null
        var hrSum = 0

        for (minute in withHr) {
            val bpm = minute.heartRate
            trimp += Physiology.trimpPerMinute(bpm, restingHr, maxHr, profile.sex)
            HrZone.of(bpm, maxHr)?.let { zone ->
                zoneMinutes[zone] = (zoneMinutes[zone] ?: 0) + 1
            }
            hrSum += bpm
            if (peak == null || bpm > peak!!) peak = bpm
        }

        return StrainResult(
            strain = fromTrimp(trimp),
            trimp = trimp,
            zoneMinutes = zoneMinutes,
            minutesWithHeartRate = withHr.size,
            averageHeartRate = if (withHr.isEmpty()) null else hrSum / withHr.size,
            peakHeartRate = peak,
            steps = minutes.sumOf { it.steps },
            activeCalories = estimateActiveCalories(withHr, profile, restingHr, weightKg),
        )
    }

    /**
     * Keytel et al. (2005) HR-to-energy-expenditure regression, summed per minute and reduced to
     * the above-resting portion. An estimate from heart rate alone, not a measurement.
     */
    private fun estimateActiveCalories(
        minutes: List<ActivityMinute>,
        profile: UserProfile,
        restingHr: Int,
        weightKg: Double,
    ): Int {
        var kcal = 0.0
        for (minute in minutes) {
            val hr = minute.heartRate
            if (hr <= restingHr) continue
            val perMinute = when (profile.sex) {
                Sex.FEMALE ->
                    (-20.4022 + 0.4472 * hr - 0.1263 * weightKg + 0.074 * profile.age) / 4.184
                Sex.MALE ->
                    (-55.0969 + 0.6309 * hr + 0.1988 * weightKg + 0.2017 * profile.age) / 4.184
                Sex.UNSPECIFIED -> {
                    val f = (-20.4022 + 0.4472 * hr - 0.1263 * weightKg + 0.074 * profile.age) / 4.184
                    val m = (-55.0969 + 0.6309 * hr + 0.1988 * weightKg + 0.2017 * profile.age) / 4.184
                    (f + m) / 2.0
                }
            }
            if (perMinute > 0) kcal += perMinute
        }
        return kcal.toInt().coerceAtLeast(0)
    }
}
