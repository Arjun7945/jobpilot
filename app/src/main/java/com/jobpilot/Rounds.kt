package com.jobpilot

import android.content.Context
import android.content.Intent
import android.provider.Settings as Phone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Carries a [Round] out: opens the jobs, writes down the answers, and keeps the floating pilot and the notification going. */
class Rounds(private val app: JobPilotApp, private val store: SettingsStore, private val jobs: JobDao, private val scope: CoroutineScope) {
    private var opening: Job? = null

    fun start(round: Round) {
        if (store.round.value?.over == false) return
        store.updateRound { round }
        RoundService.start(app)
        openCurrent(app)
    }

    /** The user is done with [jobId] and goes on. [context] opens the next job, or JobPilot when that was the last one. */
    fun answer(jobId: String, answer: Answer, context: Context = app) {
        val before = store.round.value ?: return
        val job = before.current?.takeIf { it.id == jobId } ?: return
        val now = System.currentTimeMillis()
        store.updateRound { it?.answer(jobId, answer) }
        scope.launch { jobs.answered(job, answer, now) }
        if (store.round.value?.over == true) openJobPilot(context) else openCurrent(context)
    }

    fun correct(job: PickedJob, answer: Answer) {
        store.updateRound { it?.correct(job.id, answer) }
        scope.launch { jobs.corrected(job, answer, System.currentTimeMillis()) }
    }

    /** Ends the round where it is. Jobs without an answer stay on the list. */
    fun stop() {
        opening?.cancel()
        store.updateRound { it?.copy(stopped = true) }
    }

    fun close() = store.updateRound { null }

    /** Opens the job the user is at, for the first time or again. */
    fun openCurrent(context: Context) {
        val job = store.round.value?.current ?: return
        opening?.cancel()
        if (job.source != Source.INDEED) {
            openJob(context, job.source, job.url)
            return
        }
        // Indeed shows no new job while a form is still open in it, and starts on its home page when that form is cleared
        // away. So it is started afresh, and then given the job once more.
        openJob(context, job.source, job.url, Intent.FLAG_ACTIVITY_CLEAR_TASK)
        opening = scope.launch {
            delay(AGAIN_MS)
            if (store.round.value?.current?.id == job.id && !app.inFront.value) openJob(app, job.source, job.url)
        }
    }

    private fun openJobPilot(context: Context) = context.startActivity(
        Intent(context, MainActivity::class.java).putExtra(MainActivity.OPEN_PILOT, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    companion object {
        private const val AGAIN_MS = 3_000L

        /** Whether the floating pilot may show over other apps. Only the user can allow that. */
        fun mayShowBar(context: Context) = Phone.canDrawOverlays(context)
    }
}
