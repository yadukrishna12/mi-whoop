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
import android.util.Log
import com.miwhoop.ble.ActivityMinute
import com.miwhoop.ble.BandClient
import com.miwhoop.ble.BandModel
import com.miwhoop.ble.BandException
import com.miwhoop.ble.FetchOperation
import com.miwhoop.ble.StressMinute
import com.miwhoop.metrics.Physiology
import com.miwhoop.metrics.Recovery
import com.miwhoop.metrics.Sleep
import com.miwhoop.metrics.SleepSession
import com.miwhoop.metrics.Strain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar
import java.util.GregorianCalendar

private const val TAG = "BandRepository"

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data class Running(val step: String) : SyncStatus
    data class Success(
        val activityMinutes: Int,
        val stressMinutes: Int,
        val batteryPercent: Int?,
        val finishedAt: Long,
    ) : SyncStatus
    data class Failed(val message: String) : SyncStatus
}

class BandRepository(
    private val context: Context,
    private val db: MiWhoopDatabase = MiWhoopDatabase.get(context),
    private val settingsStore: SettingsStore = SettingsStore(context),
) {
    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val status = _status.asStateFlow()

    val settings: Flow<BandSettings> get() = settingsStore.settings

    fun observeDay(day: LocalDate): Flow<DailyMetricsEntity?> =
        db.dailyMetricsDao().observeDay(day.toEpochDay())

    fun observeRange(from: LocalDate, to: LocalDate): Flow<List<DailyMetricsEntity>> =
        db.dailyMetricsDao().observeRange(from.toEpochDay(), to.toEpochDay())

    /**
     * The night that belongs to [day]: the one that ended that morning. Same window the metric
     * recomputation uses, so the screen and the score can never disagree.
     */
    suspend fun sleepSessionFor(day: LocalDate): SleepSession? = withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        val settings = settingsStore.current()
        val nightStart = day.minusDays(1).atStartOfDay(zone).plusHours(12).toEpochSecond()
        val nightEnd = day.atStartOfDay(zone).plusHours(12).toEpochSecond()
        val minutes = db.activityDao().between(nightStart, nightEnd).map { it.toDomain() }
        val sessions = Sleep.sessions(minutes, stagesKnown = settings.model.hasSleepStages)
        Sleep.mainSession(sessions, day.atStartOfDay(zone).toEpochSecond())
    }

    suspend fun activityMinutesFor(day: LocalDate): List<ActivityMinuteEntity> {
        val zone = ZoneId.systemDefault()
        val from = day.atStartOfDay(zone).toEpochSecond()
        val to = day.plusDays(1).atStartOfDay(zone).toEpochSecond() - 1
        return db.activityDao().between(from, to)
    }

    // --- Sync ---------------------------------------------------------------------------------

    /**
     * One full sync pass: connect, authenticate, replay everything recorded since the last
     * successful sync, persist it, and recompute the affected days.
     */
    suspend fun sync(): SyncStatus = withContext(Dispatchers.IO) {
        val settings = settingsStore.current()
        val mac = settings.macAddress
        val key = settings.authKeyBytes

        if (mac.isNullOrBlank()) {
            return@withContext fail("No band configured")
        }
        if (key == null) {
            return@withContext fail("Auth key is not 32 hex characters")
        }

        val client = BandClient(context, mac, key)
        try {
            _status.value = SyncStatus.Running("Connecting")
            client.connect()

            _status.value = SyncStatus.Running("Authenticating")
            client.authenticate()

            val battery = runCatching { client.readBattery() }.getOrNull()

            // Make sure the band keeps recording densely enough to be worth syncing.
            runCatching {
                client.setPeriodicHrInterval(settings.periodicHrMinutes)
                client.setSleepHrMeasurement(settings.sleepHrEnabled)
            }.onFailure { Log.w(TAG, "could not apply HR preferences", it) }

            val fetcher = FetchOperation(client, settings.model, settings.keepDataOnBand)

            _status.value = SyncStatus.Running("Fetching activity")
            val activitySince = calendarFor(
                settings.lastActivitySyncEpochSeconds,
                fallbackDaysBack = 7,
            )
            val activity = fetcher.fetchActivity(activitySince)

            // A Band 4 has no stress channel at all, so there is nothing to ask it for.
            val stress = if (settings.model.hasStress) {
                _status.value = SyncStatus.Running("Fetching stress")
                val stressSince = calendarFor(
                    settings.lastStressSyncEpochSeconds,
                    fallbackDaysBack = 7,
                )
                runCatching { fetcher.fetchStress(stressSince) }
                    .onFailure { Log.w(TAG, "stress fetch failed; continuing without it", it) }
                    .getOrDefault(emptyList())
            } else {
                emptyList()
            }

            _status.value = SyncStatus.Running("Saving")
            persist(activity, stress)

            activity.maxOfOrNull { it.epochSeconds }
                ?.let { settingsStore.setLastActivitySync(it + 60) }
            stress.maxOfOrNull { it.epochSeconds }
                ?.let { settingsStore.setLastStressSync(it + 60) }

            _status.value = SyncStatus.Running("Computing metrics")
            recomputeAffectedDays(activity, stress)

            SyncStatus.Success(
                activityMinutes = activity.size,
                stressMinutes = stress.size,
                batteryPercent = battery,
                finishedAt = System.currentTimeMillis(),
            ).also { _status.value = it }
        } catch (e: BandException) {
            Log.w(TAG, "sync failed: ${e.message}")
            fail(e.message ?: "Band error")
        } catch (e: Exception) {
            Log.e(TAG, "sync failed", e)
            fail(e.message ?: e::class.java.simpleName)
        } finally {
            client.close()
        }
    }

    /** One-shot PPG reading. Separate from sync because it needs the band on the wrist. */
    suspend fun measureHeartRateNow(): Result<Int> = withContext(Dispatchers.IO) {
        val settings = settingsStore.current()
        val mac = settings.macAddress ?: return@withContext Result.failure(
            BandException("No band configured"),
        )
        val key = settings.authKeyBytes ?: return@withContext Result.failure(
            BandException("Auth key is not 32 hex characters"),
        )
        val client = BandClient(context, mac, key)
        try {
            client.connect()
            client.authenticate()
            Result.success(client.measureHeartRateNow())
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            client.close()
        }
    }

    private fun fail(message: String): SyncStatus =
        SyncStatus.Failed(message).also { _status.value = it }

    private fun calendarFor(epochSeconds: Long, fallbackDaysBack: Int): Calendar {
        val calendar = GregorianCalendar()
        if (epochSeconds > 0) {
            calendar.timeInMillis = epochSeconds * 1000
        } else {
            calendar.add(Calendar.DAY_OF_MONTH, -fallbackDaysBack)
        }
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar
    }

    private suspend fun persist(activity: List<ActivityMinute>, stress: List<StressMinute>) {
        if (activity.isNotEmpty()) {
            db.activityDao().insertAll(
                activity.map {
                    ActivityMinuteEntity(
                        epochSeconds = it.epochSeconds,
                        rawKind = it.rawKind,
                        intensity = it.intensity,
                        steps = it.steps,
                        heartRate = it.heartRate,
                        sleep = it.sleep,
                        deepSleep = it.deepSleep,
                        remSleep = it.remSleep,
                    )
                },
            )
        }
        if (stress.isNotEmpty()) {
            db.stressDao().insertAll(
                stress.map { StressMinuteEntity(it.epochSeconds, it.stress) },
            )
        }
    }

    private suspend fun recomputeAffectedDays(
        activity: List<ActivityMinute>,
        stress: List<StressMinute>,
    ) {
        val zone = ZoneId.systemDefault()
        val days = buildSet {
            activity.forEach {
                add(Instant.ofEpochSecond(it.epochSeconds).atZone(zone).toLocalDate())
            }
            stress.forEach {
                add(Instant.ofEpochSecond(it.epochSeconds).atZone(zone).toLocalDate())
            }
            // A night that ends after midnight belongs to the following day too.
            toList().forEach { add(it.plusDays(1)) }
        }
        days.sorted().forEach { recomputeDay(it) }
    }

    /**
     * Recomputes one day's metrics.
     *
     * Strain comes from that calendar day's minutes. Sleep and recovery come from the night that
     * *ended* that morning, which is the convention a recovery tracker uses: today's recovery
     * score reflects last night.
     */
    suspend fun recomputeDay(day: LocalDate) = withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        val settings = settingsStore.current()
        val profile = settings.profile

        val dayStart = day.atStartOfDay(zone).toEpochSecond()
        val dayEnd = day.plusDays(1).atStartOfDay(zone).toEpochSecond() - 1

        val dayMinutes = db.activityDao().between(dayStart, dayEnd).map { it.toDomain() }

        // Night window: yesterday noon through today noon.
        val nightStart = day.minusDays(1).atStartOfDay(zone).plusHours(12).toEpochSecond()
        val nightEnd = day.atStartOfDay(zone).plusHours(12).toEpochSecond()
        val nightMinutes = db.activityDao().between(nightStart, nightEnd).map { it.toDomain() }

        val sessions = Sleep.sessions(nightMinutes, stagesKnown = settings.model.hasSleepStages)
        val session = Sleep.mainSession(sessions, dayStart)

        val history = db.dailyMetricsDao().before(day.toEpochDay(), limit = 30).reversed()

        val restingHr = session
            ?.let { Physiology.restingHeartRate(it.minutes.map { m -> m.heartRate }) }
            ?: history.lastOrNull { it.restingHeartRate != null }?.restingHeartRate
            ?: dayMinutes.filter { it.hasHeartRate }.minOfOrNull { it.heartRate }

        val strain = if (restingHr != null) {
            Strain.compute(dayMinutes, profile, restingHr, settings.weightKg)
        } else {
            null
        }

        val previousDayStrain = history.lastOrNull()?.strain
        val recentShortfalls = history.takeLast(4).map {
            (it.sleepNeedMinutes - it.asleepMinutes).coerceAtLeast(0)
        }
        val sleepResult = Sleep.analyse(session, profile, recentShortfalls, previousDayStrain)

        val stressMinutes = session?.let {
            db.stressDao()
                .between(it.startEpochSeconds, it.endEpochSeconds)
                .map { row -> StressMinute(row.epochSeconds, row.stress) }
        } ?: emptyList()

        val hrvProxy = Recovery.hrvProxy(session, stressMinutes)

        val recovery = Recovery.compute(
            hrvProxyToday = hrvProxy,
            hrvProxyHistory = history.mapNotNull { it.hrvProxy },
            restingHrToday = restingHr,
            restingHrHistory = history.mapNotNull { it.restingHeartRate?.toDouble() },
            sleepPerformance = session?.let { sleepResult.performance },
        )

        db.dailyMetricsDao().upsert(
            DailyMetricsEntity(
                epochDay = day.toEpochDay(),
                strain = strain?.strain ?: 0.0,
                trimp = strain?.trimp ?: 0.0,
                recovery = recovery.score,
                recoveryConfidence = recovery.confidence,
                hrvProxy = hrvProxy,
                restingHeartRate = restingHr,
                asleepMinutes = session?.asleepMinutes ?: 0,
                sleepNeedMinutes = sleepResult.needMinutes,
                sleepPerformance = sleepResult.performance,
                deepMinutes = session?.deepMinutes ?: 0,
                remMinutes = session?.remMinutes ?: 0,
                lightMinutes = session?.lightMinutes ?: 0,
                awakeMinutes = session?.awakeMinutes ?: 0,
                disturbances = session?.disturbances ?: 0,
                steps = strain?.steps ?: dayMinutes.sumOf { it.steps },
                activeCalories = strain?.activeCalories ?: 0,
                averageHeartRate = strain?.averageHeartRate,
                peakHeartRate = strain?.peakHeartRate,
                hrCoverageMinutes = strain?.minutesWithHeartRate ?: 0,
                computedAtEpochSeconds = System.currentTimeMillis() / 1000,
            ),
        )
    }

    // --- Body ------------------------------------------------------------------------------

    fun observeLatestWeight(): Flow<WeightEntryEntity?> = db.weightDao().observeLatest()

    fun observeWeights(from: LocalDate, to: LocalDate): Flow<List<WeightEntryEntity>> =
        db.weightDao().observeRange(from.toEpochDay(), to.toEpochDay())

    /**
     * Records a weigh-in and keeps the profile weight in step, since the calorie estimate reads
     * from the profile rather than the log.
     */
    suspend fun logWeight(day: LocalDate, weightKg: Double) = withContext(Dispatchers.IO) {
        db.weightDao().upsert(WeightEntryEntity(day.toEpochDay(), weightKg))
        val settings = settingsStore.current()
        settingsStore.setProfile(settings.profile, weightKg)
    }

    suspend fun setHeightCm(heightCm: Double) = settingsStore.setHeightCm(heightCm)

    suspend fun saveBand(mac: String, authKeyHex: String, model: BandModel) =
        settingsStore.setBand(mac, authKeyHex, model)

    suspend fun saveProfile(profile: com.miwhoop.metrics.UserProfile, weightKg: Double) =
        settingsStore.setProfile(profile, weightKg)

    suspend fun setKeepDataOnBand(keep: Boolean) = settingsStore.setKeepDataOnBand(keep)

    suspend fun forgetBand() = settingsStore.clearBand()
}

fun ActivityMinuteEntity.toDomain() = ActivityMinute(
    epochSeconds = epochSeconds,
    rawKind = rawKind,
    intensity = intensity,
    steps = steps,
    heartRate = heartRate,
    sleep = sleep,
    deepSleep = deepSleep,
    remSleep = remSleep,
)
