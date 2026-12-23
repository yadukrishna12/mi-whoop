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

import com.miwhoop.ble.StressMinute
import kotlin.math.roundToInt
import kotlin.math.tanh

enum class RecoveryBand(val label: String) { RED("Low"), YELLOW("Moderate"), GREEN("High") }

data class RecoveryComponent(
    val label: String,
    val score: Double,
    val weight: Double,
    val todayValue: Double?,
    val baselineValue: Double?,
    val available: Boolean,
)

data class RecoveryResult(
    val score: Double,
    val band: RecoveryBand,
    val components: List<RecoveryComponent>,
    val hrvProxy: Double?,
    val restingHeartRate: Int?,
    /** 0..1 - how much of the input the night actually supplied. */
    val confidence: Double,
) {
    val isEstimate: Boolean get() = confidence < 0.75
}

/**
 * Daily recovery, composed from the three inputs this band can actually supply.
 *
 * Whoop weights HRV most heavily, then resting heart rate, then sleep. The weighting here matches
 * that, but the HRV term is a *proxy*: the Mi Band 5 does not expose RR intervals, so there is no
 * way to compute real RMSSD from it. What it does expose is its own stress score, which the
 * firmware derives from PPG beat-to-beat variability - higher stress means lower variability. The
 * proxy is therefore (100 - stress) measured over the night. It tracks the right direction and is
 * useful as a trend against your own baseline, but it is not interchangeable with an RMSSD figure
 * from a chest strap or a Whoop.
 */
object Recovery {

    private const val WEIGHT_HRV = 0.50
    private const val WEIGHT_RHR = 0.25
    private const val WEIGHT_SLEEP = 0.25

    /**
     * Nightly HRV proxy.
     *
     * Sampled over the last third of the night, which is where slow-wave sleep concentrates and
     * where wearables conventionally take their HRV reading. Falls back to the whole night when
     * the tail is too sparse.
     */
    fun hrvProxy(session: SleepSession?, stress: List<StressMinute>): Double? {
        if (session == null || stress.isEmpty()) return null
        val span = session.endEpochSeconds - session.startEpochSeconds
        if (span <= 0) return null

        val tailStart = session.startEpochSeconds + (span * 2 / 3)
        val inTail = stress.filter { it.epochSeconds in tailStart..session.endEpochSeconds }
        val sample = if (inTail.size >= 10) {
            inTail
        } else {
            stress.filter { it.epochSeconds in session.startEpochSeconds..session.endEpochSeconds }
        }
        if (sample.size < 5) return null
        return sample.map { (100 - it.stress).toDouble() }.average()
    }

    /**
     * Maps a value against its own baseline onto 0..100.
     *
     * tanh keeps the curve smooth and bounded, so one unusual night moves the score without
     * pinning it to an extreme. [higherIsBetter] flips the sense for resting heart rate.
     */
    private fun scoreAgainstBaseline(
        today: Double,
        baseline: Double,
        sd: Double?,
        higherIsBetter: Boolean,
    ): Double {
        // Without enough history to have a spread, fall back to a proportional sensitivity.
        val spread = sd?.takeIf { it > 0.5 } ?: (baseline * 0.08).coerceAtLeast(1.0)
        val raw = (today - baseline) / spread
        val z = if (higherIsBetter) raw else -raw
        return (50.0 + 50.0 * tanh(z / 1.5)).coerceIn(0.0, 100.0)
    }

    fun compute(
        hrvProxyToday: Double?,
        hrvProxyHistory: List<Double>,
        restingHrToday: Int?,
        restingHrHistory: List<Double>,
        sleepPerformance: Double?,
    ): RecoveryResult {
        val hrvBaseline = Physiology.baseline(hrvProxyHistory)
        val hrvSd = Physiology.standardDeviation(hrvProxyHistory)
        val rhrBaseline = Physiology.baseline(restingHrHistory)
        val rhrSd = Physiology.standardDeviation(restingHrHistory)

        val hrvAvailable = hrvProxyToday != null && hrvBaseline != null
        val rhrAvailable = restingHrToday != null && rhrBaseline != null
        val sleepAvailable = sleepPerformance != null

        val hrvScore = if (hrvAvailable) {
            scoreAgainstBaseline(hrvProxyToday!!, hrvBaseline!!, hrvSd, higherIsBetter = true)
        } else 50.0

        val rhrScore = if (rhrAvailable) {
            scoreAgainstBaseline(
                restingHrToday!!.toDouble(), rhrBaseline!!, rhrSd, higherIsBetter = false,
            )
        } else 50.0

        val sleepScore = (sleepPerformance ?: 0.5) * 100.0

        val components = listOf(
            RecoveryComponent(
                "HRV proxy", hrvScore, WEIGHT_HRV, hrvProxyToday, hrvBaseline, hrvAvailable,
            ),
            RecoveryComponent(
                "Resting HR", rhrScore, WEIGHT_RHR,
                restingHrToday?.toDouble(), rhrBaseline, rhrAvailable,
            ),
            RecoveryComponent(
                "Sleep", sleepScore, WEIGHT_SLEEP,
                sleepPerformance?.times(100), 100.0, sleepAvailable,
            ),
        )

        // Re-normalise across whichever components we actually have, so a missing input does not
        // silently drag the score toward 50.
        val usable = components.filter { it.available }
        val score = if (usable.isEmpty()) {
            0.0
        } else {
            val totalWeight = usable.sumOf { it.weight }
            usable.sumOf { it.score * it.weight } / totalWeight
        }

        val confidence = components.filter { it.available }.sumOf { it.weight }

        return RecoveryResult(
            score = score,
            band = bandFor(score),
            components = components,
            hrvProxy = hrvProxyToday,
            restingHeartRate = restingHrToday,
            confidence = confidence,
        )
    }

    fun bandFor(score: Double): RecoveryBand = when {
        score < 34 -> RecoveryBand.RED
        score < 67 -> RecoveryBand.YELLOW
        else -> RecoveryBand.GREEN
    }

    /**
     * The strain the day's recovery supports - the "target" a recovery tracker shows you.
     * Scales the 0..21 range by recovery, with a floor so a red day still suggests movement.
     */
    fun suggestedStrain(recoveryScore: Double): ClosedFloatingPointRange<Double> {
        val midpoint = 4.0 + (recoveryScore / 100.0) * 13.0
        return ((midpoint - 1.5).coerceAtLeast(0.0))..((midpoint + 1.5).coerceAtMost(Strain.MAX_STRAIN))
    }

    fun formatScore(score: Double): String = "${score.roundToInt()}%"
}
