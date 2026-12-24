package com.jobpilot

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Starts and ends a [Reading], and keeps what was read. */
class Readings(private val store: SettingsStore, private val jobs: JobDao, private val scope: CoroutineScope, private val notify: (String, String) -> Unit) {
    fun start(reading: Reading) {
        if (store.reading.value?.over != false && store.round.value?.over != false) store.updateReading { reading }
    }

    fun finished(job: PickedJob, result: ReadResult, lines: Set<String>) {
        store.updateReading { it?.with(job.id, result) }
        val now = System.currentTimeMillis()
        scope.launch {
            when (result) {
                ReadResult.READ -> jobs.setDescription(job.id, PageText.clean(lines, job.title), now)
                ReadResult.UNREADABLE -> jobs.setTried(job.id, now)
                ReadResult.APPLIED -> jobs.setStatus(job.id, JobStatus.APPLIED, now)
                ReadResult.GONE -> jobs.setStatus(job.id, JobStatus.HIDDEN, now)
            }
        }
        if (store.reading.value?.over == true) notify("Job details are ready", "Tap to see the jobs.")
    }

    fun stop(why: String? = null) {
        if (store.reading.value?.over != false) return
        store.updateReading { it?.copy(stopped = true, why = why) }
        if (why != null) notify("Reading stopped", why)
    }

    fun close() = store.updateReading { null }
}
