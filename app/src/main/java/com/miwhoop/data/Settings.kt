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

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.miwhoop.ble.BandModel
import com.miwhoop.metrics.Sex
import com.miwhoop.metrics.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "miwhoop_settings")

data class BandSettings(
    val macAddress: String?,
    val authKeyHex: String?,
    val model: BandModel,
    val profile: UserProfile,
    val weightKg: Double,
    /** Centimetres. Null until the user supplies it; BMI is hidden rather than guessed. */
    val heightCm: Double?,
    val periodicHrMinutes: Int,
    val sleepHrEnabled: Boolean,
    /**
     * When true, fetched data is never acknowledged, so the band keeps its own copy and the
     * vendor app can still read it. Defaults to true: re-reading minutes we already hold is
     * cheap and idempotent, whereas destroying data Zepp Life has not seen is not recoverable.
     */
    val keepDataOnBand: Boolean,
    val lastActivitySyncEpochSeconds: Long,
    val lastStressSyncEpochSeconds: Long,
) {
    val isConfigured: Boolean get() = !macAddress.isNullOrBlank() && !authKeyHex.isNullOrBlank()

    /** 32 hex characters, optionally 0x-prefixed or dash/space separated. */
    val authKeyBytes: ByteArray?
        get() = authKeyHex?.let { parseAuthKey(it) }
}

fun parseAuthKey(raw: String): ByteArray? {
    val cleaned = raw.trim()
        .removePrefix("0x")
        .removePrefix("0X")
        .filter { !it.isWhitespace() && it != ':' && it != '-' }
    if (cleaned.length != 32) return null
    if (!cleaned.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
    return ByteArray(16) { i ->
        cleaned.substring(i * 2, i * 2 + 2).toInt(16).toByte()
    }
}

class SettingsStore(private val context: Context) {

    private object Keys {
        val MAC = stringPreferencesKey("mac_address")
        val MODEL = stringPreferencesKey("band_model")
        val AUTH_KEY = stringPreferencesKey("auth_key")
        val AGE = intPreferencesKey("age")
        val SEX = stringPreferencesKey("sex")
        val MAX_HR = intPreferencesKey("max_hr_override")
        val SLEEP_NEED = doublePreferencesKey("sleep_need_hours")
        val WEIGHT = doublePreferencesKey("weight_kg")
        val HEIGHT = doublePreferencesKey("height_cm")
        val HR_INTERVAL = intPreferencesKey("periodic_hr_minutes")
        val SLEEP_HR = booleanPreferencesKey("sleep_hr_enabled")
        val KEEP_DATA = booleanPreferencesKey("keep_data_on_band")
        val LAST_ACTIVITY_SYNC = longPreferencesKey("last_activity_sync")
        val LAST_STRESS_SYNC = longPreferencesKey("last_stress_sync")
    }

    val settings: Flow<BandSettings> = context.dataStore.data.map { prefs ->
        BandSettings(
            macAddress = prefs[Keys.MAC],
            authKeyHex = prefs[Keys.AUTH_KEY],
            model = BandModel.fromNameOrNull(prefs[Keys.MODEL]) ?: BandModel.MI_BAND_5,
            profile = UserProfile(
                age = prefs[Keys.AGE] ?: 30,
                sex = prefs[Keys.SEX]?.let { runCatching { Sex.valueOf(it) }.getOrNull() }
                    ?: Sex.UNSPECIFIED,
                maxHeartRateOverride = prefs[Keys.MAX_HR]?.takeIf { it > 0 },
                baselineSleepNeedHours = prefs[Keys.SLEEP_NEED] ?: 8.0,
            ),
            weightKg = prefs[Keys.WEIGHT] ?: 70.0,
            heightCm = prefs[Keys.HEIGHT]?.takeIf { it > 0 },
            periodicHrMinutes = prefs[Keys.HR_INTERVAL] ?: 1,
            sleepHrEnabled = prefs[Keys.SLEEP_HR] ?: true,
            keepDataOnBand = prefs[Keys.KEEP_DATA] ?: true,
            lastActivitySyncEpochSeconds = prefs[Keys.LAST_ACTIVITY_SYNC] ?: 0L,
            lastStressSyncEpochSeconds = prefs[Keys.LAST_STRESS_SYNC] ?: 0L,
        )
    }

    suspend fun current(): BandSettings = settings.first()

    suspend fun setBand(mac: String, authKeyHex: String, model: BandModel) {
        context.dataStore.edit {
            it[Keys.MAC] = mac.uppercase()
            it[Keys.AUTH_KEY] = authKeyHex.trim()
            it[Keys.MODEL] = model.name
        }
    }

    suspend fun setProfile(profile: UserProfile, weightKg: Double) {
        context.dataStore.edit {
            it[Keys.AGE] = profile.age
            it[Keys.SEX] = profile.sex.name
            it[Keys.SLEEP_NEED] = profile.baselineSleepNeedHours
            it[Keys.WEIGHT] = weightKg
            profile.maxHeartRateOverride?.let { hr -> it[Keys.MAX_HR] = hr }
                ?: it.remove(Keys.MAX_HR)
        }
    }

    suspend fun setHeightCm(heightCm: Double) {
        context.dataStore.edit { it[Keys.HEIGHT] = heightCm }
    }

    suspend fun setHrPreferences(periodicMinutes: Int, sleepHrEnabled: Boolean) {
        context.dataStore.edit {
            it[Keys.HR_INTERVAL] = periodicMinutes
            it[Keys.SLEEP_HR] = sleepHrEnabled
        }
    }

    suspend fun setKeepDataOnBand(keep: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_DATA] = keep }
    }

    suspend fun setLastActivitySync(epochSeconds: Long) {
        context.dataStore.edit { it[Keys.LAST_ACTIVITY_SYNC] = epochSeconds }
    }

    suspend fun setLastStressSync(epochSeconds: Long) {
        context.dataStore.edit { it[Keys.LAST_STRESS_SYNC] = epochSeconds }
    }

    suspend fun clearBand() {
        context.dataStore.edit {
            it.remove(Keys.MAC)
            it.remove(Keys.AUTH_KEY)
            it.remove(Keys.MODEL)
            it.remove(Keys.LAST_ACTIVITY_SYNC)
            it.remove(Keys.LAST_STRESS_SYNC)
        }
    }
}
