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

import kotlin.math.roundToInt

enum class BmiBand(val label: String, val lower: Double, val upper: Double) {
    UNDERWEIGHT("Underweight", 0.0, 18.5),
    HEALTHY("Healthy", 18.5, 25.0),
    OVERWEIGHT("Overweight", 25.0, 30.0),
    OBESE("Obese", 30.0, 60.0),
    ;

    companion object {
        fun of(bmi: Double): BmiBand = entries.last { bmi >= it.lower }
    }
}

object BodyComposition {

    /** Weight in kilograms over height in metres squared. */
    fun bmi(weightKg: Double, heightCm: Double): Double? {
        if (weightKg <= 0 || heightCm <= 0) return null
        val metres = heightCm / 100.0
        return weightKg / (metres * metres)
    }

    /** The weight range that would put this height in the healthy band. */
    fun healthyWeightRange(heightCm: Double): ClosedFloatingPointRange<Double>? {
        if (heightCm <= 0) return null
        val metres = heightCm / 100.0
        return (BmiBand.HEALTHY.lower * metres * metres)..(BmiBand.HEALTHY.upper * metres * metres)
    }

    /**
     * Smoothed body weight.
     *
     * Day-to-day weight moves several kilos on water and gut contents alone, so a single morning
     * reading says almost nothing. A trailing mean is what should be read, and what any rate of
     * change should be computed from.
     */
    fun trend(weightsOldestFirst: List<Double>, window: Int = 7): Double? {
        if (weightsOldestFirst.isEmpty()) return null
        return weightsOldestFirst.takeLast(window).average()
    }

    /**
     * Rate of change in kg per week, from the trend rather than the raw entries.
     *
     * Needs at least two weeks of entries to mean anything; returns null below that rather than
     * reporting a number that is mostly noise.
     */
    fun weeklyChangeKg(weightsOldestFirst: List<Double>, window: Int = 7): Double? {
        if (weightsOldestFirst.size < window * 2) return null
        val recent = weightsOldestFirst.takeLast(window).average()
        val earlier = weightsOldestFirst.dropLast(window).takeLast(window).average()
        return recent - earlier
    }

    fun format(bmi: Double): String = ((bmi * 10).roundToInt() / 10.0).toString()
}
