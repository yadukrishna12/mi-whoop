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

import kotlin.math.exp
import kotlin.math.roundToInt

enum class Sex { MALE, FEMALE, UNSPECIFIED }

/** Everything the metric functions need to know about the wearer. */
data class UserProfile(
    val age: Int = 30,
    val sex: Sex = Sex.UNSPECIFIED,
    val maxHeartRateOverride: Int? = null,
    /** Hours of sleep the user needs at baseline, before debt and strain adjustments. */
    val baselineSleepNeedHours: Double = 8.0,
) {
    /**
     * Nes et al. (2013), 211 - 0.64 x age. Noticeably more accurate across adults than the
     * familiar 220 - age, which systematically under-predicts for older people.
     */
    val maxHeartRate: Int
        get() = maxHeartRateOverride ?: (211.0 - 0.64 * age).roundToInt()
}

enum class HrZone(val label: String, val lowerPercentMax: Int, val upperPercentMax: Int) {
    ZONE_1("Very light", 50, 60),
    ZONE_2("Light", 60, 70),
    ZONE_3("Moderate", 70, 80),
    ZONE_4("Hard", 80, 90),
    ZONE_5("Maximum", 90, 100);

    companion object {
        fun of(bpm: Int, maxHr: Int): HrZone? {
            if (maxHr <= 0) return null
            val percent = bpm * 100.0 / maxHr
            return entries.lastOrNull { percent >= it.lowerPercentMax }
        }
    }
}

object Physiology {

    /**
     * Heart-rate reserve fraction, Karvonen style. Clamped to 0..1 so a stray sub-resting reading
     * cannot push weighted load negative.
     */
    fun heartRateReserve(bpm: Int, restingHr: Int, maxHr: Int): Double {
        val span = (maxHr - restingHr).toDouble()
        if (span <= 0) return 0.0
        return ((bpm - restingHr) / span).coerceIn(0.0, 1.0)
    }

    /**
     * Banister TRIMP for one minute at [bpm]: minutes x HRr x k x e^(b x HRr).
     *
     * The sex-specific constants are the published ones; UNSPECIFIED averages them rather than
     * silently assuming male.
     */
    fun trimpPerMinute(bpm: Int, restingHr: Int, maxHr: Int, sex: Sex): Double {
        val hrr = heartRateReserve(bpm, restingHr, maxHr)
        if (hrr <= 0.0) return 0.0
        return when (sex) {
            Sex.MALE -> hrr * 0.64 * exp(1.92 * hrr)
            Sex.FEMALE -> hrr * 0.86 * exp(1.67 * hrr)
            Sex.UNSPECIFIED ->
                (hrr * 0.64 * exp(1.92 * hrr) + hrr * 0.86 * exp(1.67 * hrr)) / 2.0
        }
    }

    /**
     * Resting heart rate the way a recovery-oriented tracker defines it: the lowest sustained
     * heart rate across the night, not the single lowest beat.
     *
     * Takes the minimum 30-minute rolling mean over the supplied asleep minutes. Returns null if
     * there is not enough HR coverage to be meaningful.
     */
    fun restingHeartRate(heartRates: List<Int>, windowMinutes: Int = 30): Int? {
        val usable = heartRates.filter { it in 25..220 }
        if (usable.size < windowMinutes) return null
        var sum = 0
        for (i in 0 until windowMinutes) sum += usable[i]
        var best = sum
        for (i in windowMinutes until usable.size) {
            sum += usable[i] - usable[i - windowMinutes]
            if (sum < best) best = sum
        }
        return (best.toDouble() / windowMinutes).roundToInt()
    }

    /**
     * Exponentially weighted baseline, newest sample last. Alpha 2/(n+1) over a ~14-day window,
     * which is roughly how long a rolling physiological baseline should take to move.
     */
    fun baseline(values: List<Double>, windowDays: Int = 14): Double? {
        if (values.isEmpty()) return null
        val alpha = 2.0 / (windowDays + 1)
        var ewma = values.first()
        for (i in 1 until values.size) ewma = alpha * values[i] + (1 - alpha) * ewma
        return ewma
    }

    fun standardDeviation(values: List<Double>): Double? {
        if (values.size < 2) return null
        val mean = values.average()
        val variance = values.sumOf { (it - mean) * (it - mean) } / (values.size - 1)
        return kotlin.math.sqrt(variance)
    }
}
