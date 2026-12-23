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

enum class MuscleGroup(val label: String) {
    CHEST("Chest"),
    BACK("Back"),
    SHOULDERS("Shoulders"),
    BICEPS("Biceps"),
    TRICEPS("Triceps"),
    QUADS("Quads"),
    HAMSTRINGS("Hamstrings"),
    GLUTES("Glutes"),
    CALVES("Calves"),
    CORE("Core"),
    FOREARMS("Forearms"),
    TRAPS("Traps"),
    ;

    companion object {
        fun parse(raw: String): MuscleGroup? =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
    }
}

enum class Equipment(val label: String) {
    BARBELL("Barbell"),
    DUMBBELL("Dumbbell"),
    MACHINE("Machine"),
    CABLE("Cable"),
    BODYWEIGHT("Bodyweight"),
    KETTLEBELL("Kettlebell"),
    BAND("Band"),
    OTHER("Other"),
    ;

    companion object {
        fun parse(raw: String): Equipment =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: OTHER
    }
}

/** How much a muscle is credited for one set. See [Volume]. */
enum class MuscleRole(val fraction: Double) {
    PRIMARY(1.0),
    SECONDARY(0.5),
}

/**
 * How hard a set was taken, in reps left in reserve.
 *
 * Hypertrophy rises continuously as a set ends closer to failure across roughly 0-5 RIR, so this
 * is what decides whether a set counts toward weekly volume at all. Logging it is optional; an
 * unknown RIR is treated as unknown rather than assumed.
 */
object Effort {
    /**
     * A set at or under this RIR counts as a hard set. 4 is deliberately permissive: the evidence
     * is a gradient, not a cliff, and being strict would under-count honest work.
     */
    const val HARD_SET_MAX_RIR = 4

    /** A set with no RIR recorded is credited, since most people log only what they did. */
    fun isHardSet(rir: Int?): Boolean = rir == null || rir <= HARD_SET_MAX_RIR
}

object Volume {

    /**
     * Weekly sets credited to each muscle, counting indirect work fractionally.
     *
     * A bench press trains chest directly and triceps indirectly; counting both as whole sets
     * overstates arms, and counting only the chest understates them. The 2025 dose-response
     * meta-regression found this distinction matters for predicting adaptation. The 0.5 figure
     * for indirect work is a convention, not a finding — see docs/evidence.md.
     */
    fun creditedSets(
        sets: List<SetRecord>,
        muscles: (String) -> Map<MuscleGroup, MuscleRole>,
    ): Map<MuscleGroup, Double> {
        val totals = mutableMapOf<MuscleGroup, Double>()
        for (set in sets) {
            if (!Effort.isHardSet(set.rir)) continue
            for ((muscle, role) in muscles(set.exerciseId)) {
                totals[muscle] = (totals[muscle] ?: 0.0) + role.fraction
            }
        }
        return totals
    }

    /** Sets x reps x load. The lifting equivalent of a day's load, kept apart from strain. */
    fun load(sets: List<SetRecord>): Double =
        sets.sumOf { it.weightKg * it.reps }
}

/** The minimal shape the volume maths needs; the database row maps onto this. */
data class SetRecord(
    val exerciseId: String,
    val weightKg: Double,
    val reps: Int,
    val rir: Int?,
)

object Strength {

    /**
     * Epley one-rep-max estimate, extended with reps in reserve.
     *
     * A set stopped three reps short is evidence about a heavier set than its rep count suggests,
     * so reserve is folded in. Without an RIR the set is treated as taken to failure, which makes
     * the estimate conservative rather than inflated.
     */
    fun estimateOneRepMax(weightKg: Double, reps: Int, rir: Int? = null): Double? {
        if (weightKg <= 0 || reps <= 0) return null
        val repsToFailure = reps + (rir ?: 0)
        if (repsToFailure > 30) return null
        return weightKg * (1 + repsToFailure / 30.0)
    }

    fun bestEstimate(sets: List<SetRecord>): Double? =
        sets.mapNotNull { estimateOneRepMax(it.weightKg, it.reps, it.rir) }.maxOrNull()
}

/** What to aim for this session, given what happened last time. */
data class ProgressionTarget(
    val weightKg: Double,
    val reps: Int,
    val reason: String,
)

object Progression {

    /**
     * Double progression: work up the rep range at a fixed load, then add weight and drop back to
     * the bottom of the range.
     *
     * It is the simplest rule that keeps the stimulus rising without requiring the user to make a
     * judgement call every session, which is the behaviour that actually drives growth.
     */
    fun next(
        lastSets: List<SetRecord>,
        repLow: Int,
        repHigh: Int,
        targetRir: Int,
        incrementKg: Double,
    ): ProgressionTarget? {
        if (lastSets.isEmpty()) return null
        val topWeight = lastSets.maxOf { it.weightKg }
        val atTopWeight = lastSets.filter { it.weightKg >= topWeight - 0.01 }
        if (atTopWeight.isEmpty()) return null

        val clearedRange = atTopWeight.all { it.reps >= repHigh }
        val effortWasThere = atTopWeight.all { (it.rir ?: 0) <= targetRir }

        return if (clearedRange && effortWasThere) {
            ProgressionTarget(
                weightKg = topWeight + incrementKg,
                reps = repLow,
                reason = "You cleared ${repHigh} reps on every set — add weight",
            )
        } else {
            val best = atTopWeight.maxOf { it.reps }
            ProgressionTarget(
                weightKg = topWeight,
                reps = (best + 1).coerceAtMost(repHigh),
                reason = "Beat ${formatWeight(topWeight)} x $best",
            )
        }
    }

    /** Smallest jump worth making, by equipment. Dumbbells move in bigger steps than a bar. */
    fun defaultIncrementKg(equipment: Equipment): Double = when (equipment) {
        Equipment.BARBELL -> 2.5
        Equipment.MACHINE, Equipment.CABLE -> 2.5
        Equipment.DUMBBELL, Equipment.KETTLEBELL -> 2.0
        Equipment.BODYWEIGHT, Equipment.BAND, Equipment.OTHER -> 0.0
    }
}

fun formatWeight(kg: Double): String =
    if (kg % 1.0 == 0.0) "${kg.roundToInt()} kg" else "%.1f kg".format(kg)
