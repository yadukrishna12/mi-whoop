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
package com.miwhoop.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.miwhoop.MiWhoopApp
import com.miwhoop.ble.BandModel
import com.miwhoop.ble.BandScanner
import com.miwhoop.ble.ScanState
import com.miwhoop.data.BandSettings
import com.miwhoop.data.LoggedSetEntity
import com.miwhoop.data.PlannedExercise
import com.miwhoop.data.ProgramDayEntity
import com.miwhoop.data.ProgramEntity
import com.miwhoop.data.SessionEntity
import com.miwhoop.data.SplitTemplates
import com.miwhoop.data.DailyMetricsEntity
import com.miwhoop.data.WeightEntryEntity
import com.miwhoop.data.SyncStatus
import com.miwhoop.metrics.MuscleGroup
import com.miwhoop.metrics.ProgressionTarget
import com.miwhoop.metrics.SleepSession
import com.miwhoop.metrics.UserProfile
import com.miwhoop.sync.BandService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class HeartRateProbe(
    val inProgress: Boolean = false,
    val bpm: Int? = null,
    val error: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = (app as MiWhoopApp).repository
    private val scanner = BandScanner(app)
    private val training = (app as MiWhoopApp).trainingRepository

    val settings: StateFlow<BandSettings?> = repository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val syncStatus: StateFlow<SyncStatus> = repository.status

    private val selectedDay = MutableStateFlow(LocalDate.now())
    val day: StateFlow<LocalDate> = selectedDay.asStateFlow()

    val today: StateFlow<DailyMetricsEntity?> = selectedDay
        .flatMapLatest { repository.observeDay(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Trailing two weeks, oldest first, for the trend strips. */
    val history: StateFlow<List<DailyMetricsEntity>> = selectedDay
        .flatMapLatest { repository.observeRange(it.minusDays(13), it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val yesterday: StateFlow<DailyMetricsEntity?> = history
        .map { rows -> rows.lastOrNull { it.epochDay == selectedDay.value.minusDays(1).toEpochDay() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The staged night for the selected day, for the timeline on the sleep screen. */
    val sleepSession: StateFlow<SleepSession?> = combine(selectedDay, today) { day, _ -> day }
        .mapLatest { repository.sleepSessionFor(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun previousDay() {
        selectedDay.value = selectedDay.value.minusDays(1)
    }

    /** Never walks past today; there is nothing recorded in the future. */
    fun nextDay() {
        val candidate = selectedDay.value.plusDays(1)
        if (!candidate.isAfter(LocalDate.now())) selectedDay.value = candidate
    }

    val canGoForward: StateFlow<Boolean> = selectedDay
        .map { it.isBefore(LocalDate.now()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _scanState = MutableStateFlow<ScanState>(ScanState.Idle)
    val scanState: StateFlow<ScanState> = _scanState.asStateFlow()
    private var scanJob: Job? = null

    /** Runs a bounded scan; the flow completes on its own timeout. */
    fun startScan() {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            scanner.scan().collect { _scanState.value = it }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        val found = when (val state = _scanState.value) {
            is ScanState.Scanning -> state.found
            is ScanState.Finished -> state.found
            else -> emptyList()
        }
        _scanState.value = if (found.isEmpty()) ScanState.Idle else ScanState.Finished(found)
    }

    override fun onCleared() {
        super.onCleared()
        scanJob?.cancel()
    }

    // --- Body ------------------------------------------------------------------------------

    val latestWeight: StateFlow<WeightEntryEntity?> = repository.observeLatestWeight()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Oldest first, so the trend and rate helpers can take the tail. */
    val weightHistory: StateFlow<List<WeightEntryEntity>> =
        repository.observeWeights(LocalDate.now().minusDays(89), LocalDate.now())
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun logWeight(weightKg: Double) {
        if (weightKg <= 0) return
        viewModelScope.launch { repository.logWeight(LocalDate.now(), weightKg) }
    }

    fun setHeightCm(heightCm: Double) {
        if (heightCm <= 0) return
        viewModelScope.launch { repository.setHeightCm(heightCm) }
    }

    // --- Training ---------------------------------------------------------------------------

    val activeProgram: StateFlow<ProgramEntity?> = training.observeActiveProgram()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val programDays: StateFlow<List<ProgramDayEntity>> = activeProgram
        .flatMapLatest { program ->
            if (program == null) flowOf(emptyList()) else training.observeDays(program.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val openSession: StateFlow<SessionEntity?> = training.observeOpenSession()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val sessionSets: StateFlow<List<LoggedSetEntity>> = openSession
        .flatMapLatest { session ->
            if (session == null) flowOf(emptyList()) else training.observeSets(session.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The plan for whichever day the open session belongs to. */
    val plannedExercises: StateFlow<List<PlannedExercise>> = openSession
        .mapLatest { session ->
            session?.programDayId?.let { training.plannedFor(it) } ?: emptyList()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** "Beat 80 kg x 8" per exercise, computed from the last time it was trained. */
    val progressionTargets: StateFlow<Map<String, ProgressionTarget>> =
        combine(plannedExercises, openSession) { planned, session -> planned to session }
            .mapLatest { (planned, session) ->
                if (session == null) return@mapLatest emptyMap()
                planned.mapNotNull { item ->
                    training.progressionFor(item.planned, item.exercise, session.id)
                        ?.let { item.exercise.id to it }
                }.toMap()
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val weeklyVolume: StateFlow<Map<MuscleGroup, Double>> = training.observeWeeklyVolume()
        .mapLatest { training.creditedSets(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun chooseTemplate(key: String) {
        val template = SplitTemplates.byKey(key) ?: return
        viewModelScope.launch { training.createFromTemplate(template) }
    }

    fun startSession(day: ProgramDayEntity) {
        viewModelScope.launch { training.startSession(day.id, day.label) }
    }

    fun logSet(exerciseId: String, weightKg: Double, reps: Int, rir: Int?) {
        val session = openSession.value ?: return
        if (reps <= 0) return
        val index = sessionSets.value.count { it.exerciseId == exerciseId }
        viewModelScope.launch {
            training.logSet(session.id, exerciseId, index, weightKg, reps, rir)
        }
    }

    fun deleteSet(id: Long) {
        viewModelScope.launch { training.deleteSet(id) }
    }

    fun finishSession() {
        val session = openSession.value ?: return
        viewModelScope.launch { training.finishSession(session.id) }
    }

    private val _heartRateProbe = MutableStateFlow(HeartRateProbe())
    val heartRateProbe: StateFlow<HeartRateProbe> = _heartRateProbe.asStateFlow()

    fun selectDay(date: LocalDate) {
        selectedDay.value = date
    }

    fun syncNow() {
        BandService.start(getApplication())
    }

    fun saveBand(mac: String, authKeyHex: String, model: BandModel, onDone: () -> Unit) {
        viewModelScope.launch {
            repository.saveBand(mac, authKeyHex, model)
            onDone()
        }
    }

    fun saveProfile(profile: UserProfile, weightKg: Double) {
        viewModelScope.launch {
            repository.saveProfile(profile, weightKg)
            // Every derived number depends on the profile, so the visible window is recomputed.
            val today = LocalDate.now()
            (0L..13L).forEach { repository.recomputeDay(today.minusDays(it)) }
        }
    }

    fun setKeepDataOnBand(keep: Boolean) {
        viewModelScope.launch { repository.setKeepDataOnBand(keep) }
    }

    fun forgetBand() {
        viewModelScope.launch { repository.forgetBand() }
    }

    fun measureHeartRate() {
        if (_heartRateProbe.value.inProgress) return
        _heartRateProbe.value = HeartRateProbe(inProgress = true)
        viewModelScope.launch {
            val result = repository.measureHeartRateNow()
            _heartRateProbe.value = result.fold(
                onSuccess = { HeartRateProbe(bpm = it) },
                onFailure = { HeartRateProbe(error = it.message ?: "Measurement failed") },
            )
        }
    }
}
