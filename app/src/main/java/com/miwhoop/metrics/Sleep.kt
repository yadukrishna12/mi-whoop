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
import kotlin.math.roundToInt

enum class SleepStage { AWAKE, LIGHT, DEEP, REM }

data class StagedMinute(val epochSeconds: Long, val stage: SleepStage, val heartRate: Int)

data class SleepSession(
    val startEpochSeconds: Long,
    val endEpochSeconds: Long,
    val minutes: List<StagedMinute>,
    /**
     * False on a band whose samples carry no deep/REM counters (the Mi Band 4). Every asleep
     * minute is then reported as LIGHT, which means "asleep, stage unknown" — the UI must not
     * present that as a genuine light-sleep total.
     */
    val stagesKnown: Boolean = true,
) {
    val timeInBedMinutes: Int get() = ((endEpochSeconds - startEpochSeconds) / 60).toInt() + 1
    val lightMinutes: Int get() = minutes.count { it.stage == SleepStage.LIGHT }
    val deepMinutes: Int get() = minutes.count { it.stage == SleepStage.DEEP }
    val remMinutes: Int get() = minutes.count { it.stage == SleepStage.REM }
    val awakeMinutes: Int get() = minutes.count { it.stage == SleepStage.AWAKE }
    val asleepMinutes: Int get() = lightMinutes + deepMinutes + remMinutes

    /** Contiguous awake runs inside the session, i.e. wake-ups rather than awake minutes. */
    val disturbances: Int
        get() {
            var count = 0
            var inAwake = false
            for (m in minutes) {
                if (m.stage == SleepStage.AWAKE) {
                    if (!inAwake) { count++; inAwake = true }
                } else {
                    inAwake = false
                }
            }
            return count
        }

    val efficiency: Double
        get() = if (timeInBedMinutes == 0) 0.0 else asleepMinutes.toDouble() / timeInBedMinutes
}

data class SleepResult(
    val session: SleepSession?,
    val needMinutes: Int,
    val performance: Double,
    val sleepDebtMinutes: Int,
    val strainNeedMinutes: Int,
) {
    val descriptor: String get() = when {
        session == null -> "No sleep recorded"
        performance >= 0.85 -> "Sufficient"
        performance >= 0.70 -> "Adequate"
        else -> "Poor"
    }
}

object Sleep {

    /** rawKind the Mi Band 5 writes for a minute it scored as sleep. */
    private const val RAW_KIND_SLEEP = 120
    private const val RAW_KIND_NOT_WORN = 115
    private const val RAW_KIND_CHARGING = 118

    /**
     * Stage thresholds on the band's own per-minute deep/REM counters.
     *
     * The band stores these with the high bit used as a flag, so the low 7 bits carry the value.
     * The 55/42 cut points are the ones Gadgetbridge settled on for this sample format; they are
     * the band's scoring, not an independent staging algorithm of ours.
     */
    private const val REM_THRESHOLD = 55
    private const val DEEP_THRESHOLD = 42

    fun stageOf(minute: ActivityMinute, stagesKnown: Boolean = true): SleepStage? {
        if (minute.rawKind != RAW_KIND_SLEEP) return null
        if (!stagesKnown) return SleepStage.LIGHT
        val deep = minute.deepSleep and 127
        val rem = minute.remSleep and 127
        return when {
            rem > REM_THRESHOLD -> SleepStage.REM
            deep > DEEP_THRESHOLD -> SleepStage.DEEP
            else -> SleepStage.LIGHT
        }
    }

