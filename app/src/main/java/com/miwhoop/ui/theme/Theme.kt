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
package com.miwhoop.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.miwhoop.metrics.RecoveryBand

/**
 * A deliberately dark, low-chroma ground so the three metric colours carry all the signal:
 * strain reads cool, recovery reads as a traffic light, sleep reads violet.
 */
object MiWhoopColors {
    val Background = Color(0xFF070A0F)
    val Surface = Color(0xFF10151D)
    val SurfaceRaised = Color(0xFF1A212C)
    val Outline = Color(0xFF2A3340)

    val OnSurface = Color(0xFFE8EDF5)
    val Muted = Color(0xFF8795A8)
    val Faint = Color(0xFF5A6778)

    val Strain = Color(0xFF2FB8FF)
    val Sleep = Color(0xFF8B7CFF)

    val RecoveryGreen = Color(0xFF00E39A)
    val RecoveryYellow = Color(0xFFFFC94A)
    val RecoveryRed = Color(0xFFFF4D6A)

    val SleepDeep = Color(0xFF4A3FC4)
    val SleepRem = Color(0xFF8B7CFF)
    val SleepLight = Color(0xFFB9B2FF)
    val SleepAwake = Color(0xFF3A4452)

    fun recovery(band: RecoveryBand): Color = when (band) {
        RecoveryBand.GREEN -> RecoveryGreen
        RecoveryBand.YELLOW -> RecoveryYellow
        RecoveryBand.RED -> RecoveryRed
    }
}

private val DarkScheme = darkColorScheme(
    primary = MiWhoopColors.Strain,
    onPrimary = MiWhoopColors.Background,
    secondary = MiWhoopColors.RecoveryGreen,
    background = MiWhoopColors.Background,
    onBackground = MiWhoopColors.OnSurface,
    surface = MiWhoopColors.Surface,
    onSurface = MiWhoopColors.OnSurface,
    surfaceVariant = MiWhoopColors.SurfaceRaised,
    onSurfaceVariant = MiWhoopColors.Muted,
    outline = MiWhoopColors.Outline,
    error = MiWhoopColors.RecoveryRed,
)

private val MiWhoopTypography = Typography(
    displayLarge = TextStyle(
        fontSize = 64.sp, fontWeight = FontWeight.Light, letterSpacing = (-2).sp,
    ),
    displayMedium = TextStyle(
        fontSize = 44.sp, fontWeight = FontWeight.Light, letterSpacing = (-1).sp,
    ),
    headlineSmall = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal),
    labelSmall = TextStyle(
        fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.8.sp,
    ),
)

@Composable
fun MiWhoopTheme(
    @Suppress("UNUSED_PARAMETER") darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    // The app is dark-only on purpose: it is mostly read at night and in the gym.
    MaterialTheme(
        colorScheme = DarkScheme,
        typography = MiWhoopTypography,
        content = content,
    )
}
