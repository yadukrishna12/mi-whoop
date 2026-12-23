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
package com.miwhoop.data

/**
 * A slot in a template day. Rep ranges follow the usual split: compounds lower and heavier,
 * isolation higher, with a rep or two kept in reserve on the compounds where fatigue costs most.
 */
data class TemplateExercise(
    val exerciseId: String,
    val sets: Int,
    val repLow: Int,
    val repHigh: Int,
    val targetRir: Int = 2,
)

data class TemplateDay(val label: String, val exercises: List<TemplateExercise>)

data class SplitTemplate(
    val key: String,
    val name: String,
    val daysPerWeek: Int,
    /** One line on who it suits, not marketing. */
    val suitedTo: String,
    val days: List<TemplateDay>,
)

private fun compound(id: String, sets: Int = 3, low: Int = 6, high: Int = 10) =
    TemplateExercise(id, sets, low, high, targetRir = 2)

private fun isolation(id: String, sets: Int = 3, low: Int = 10, high: Int = 15) =
    TemplateExercise(id, sets, low, high, targetRir = 1)

/**
 * The starting points. Every one of these is editable afterwards — they exist so nobody has to
 * build a programme from an empty screen, not because any of them is uniquely correct.
 */
object SplitTemplates {

    val pushPullLegs = SplitTemplate(
        key = "ppl",
        name = "Push / Pull / Legs",
        daysPerWeek = 6,
        suitedTo = "Each muscle roughly twice a week. The usual pick for building size.",
        days = listOf(
            TemplateDay(
                "Push A",
                listOf(
                    compound("barbell-bench-press", sets = 4),
                    compound("incline-dumbbell-press"),
                    compound("overhead-press"),
                    isolation("lateral-raise", low = 12, high = 20),
                    isolation("triceps-pushdown"),
                ),
            ),
            TemplateDay(
                "Pull A",
                listOf(
                    compound("pull-up", sets = 4),
                    compound("barbell-row"),
                    compound("seated-cable-row"),
                    isolation("face-pull", low = 12, high = 20),
                    isolation("barbell-curl"),
                ),
            ),
            TemplateDay(
                "Legs A",
                listOf(
                    compound("back-squat", sets = 4),
                    compound("romanian-deadlift"),
                    compound("leg-press"),
                    isolation("lying-leg-curl"),
                    isolation("standing-calf-raise", low = 10, high = 20),
                ),
            ),
            TemplateDay(
                "Push B",
                listOf(
                    compound("incline-barbell-press", sets = 4),
                    compound("dumbbell-bench-press"),
                    compound("dumbbell-shoulder-press"),
                    isolation("cable-lateral-raise", low = 12, high = 20),
                    isolation("overhead-triceps-extension"),
                ),
            ),
            TemplateDay(
                "Pull B",
                listOf(
                    compound("deadlift", sets = 3, low = 4, high = 6),
                    compound("lat-pulldown"),
                    compound("dumbbell-row"),
                    isolation("rear-delt-fly", low = 12, high = 20),
                    isolation("hammer-curl"),
                ),
            ),
            TemplateDay(
                "Legs B",
                listOf(
                    compound("front-squat", sets = 4),
                    compound("hip-thrust"),
                    compound("bulgarian-split-squat"),
                    isolation("seated-leg-curl"),
                    isolation("seated-calf-raise", low = 10, high = 20),
                ),
            ),
        ),
    )

    val upperLower = SplitTemplate(
        key = "upper-lower",
        name = "Upper / Lower",
        daysPerWeek = 4,
        suitedTo = "Even frequency with more rest. Forgiving if life gets busy.",
        days = listOf(
            TemplateDay(
                "Upper A",
                listOf(
                    compound("barbell-bench-press", sets = 4),
                    compound("barbell-row", sets = 4),
                    compound("overhead-press"),
                    compound("lat-pulldown"),
                    isolation("barbell-curl"),
                    isolation("triceps-pushdown"),
                ),
            ),
            TemplateDay(
                "Lower A",
                listOf(
                    compound("back-squat", sets = 4),
                    compound("romanian-deadlift"),
                    compound("leg-press"),
                    isolation("lying-leg-curl"),
                    isolation("standing-calf-raise", low = 10, high = 20),
                ),
            ),
            TemplateDay(
                "Upper B",
                listOf(
                    compound("incline-dumbbell-press", sets = 4),
                    compound("pull-up", sets = 4),
                    compound("dumbbell-shoulder-press"),
                    compound("seated-cable-row"),
                    isolation("hammer-curl"),
                    isolation("skull-crusher"),
                ),
            ),
            TemplateDay(
                "Lower B",
                listOf(
                    compound("deadlift", sets = 3, low = 4, high = 6),
                    compound("hack-squat"),
                    compound("hip-thrust"),
                    isolation("seated-leg-curl"),
                    isolation("seated-calf-raise", low = 10, high = 20),
                ),
            ),
        ),
    )

