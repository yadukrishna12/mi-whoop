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
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "activity_minutes")
data class ActivityMinuteEntity(
    @PrimaryKey val epochSeconds: Long,
    val rawKind: Int,
    val intensity: Int,
    val steps: Int,
    val heartRate: Int,
    val sleep: Int,
    val deepSleep: Int,
    val remSleep: Int,
)

@Entity(tableName = "stress_minutes")
data class StressMinuteEntity(
    @PrimaryKey val epochSeconds: Long,
    val stress: Int,
)

/** One row per calendar day, recomputed whenever that day's samples change. */
@Entity(tableName = "daily_metrics")
data class DailyMetricsEntity(
    @PrimaryKey val epochDay: Long,
    val strain: Double,
    val trimp: Double,
    val recovery: Double,
    val recoveryConfidence: Double,
    val hrvProxy: Double?,
    val restingHeartRate: Int?,
    val asleepMinutes: Int,
    val sleepNeedMinutes: Int,
    val sleepPerformance: Double,
    val deepMinutes: Int,
    val remMinutes: Int,
    val lightMinutes: Int,
    val awakeMinutes: Int,
    val disturbances: Int,
    val steps: Int,
    val activeCalories: Int,
    val averageHeartRate: Int?,
    val peakHeartRate: Int?,
    val hrCoverageMinutes: Int,
    val computedAtEpochSeconds: Long,
)

/** One weigh-in per day. Daily weight is noisy, so the UI reads the trend, not the entry. */
@Entity(tableName = "weight_log")
data class WeightEntryEntity(
    @PrimaryKey val epochDay: Long,
    val weightKg: Double,
)

@Dao
interface WeightDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: WeightEntryEntity)

    @Query("SELECT * FROM weight_log ORDER BY epochDay DESC LIMIT 1")
    fun observeLatest(): Flow<WeightEntryEntity?>

    @Query("SELECT * FROM weight_log WHERE epochDay BETWEEN :from AND :to ORDER BY epochDay")
    fun observeRange(from: Long, to: Long): Flow<List<WeightEntryEntity>>

    @Query("SELECT * FROM weight_log ORDER BY epochDay DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<WeightEntryEntity>

    @Query("DELETE FROM weight_log WHERE epochDay = :epochDay")
    suspend fun delete(epochDay: Long)
}

@Dao
interface ActivityDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(samples: List<ActivityMinuteEntity>)

    @Query("SELECT * FROM activity_minutes WHERE epochSeconds BETWEEN :from AND :to ORDER BY epochSeconds")
    suspend fun between(from: Long, to: Long): List<ActivityMinuteEntity>

    @Query("SELECT * FROM activity_minutes WHERE epochSeconds BETWEEN :from AND :to ORDER BY epochSeconds")
    fun observeBetween(from: Long, to: Long): Flow<List<ActivityMinuteEntity>>

    @Query("SELECT MAX(epochSeconds) FROM activity_minutes")
    suspend fun latestTimestamp(): Long?

    @Query("DELETE FROM activity_minutes WHERE epochSeconds < :before")
    suspend fun pruneBefore(before: Long)
}

@Dao
interface StressDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(samples: List<StressMinuteEntity>)

    @Query("SELECT * FROM stress_minutes WHERE epochSeconds BETWEEN :from AND :to ORDER BY epochSeconds")
    suspend fun between(from: Long, to: Long): List<StressMinuteEntity>

    @Query("SELECT MAX(epochSeconds) FROM stress_minutes")
    suspend fun latestTimestamp(): Long?

    @Query("DELETE FROM stress_minutes WHERE epochSeconds < :before")
    suspend fun pruneBefore(before: Long)
}

@Dao
interface DailyMetricsDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(metrics: DailyMetricsEntity)

    @Query("SELECT * FROM daily_metrics WHERE epochDay = :epochDay")
    suspend fun forDay(epochDay: Long): DailyMetricsEntity?

    @Query("SELECT * FROM daily_metrics WHERE epochDay = :epochDay")
    fun observeDay(epochDay: Long): Flow<DailyMetricsEntity?>

    @Query("SELECT * FROM daily_metrics WHERE epochDay BETWEEN :from AND :to ORDER BY epochDay")
    fun observeRange(from: Long, to: Long): Flow<List<DailyMetricsEntity>>

    @Query("SELECT * FROM daily_metrics WHERE epochDay < :before ORDER BY epochDay DESC LIMIT :limit")
    suspend fun before(before: Long, limit: Int): List<DailyMetricsEntity>
}

