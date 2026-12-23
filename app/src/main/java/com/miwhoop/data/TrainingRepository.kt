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
import com.miwhoop.metrics.Equipment
import com.miwhoop.metrics.MuscleGroup
import com.miwhoop.metrics.MuscleRole
import com.miwhoop.metrics.Progression
import com.miwhoop.metrics.ProgressionTarget
import com.miwhoop.metrics.SetRecord
import com.miwhoop.metrics.Strength
import com.miwhoop.metrics.Volume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

private const val TAG = "TrainingRepository"

/** A programme exercise joined to its library entry, which is what the UI needs. */
data class PlannedExercise(
    val planned: ProgramExerciseEntity,
    val exercise: ExerciseEntity,
)

class TrainingRepository(
    private val context: Context,
    private val db: MiWhoopDatabase = MiWhoopDatabase.get(context),
) {

    // --- Library ------------------------------------------------------------------------------

    /**
     * Loads the bundled exercise library the first time, and tops up with any entries added to
     * the asset since. Uses IGNORE on conflict so a user's edits are never overwritten.
     */
    suspend fun seedLibrary() = withContext(Dispatchers.IO) {
        val parsed = runCatching { parseLibraryAsset() }
            .onFailure { Log.e(TAG, "could not read exercises.json", it) }
            .getOrDefault(emptyList())
        if (parsed.isEmpty()) return@withContext
        db.exerciseDao().insertAll(parsed)
        Log.i(TAG, "exercise library: ${db.exerciseDao().count()} entries")
    }

    private fun parseLibraryAsset(): List<ExerciseEntity> {
        val json = context.assets.open("exercises.json").bufferedReader().use { it.readText() }
        val array = JSONObject(json).getJSONArray("exercises")
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            fun list(key: String): String {
                val a = o.optJSONArray(key) ?: return ""
                return (0 until a.length()).joinToString(",") { a.getString(it) }
            }
            ExerciseEntity(
                id = o.getString("id"),
                name = o.getString("name"),
                equipment = o.optString("equipment", Equipment.OTHER.name),
                primaryMuscles = list("primary"),
                secondaryMuscles = list("secondary"),
                isCustom = false,
            )
        }
    }

    fun observeExercises(): Flow<List<ExerciseEntity>> = db.exerciseDao().observeAll()

    suspend fun addCustomExercise(
        name: String,
        equipment: Equipment,
        primary: List<MuscleGroup>,
        secondary: List<MuscleGroup>,
    ) = withContext(Dispatchers.IO) {
        val id = "custom-" + name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        db.exerciseDao().upsert(
            ExerciseEntity(
                id = id,
                name = name.trim(),
                equipment = equipment.name,
                primaryMuscles = primary.joinToString(",") { it.name },
                secondaryMuscles = secondary.joinToString(",") { it.name },
                isCustom = true,
            ),
        )
    }

    // --- Programmes ---------------------------------------------------------------------------

    fun observeActiveProgram(): Flow<ProgramEntity?> = db.programDao().observeActive()

    suspend fun activeProgram(): ProgramEntity? = db.programDao().active()

    suspend fun daysOf(programId: Long): List<ProgramDayEntity> =
        withContext(Dispatchers.IO) { db.programDao().days(programId) }

    fun observeDays(programId: Long): Flow<List<ProgramDayEntity>> =
        db.programDao().observeDays(programId)

    /**
     * Creates a programme from a template and makes it the active one.
     *
     * Any template slot whose exercise is missing from the library is skipped with a warning
     * rather than inserted as a dangling reference — a typo in the template should cost one
     * exercise, not corrupt the programme.
     */
    suspend fun createFromTemplate(template: SplitTemplate): Long = withContext(Dispatchers.IO) {
        seedLibrary()
        val dao = db.programDao()
        dao.deactivateAll()
        val programId = dao.insertProgram(
            ProgramEntity(
                name = template.name,
                splitType = template.key,
                daysPerWeek = template.daysPerWeek,
                isActive = true,
                createdEpochDay = LocalDate.now().toEpochDay(),
            ),
        )
        template.days.forEachIndexed { dayIndex, day ->
            val dayId = dao.insertDay(
                ProgramDayEntity(programId = programId, position = dayIndex, label = day.label),
            )
            var position = 0
            day.exercises.forEach { slot ->
                if (db.exerciseDao().byId(slot.exerciseId) == null) {
                    Log.w(TAG, "template ${template.key}: unknown exercise ${slot.exerciseId}")
                    return@forEach
                }
                dao.insertExercise(
                    ProgramExerciseEntity(
                        dayId = dayId,
                        position = position++,
                        exerciseId = slot.exerciseId,
                        targetSets = slot.sets,
                        repLow = slot.repLow,
                        repHigh = slot.repHigh,
                        targetRir = slot.targetRir,
                    ),
                )
            }
        }
        programId
    }

    suspend fun plannedFor(dayId: Long): List<PlannedExercise> = withContext(Dispatchers.IO) {
        db.programDao().exercisesForDay(dayId).mapNotNull { planned ->
            db.exerciseDao().byId(planned.exerciseId)?.let { PlannedExercise(planned, it) }
        }
    }

    // --- Sessions -----------------------------------------------------------------------------

    fun observeOpenSession(): Flow<SessionEntity?> = db.sessionDao().observeOpenSession()

    fun observeSets(sessionId: Long): Flow<List<LoggedSetEntity>> =
        db.sessionDao().observeSets(sessionId)

    fun observeRecentSessions(limit: Int = 20): Flow<List<SessionEntity>> =
        db.sessionDao().observeRecentSessions(limit)

    /** Starts a session, reusing one already open so a stray tap cannot create duplicates. */
    suspend fun startSession(dayId: Long?, label: String): Long = withContext(Dispatchers.IO) {
        db.sessionDao().openSession()?.let { return@withContext it.id }
        db.sessionDao().insertSession(
            SessionEntity(
                programDayId = dayId,
                label = label,
                startedEpochSeconds = System.currentTimeMillis() / 1000,
                endedEpochSeconds = null,
            ),
        )
    }

    suspend fun logSet(
        sessionId: Long,
        exerciseId: String,
        setIndex: Int,
        weightKg: Double,
        reps: Int,
        rir: Int?,
    ) = withContext(Dispatchers.IO) {
        db.sessionDao().insertSet(
            LoggedSetEntity(
                sessionId = sessionId,
                exerciseId = exerciseId,
                setIndex = setIndex,
                weightKg = weightKg,
                reps = reps,
                rir = rir,
                epochSeconds = System.currentTimeMillis() / 1000,
            ),
        )
    }

    suspend fun deleteSet(id: Long) = withContext(Dispatchers.IO) { db.sessionDao().deleteSet(id) }

    suspend fun finishSession(sessionId: Long) = withContext(Dispatchers.IO) {
        db.sessionDao().finishSession(sessionId, System.currentTimeMillis() / 1000)
    }

    // --- Volume and progression ---------------------------------------------------------------

    /** Sets credited to each muscle this week, counting indirect work fractionally. */
    fun observeWeeklyVolume(weekOf: LocalDate = LocalDate.now()): Flow<List<LoggedSetEntity>> {
        val zone = ZoneId.systemDefault()
        val monday = weekOf.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val from = monday.atStartOfDay(zone).toEpochSecond()
        val to = monday.plusDays(7).atStartOfDay(zone).toEpochSecond() - 1
        return db.sessionDao().observeSetsBetween(from, to)
    }

    /** Resolves the muscle mapping for a batch of sets in one pass. */
    suspend fun creditedSets(sets: List<LoggedSetEntity>): Map<MuscleGroup, Double> =
        withContext(Dispatchers.IO) {
            val library = db.exerciseDao().all().associateBy { it.id }
            val roles = mutableMapOf<String, Map<MuscleGroup, MuscleRole>>()
            Volume.creditedSets(
                sets = sets.map { SetRecord(it.exerciseId, it.weightKg, it.reps, it.rir) },
                muscles = { id ->
                    roles.getOrPut(id) { library[id]?.muscleRoles() ?: emptyMap() }
                },
            )
        }

    /**
     * What to aim for on an exercise today, from the last time it was trained.
     *
     * Only sets from other sessions are considered, so sets logged moments ago in the current
     * session cannot become their own target.
     */
    suspend fun progressionFor(
        planned: ProgramExerciseEntity,
        exercise: ExerciseEntity,
        currentSessionId: Long,
    ): ProgressionTarget? = withContext(Dispatchers.IO) {
        val previous = db.sessionDao().recentSetsFor(planned.exerciseId, currentSessionId)
        if (previous.isEmpty()) return@withContext null
        val mostRecentSession = previous.first().sessionId
        val lastSession = previous.filter { it.sessionId == mostRecentSession }
        Progression.next(
            lastSets = lastSession.map { SetRecord(it.exerciseId, it.weightKg, it.reps, it.rir) },
            repLow = planned.repLow,
            repHigh = planned.repHigh,
            targetRir = planned.targetRir,
            incrementKg = Progression.defaultIncrementKg(exercise.equipmentType),
        )
    }

    suspend fun bestOneRepMax(exerciseId: String): Double? = withContext(Dispatchers.IO) {
        val sets = db.sessionDao().recentSetsFor(exerciseId, excludingSessionId = -1)
        Strength.bestEstimate(sets.map { SetRecord(it.exerciseId, it.weightKg, it.reps, it.rir) })
    }
}