    val broSplit = SplitTemplate(
        key = "bro",
        name = "Bro split",
        daysPerWeek = 5,
        suitedTo = "One muscle a day. Big sessions, but each muscle trained only once a week.",
        days = listOf(
            TemplateDay(
                "Chest",
                listOf(
                    compound("barbell-bench-press", sets = 4),
                    compound("incline-dumbbell-press", sets = 4),
                    compound("dip"),
                    isolation("cable-fly"),
                    isolation("pec-deck"),
                ),
            ),
            TemplateDay(
                "Back",
                listOf(
                    compound("deadlift", sets = 3, low = 4, high = 6),
                    compound("pull-up", sets = 4),
                    compound("barbell-row", sets = 4),
                    compound("seated-cable-row"),
                    isolation("straight-arm-pulldown"),
                ),
            ),
            TemplateDay(
                "Shoulders",
                listOf(
                    compound("overhead-press", sets = 4),
                    compound("dumbbell-shoulder-press"),
                    isolation("lateral-raise", sets = 4, low = 12, high = 20),
                    isolation("rear-delt-fly", low = 12, high = 20),
                    isolation("shrug"),
                ),
            ),
            TemplateDay(
                "Arms",
                listOf(
                    compound("close-grip-bench-press", sets = 4),
                    isolation("barbell-curl", sets = 4),
                    isolation("triceps-pushdown"),
                    isolation("incline-dumbbell-curl"),
                    isolation("overhead-triceps-extension"),
                ),
            ),
            TemplateDay(
                "Legs",
                listOf(
                    compound("back-squat", sets = 4),
                    compound("romanian-deadlift"),
                    compound("leg-press"),
                    isolation("leg-extension"),
                    isolation("standing-calf-raise", low = 10, high = 20),
                ),
            ),
        ),
    )

    val fullBody = SplitTemplate(
        key = "full-body",
        name = "Full body",
        daysPerWeek = 3,
        suitedTo = "Highest frequency per muscle. A strong choice on limited days.",
        days = listOf(
            TemplateDay(
                "Full body A",
                listOf(
                    compound("back-squat", sets = 4),
                    compound("barbell-bench-press", sets = 4),
                    compound("barbell-row"),
                    isolation("lateral-raise", low = 12, high = 20),
                    isolation("plank", sets = 3, low = 30, high = 60),
                ),
            ),
            TemplateDay(
                "Full body B",
                listOf(
                    compound("deadlift", sets = 3, low = 4, high = 6),
                    compound("overhead-press", sets = 4),
                    compound("lat-pulldown"),
                    compound("leg-press"),
                    isolation("barbell-curl"),
                ),
            ),
            TemplateDay(
                "Full body C",
                listOf(
                    compound("front-squat", sets = 4),
                    compound("incline-dumbbell-press", sets = 4),
                    compound("seated-cable-row"),
                    isolation("lying-leg-curl"),
                    isolation("triceps-pushdown"),
                ),
            ),
        ),
    )

    val arnold = SplitTemplate(
        key = "arnold",
        name = "Arnold split",
        daysPerWeek = 6,
        suitedTo = "Chest and back, shoulders and arms, legs — twice over.",
        days = listOf(
            TemplateDay(
                "Chest & Back A",
                listOf(
                    compound("barbell-bench-press", sets = 4),
                    compound("barbell-row", sets = 4),
                    compound("incline-dumbbell-press"),
                    compound("pull-up"),
                    isolation("cable-fly"),
                ),
            ),
            TemplateDay(
                "Shoulders & Arms A",
                listOf(
                    compound("overhead-press", sets = 4),
                    isolation("lateral-raise", sets = 4, low = 12, high = 20),
                    isolation("barbell-curl"),
                    isolation("triceps-pushdown"),
                    isolation("hammer-curl"),
                ),
            ),
            TemplateDay(
                "Legs A",
                listOf(
                    compound("back-squat", sets = 4),
                    compound("romanian-deadlift"),
                    compound("leg-press"),
                    isolation("lying-leg-curl"),
                    isolation("standing-calf-raise", low = 10, high = 20),
                ),
            ),
            TemplateDay(
                "Chest & Back B",
                listOf(
                    compound("incline-barbell-press", sets = 4),
                    compound("t-bar-row", sets = 4),
                    compound("dumbbell-bench-press"),
                    compound("lat-pulldown"),
                    isolation("straight-arm-pulldown"),
                ),
            ),
            TemplateDay(
                "Shoulders & Arms B",
                listOf(
                    compound("dumbbell-shoulder-press", sets = 4),
                    isolation("cable-lateral-raise", sets = 4, low = 12, high = 20),
                    isolation("preacher-curl"),
                    isolation("skull-crusher"),
                    isolation("cable-curl"),
                ),
            ),
            TemplateDay(
                "Legs B",
                listOf(
                    compound("front-squat", sets = 4),
                    compound("hip-thrust"),
                    compound("bulgarian-split-squat"),
                    isolation("seated-leg-curl"),
                    isolation("seated-calf-raise", low = 10, high = 20),
                ),
            ),
        ),
    )

    val all = listOf(pushPullLegs, upperLower, broSplit, fullBody, arnold)

    fun byKey(key: String): SplitTemplate? = all.firstOrNull { it.key == key }
}