@Database(
    entities = [
        ActivityMinuteEntity::class,
        StressMinuteEntity::class,
        DailyMetricsEntity::class,
        WeightEntryEntity::class,
        ExerciseEntity::class,
        ProgramEntity::class,
        ProgramDayEntity::class,
        ProgramExerciseEntity::class,
        SessionEntity::class,
        LoggedSetEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class MiWhoopDatabase : RoomDatabase() {
    abstract fun activityDao(): ActivityDao
    abstract fun stressDao(): StressDao
    abstract fun dailyMetricsDao(): DailyMetricsDao
    abstract fun weightDao(): WeightDao
    abstract fun exerciseDao(): ExerciseDao
    abstract fun programDao(): ProgramDao
    abstract fun sessionDao(): SessionDao

    companion object {
        /**
         * Adds the weight log. Written out rather than falling back to a destructive migration,
         * because by the time this ships there is already real history in the database.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `weight_log` (" +
                        "`epochDay` INTEGER NOT NULL, " +
                        "`weightKg` REAL NOT NULL, " +
                        "PRIMARY KEY(`epochDay`))",
                )
            }
        }

        /** Training: exercise library, programmes and logged sets. DDL filled in below. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_2_3_STATEMENTS.forEach(db::execSQL)
            }
        }

        @Volatile private var instance: MiWhoopDatabase? = null

        fun get(context: Context): MiWhoopDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MiWhoopDatabase::class.java,
                    "miwhoop.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
            }
    }
}

/**
 * DDL for migration 2 -> 3, copied verbatim from Room's exported schema so the runtime identity
 * check cannot fail on a hand-written mismatch.
 */
internal val MIGRATION_2_3_STATEMENTS: List<String> = listOf(
    "CREATE TABLE IF NOT EXISTS `exercises` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `equipment` TEXT NOT NULL, `primaryMuscles` TEXT NOT NULL, `secondaryMuscles` TEXT NOT NULL, `isCustom` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "CREATE TABLE IF NOT EXISTS `programs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `splitType` TEXT NOT NULL, `daysPerWeek` INTEGER NOT NULL, `isActive` INTEGER NOT NULL, `createdEpochDay` INTEGER NOT NULL)",
    "CREATE TABLE IF NOT EXISTS `program_days` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `programId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `label` TEXT NOT NULL)",
    "CREATE INDEX IF NOT EXISTS `index_program_days_programId` ON `program_days` (`programId`)",
    "CREATE TABLE IF NOT EXISTS `program_exercises` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `dayId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `exerciseId` TEXT NOT NULL, `targetSets` INTEGER NOT NULL, `repLow` INTEGER NOT NULL, `repHigh` INTEGER NOT NULL, `targetRir` INTEGER NOT NULL)",
    "CREATE INDEX IF NOT EXISTS `index_program_exercises_dayId` ON `program_exercises` (`dayId`)",
    "CREATE TABLE IF NOT EXISTS `sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `programDayId` INTEGER, `label` TEXT NOT NULL, `startedEpochSeconds` INTEGER NOT NULL, `endedEpochSeconds` INTEGER)",
    "CREATE TABLE IF NOT EXISTS `logged_sets` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` INTEGER NOT NULL, `exerciseId` TEXT NOT NULL, `setIndex` INTEGER NOT NULL, `weightKg` REAL NOT NULL, `reps` INTEGER NOT NULL, `rir` INTEGER, `epochSeconds` INTEGER NOT NULL)",
    "CREATE INDEX IF NOT EXISTS `index_logged_sets_sessionId` ON `logged_sets` (`sessionId`)",
    "CREATE INDEX IF NOT EXISTS `index_logged_sets_exerciseId` ON `logged_sets` (`exerciseId`)",
)
