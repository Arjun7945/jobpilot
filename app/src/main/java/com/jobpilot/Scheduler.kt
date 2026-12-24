package com.jobpilot

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class CheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as JobPilotApp
        // Up to 2.2 JobPilot also hunted by itself. A timer left from then ends here.
        if (!inputData.getBoolean(MANUAL, false)) app.scheduler.endTimers()
        else app.collector.run()
        return Result.success()
    }

    companion object {
        const val MANUAL = "manual"
    }
}

/** Runs the hunts the user asks for. Android carries on with one when JobPilot is closed, and waits for the internet if needed. */
class Scheduler(context: Context) {
    private val work = WorkManager.getInstance(context)
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Hunts now. A hunt that is already going on is left to finish. */
    fun checkNow() {
        val request = OneTimeWorkRequestBuilder<CheckWorker>()
            .setConstraints(online)
            .setInputData(workDataOf(CheckWorker.MANUAL to true))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        work.enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, request)
    }

    val checking: Flow<Boolean> = work.getWorkInfosForUniqueWorkFlow(NOW).map { now -> now.any { !it.state.isFinished } }

    /** A hunt is waiting for the phone to be online. */
    val waitingForNet: Flow<Boolean> = work.getWorkInfosForUniqueWorkFlow(NOW).map { now -> now.any { it.state == WorkInfo.State.ENQUEUED } }

    /** Calls off a hunt that has not begun yet. One that is reading already finishes. */
    fun cancelWaiting() = work.cancelUniqueWork(NOW)

    fun endTimers() {
        work.cancelUniqueWork("check-periodic")
        work.cancelUniqueWork("check-after-quiet-hours")
    }

    private companion object {
        const val NOW = "check-now"
    }
}
