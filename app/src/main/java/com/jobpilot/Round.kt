package com.jobpilot

import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable

/** A job as a round needs it, so it stays the same even if the job list changes meanwhile. */
@Serializable
data class PickedJob(val id: String, val source: Source, val title: String, val company: String, val url: String) {
    companion object {
        fun of(job: JobEntity) = PickedJob(job.id, job.source, job.title, job.company, job.url)
    }
}

enum class Answer { APPLIED, SKIPPED }

/**
 * The user goes through the jobs they chose. JobPilot opens each one, the user applies in the job's own app or website and
 * says how it went. JobPilot itself never fills in or sends anything.
 */
@Serializable
data class Round(val startedAt: Long, val jobs: List<PickedJob>, val answers: Map<String, Answer> = emptyMap(), val stopped: Boolean = false) {
    /** The job the user is at, or null when the round is over. */
    val current: PickedJob? get() = if (stopped) null else jobs.firstOrNull { it.id !in answers }
    val over: Boolean get() = current == null

    /** The place of the current job, from 1. */
    val number: Int get() = jobs.indexOfFirst { it.id == current?.id } + 1
    val isLast: Boolean get() = jobs.count { it.id !in answers } == 1

    fun count(answer: Answer) = jobs.count { answers[it.id] == answer }

    /** Takes an answer only for the job the user is at, so a second tap or an old notification cannot answer for another job. */
    fun answer(jobId: String, answer: Answer): Round = if (current?.id == jobId) copy(answers = answers + (jobId to answer)) else this

    /** Changes an answer that was given before, for example after a slip of the finger. */
    fun correct(jobId: String, answer: Answer): Round = if (jobId in answers) copy(answers = answers + (jobId to answer)) else this

    companion object {
        /** The chosen jobs, those of one app together, so the user does not go back and forth between apps. */
        fun of(choices: List<JobItem>, chosen: Set<String>, now: Long): Round? =
            choices.map { it.job }.filter { it.id in chosen }.ifEmpty { null }
                ?.groupBy { it.source }?.values?.flatten()?.let { jobs -> Round(now, jobs.map(PickedJob::of)) }
    }
}

object Picks {
    /**
     * The jobs the user can choose from: open ones that match, or whose email shows no skills. A job that was already applied
     * to on another site is left out. The newest day comes first, and within a day the jobs naming most of the user's skills.
     */
    fun open(items: List<JobItem>, zone: ZoneId = ZoneId.systemDefault()): List<JobItem> {
        val done = byTitle(items.map { it.job }.filter { it.status == JobStatus.APPLIED || it.status == JobStatus.CHECK })
        return items.filter { it.job.status == JobStatus.NEW && (it.verdict.match == Match.YES || it.verdict.match == Match.NOT_SHOWN) }
            .filter { item -> done[TextMatch.words(item.job.title)].orEmpty().none { sameOpening(it, item.job) } }
            .sortedWith(compareByDescending<JobItem> { Instant.ofEpochMilli(it.job.postedAt).atZone(zone).toLocalDate() }.thenByDescending { it.verdict.skills.size }.thenByDescending { it.job.postedAt })
    }

    /**
     * Whether two sites list the same job. Their company names may differ in length ("Acme" and "Acme Private Limited") and
     * they word the place differently. On one site, two ads with the same title are different jobs, as in two cities.
     */
    fun sameOpening(a: JobEntity, b: JobEntity): Boolean {
        if (a.source == b.source || TextMatch.words(a.title) != TextMatch.words(b.title)) return false
        val (short, long) = listOf(a.company, b.company).map { name -> name.lowercase().split(NAME_GAP).filter { it.isNotEmpty() } }.sortedBy { it.size }
        return short.isNotEmpty() && long.take(short.size) == short
    }

    /** Only jobs with the same title can be the same opening, so they are looked up by title instead of compared with all. */
    private fun byTitle(jobs: List<JobEntity>) = jobs.groupBy { TextMatch.words(it.title) }

    /** [items] in order, leaving out any that is the same opening as one before it. */
    fun firstOfEach(items: List<JobItem>): List<JobItem> {
        val kept = mutableMapOf<List<String>, MutableList<JobEntity>>()
        return items.filter { item ->
            val same = kept.getOrPut(TextMatch.words(item.job.title)) { mutableListOf() }
            same.none { sameOpening(it, item.job) }.also { if (it) same += item.job }
        }
    }

    private val NAME_GAP = Regex("""[^\p{L}\p{N}]+""")
}
