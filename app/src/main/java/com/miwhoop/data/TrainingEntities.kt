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

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.miwhoop.metrics.Equipment
import com.miwhoop.metrics.MuscleGroup
import com.miwhoop.metrics.MuscleRole
import kotlinx.coroutines.flow.Flow

/**
 * An exercise and the muscles it trains.
 *
 * Seeded from assets/exercises.json. Muscle lists are stored comma-separated rather than in a
 * join table: they are short, read whole, and never queried across.
 */
@Entity(tableName = "exercises")
data class ExerciseEntity(
    @PrimaryKey val id: String,
    val name: String,
    val equipment: String,
    val primaryMuscles: String,
    val secondaryMuscles: String,
    /** True for exercises the user added, so a library update never overwrites them. */
    val isCustom: Boolean = false,
) {
    val equipmentType: Equipment get() = Equipment.parse(equipment)

    /** Primary muscles count as a whole set, secondary as a fraction. */
    fun muscleRoles(): Map<MuscleGroup, MuscleRole> {
        val roles = linkedMapOf<MuscleGroup, MuscleRole>()
        primaryMuscles.split(',').mapNotNull { MuscleGroup.parse(it) }
            .forEach { roles[it] = MuscleRole.PRIMARY }
        secondaryMuscles.split(',').mapNotNull { MuscleGroup.parse(it) }
            .forEach { if (!roles.containsKey(it)) roles[it] = MuscleRole.SECONDARY }
        return roles
    }
}

/** A training programme: a split, its days, and whether it is the one currently in use. */
@Entity(tableName = "programs")
data class ProgramEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val splitType: String,
    val daysPerWeek: Int,
    val isActive: Boolean,
    val createdEpochDay: Long,
)

@Entity(
    tableName = "program_days",
    indices = [Index("programId")],
)
data class ProgramDayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val programId: Long,
    val position: Int,
    val label: String,
)

@Entity(
    tableName = "program_exercises",
    indices = [Index("dayId")],
)
data class ProgramExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dayId: Long,
    val position: Int,
    val exerciseId: String,
    val targetSets: Int,
    val repLow: Int,
    val repHigh: Int,
    val targetRir: Int,
)

/** One workout. [programDayId] is null for an ad-hoc session outside the programme. */
@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val programDayId: Long?,
    val label: String,
    val startedEpochSeconds: Long,
    val endedEpochSeconds: Long?,
)

@Entity(
    tableName = "logged_sets",
    indices = [Index("sessionId"), Index("exerciseId")],
)
data class LoggedSetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val exerciseId: String,
    val setIndex: Int,
    val weightKg: Double,
    val reps: Int,
    /** Reps in reserve. Null means the user did not record it; never assumed. */
    val rir: Int?,
    val epochSeconds: Long,
)

@Dao
interface ExerciseDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(exercises: List<ExerciseEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(exercise: ExerciseEntity)

    @Query("SELECT * FROM exercises ORDER BY name")
    fun observeAll(): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercises ORDER BY name")
    suspend fun all(): List<ExerciseEntity>

    @Query("SELECT * FROM exercises WHERE id = :id")
    suspend fun byId(id: String): ExerciseEntity?

    @Query("SELECT COUNT(*) FROM exercises")
    suspend fun count(): Int
}

@Dao
interface ProgramDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProgram(program: ProgramEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDay(day: ProgramDayEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExercise(exercise: ProgramExerciseEntity): Long

    @Query("UPDATE programs SET isActive = 0")
    suspend fun deactivateAll()

    @Query("SELECT * FROM programs WHERE isActive = 1 LIMIT 1")
    fun observeActive(): Flow<ProgramEntity?>

    @Query("SELECT * FROM programs WHERE isActive = 1 LIMIT 1")
    suspend fun active(): ProgramEntity?

    @Query("SELECT * FROM program_days WHERE programId = :programId ORDER BY position")
    fun observeDays(programId: Long): Flow<List<ProgramDayEntity>>

    @Query("SELECT * FROM program_days WHERE programId = :programId ORDER BY position")
    suspend fun days(programId: Long): List<ProgramDayEntity>

    @Query("SELECT * FROM program_exercises WHERE dayId = :dayId ORDER BY position")
    suspend fun exercisesForDay(dayId: Long): List<ProgramExerciseEntity>

    @Query("SELECT * FROM program_exercises WHERE dayId = :dayId ORDER BY position")
    fun observeExercisesForDay(dayId: Long): Flow<List<ProgramExerciseEntity>>

    @Query("DELETE FROM programs")
    suspend fun deleteAllPrograms()
}

@Dao
interface SessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: SessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSet(set: LoggedSetEntity): Long

    @Query("DELETE FROM logged_sets WHERE id = :id")
    suspend fun deleteSet(id: Long)

    @Query("SELECT * FROM sessions WHERE endedEpochSeconds IS NULL ORDER BY startedEpochSeconds DESC LIMIT 1")
    fun observeOpenSession(): Flow<SessionEntity?>

    @Query("SELECT * FROM sessions WHERE endedEpochSeconds IS NULL ORDER BY startedEpochSeconds DESC LIMIT 1")
    suspend fun openSession(): SessionEntity?

    @Query("UPDATE sessions SET endedEpochSeconds = :endedAt WHERE id = :id")
    suspend fun finishSession(id: Long, endedAt: Long)

    @Query("SELECT * FROM logged_sets WHERE sessionId = :sessionId ORDER BY setIndex")
    fun observeSets(sessionId: Long): Flow<List<LoggedSetEntity>>

    @Query("SELECT * FROM logged_sets WHERE epochSeconds BETWEEN :from AND :to")
    fun observeSetsBetween(from: Long, to: Long): Flow<List<LoggedSetEntity>>

    @Query("SELECT * FROM logged_sets WHERE epochSeconds BETWEEN :from AND :to")
    suspend fun setsBetween(from: Long, to: Long): List<LoggedSetEntity>

    /** The most recent completed work on an exercise, for the progression prompt. */
    @Query(
        """
        SELECT * FROM logged_sets
        WHERE exerciseId = :exerciseId AND sessionId != :excludingSessionId
        ORDER BY epochSeconds DESC LIMIT 12
        """,
    )
    suspend fun recentSetsFor(exerciseId: String, excludingSessionId: Long): List<LoggedSetEntity>

    @Query("SELECT * FROM sessions ORDER BY startedEpochSeconds DESC LIMIT :limit")
    fun observeRecentSessions(limit: Int): Flow<List<SessionEntity>>
}