    /**
     * Groups the day's minutes into sleep sessions.
     *
     * A session survives short interruptions - getting up for a few minutes should not split the
     * night into two - but a gap longer than [maxGapMinutes] starts a new one. Not-worn and
     * charging minutes never count as sleep.
     */
    fun sessions(
        minutes: List<ActivityMinute>,
        maxGapMinutes: Int = 45,
        minSessionMinutes: Int = 60,
        stagesKnown: Boolean = true,
    ): List<SleepSession> {
        val sorted = minutes.sortedBy { it.epochSeconds }
        val sessions = mutableListOf<SleepSession>()
        var current = mutableListOf<StagedMinute>()
        var lastSleepEpoch = Long.MIN_VALUE

        fun flush() {
            if (current.isEmpty()) return
            // Trim leading/trailing awake padding so time-in-bed reflects the actual window.
            val trimmed = current
                .dropWhile { it.stage == SleepStage.AWAKE }
                .dropLastWhile { it.stage == SleepStage.AWAKE }
            if (trimmed.size >= minSessionMinutes) {
                sessions += SleepSession(
                    startEpochSeconds = trimmed.first().epochSeconds,
                    endEpochSeconds = trimmed.last().epochSeconds,
                    minutes = trimmed,
                    stagesKnown = stagesKnown,
                )
            }
            current = mutableListOf()
        }

        for (minute in sorted) {
            val stage = stageOf(minute, stagesKnown)
            val isUnusable = minute.rawKind == RAW_KIND_NOT_WORN || minute.rawKind == RAW_KIND_CHARGING

            if (stage != null) {
                if (lastSleepEpoch != Long.MIN_VALUE &&
                    minute.epochSeconds - lastSleepEpoch > maxGapMinutes * 60L
                ) {
                    flush()
                }
                current += StagedMinute(minute.epochSeconds, stage, minute.heartRate)
                lastSleepEpoch = minute.epochSeconds
            } else if (current.isNotEmpty() && !isUnusable) {
                // Awake minute inside a night: keep it, it counts against efficiency.
                if (minute.epochSeconds - lastSleepEpoch <= maxGapMinutes * 60L) {
                    current += StagedMinute(minute.epochSeconds, SleepStage.AWAKE, minute.heartRate)
                } else {
                    flush()
                }
            }
        }
        flush()
        return sessions
    }

    /** The night that belongs to [dayEpochSeconds]: the longest session ending that morning. */
    fun mainSession(sessions: List<SleepSession>, dayEpochSeconds: Long): SleepSession? {
        val windowStart = dayEpochSeconds - 12 * 3600
        val windowEnd = dayEpochSeconds + 12 * 3600
        return sessions
            .filter { it.endEpochSeconds in windowStart..windowEnd }
            .maxByOrNull { it.asleepMinutes }
    }

    /**
     * Sleep need, built the way a recovery tracker builds it:
     *   baseline need + accrued debt + an allowance for yesterday's strain.
     *
     * Debt is the shortfall carried over from recent nights, repaid gradually rather than all at
     * once, so it is damped and capped. Strain need scales with how hard the previous day was.
     */
    fun need(
        profile: UserProfile,
        recentShortfallMinutes: List<Int>,
        previousDayStrain: Double?,
    ): Triple<Int, Int, Int> {
        val baseline = (profile.baselineSleepNeedHours * 60).roundToInt()

        val debt = recentShortfallMinutes
            .takeLast(4)
            .filter { it > 0 }
            .sumOf { it * 0.35 }
            .roundToInt()
            .coerceIn(0, 120)

        val strainNeed = previousDayStrain
            ?.let { s -> if (s < 8) 0.0 else (s - 8) / (Strain.MAX_STRAIN - 8) * 45.0 }
            ?.roundToInt()
            ?.coerceIn(0, 45)
            ?: 0

        return Triple(baseline + debt + strainNeed, debt, strainNeed)
    }

    fun analyse(
        session: SleepSession?,
        profile: UserProfile,
        recentShortfallMinutes: List<Int>,
        previousDayStrain: Double?,
    ): SleepResult {
        val (needMinutes, debt, strainNeed) = need(profile, recentShortfallMinutes, previousDayStrain)
        val performance = if (session == null || needMinutes == 0) {
            0.0
        } else {
            (session.asleepMinutes.toDouble() / needMinutes).coerceIn(0.0, 1.0)
        }
        return SleepResult(session, needMinutes, performance, debt, strainNeed)
    }
}
