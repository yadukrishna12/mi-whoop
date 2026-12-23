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
package com.miwhoop.sync

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.miwhoop.MiWhoopApp
import com.miwhoop.data.SyncStatus

private const val TAG = "SyncWorker"

/** Periodic background pull of whatever the band has buffered since last time. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? MiWhoopApp ?: return Result.failure()
        return when (val status = app.repository.sync()) {
            is SyncStatus.Success -> {
                Log.i(TAG, "synced ${status.activityMinutes} activity minutes")
                Result.success()
            }
            is SyncStatus.Failed -> {
                Log.w(TAG, "sync failed: ${status.message}")
                // Out of range or Bluetooth off are both worth another try later, not a hard fail.
                if (runAttemptCount < 3) Result.retry() else Result.success()
            }
            else -> Result.success()
        }
    }

    companion object {
        const val UNIQUE_NAME = "band-sync"
    }
}
