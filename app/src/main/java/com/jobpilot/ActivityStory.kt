package com.jobpilot

import java.time.LocalDate

/** The groups the Activity page can show. */
enum class ActivityFilter(val label: String) { ALL("All"), SENT("Sent"), NEEDS_YOU("Needs you"), NOT_SENT("Not sent") }

/** The question under which older versions kept why they skipped a job. */
const val WHY_NOT = "Why JobPilot did not apply"

/** Tells the history of applications in plain words. Most outcomes come only from versions that applied by themselves. */
object ActivityStory {
    fun group(outcome: Outcome): ActivityFilter = when (outcome) {
        Outcome.APPLIED, Outcome.ALREADY -> ActivityFilter.SENT
        Outcome.CHECK -> ActivityFilter.NEEDS_YOU
        Outcome.NEEDS_ANSWER, Outcome.FAILED, Outcome.SKIPPED, Outcome.WEBSITE_ONLY, Outcome.GONE, Outcome.PRACTISED, Outcome.NOT_A_FIT, Outcome.UNCLEAR, Outcome.READ -> ActivityFilter.NOT_SENT
    }

    fun sentence(entry: JobApplication): String {
        val site = entry.source.label
        val why = entry.answers.firstOrNull { it.question == WHY_NOT }?.answer
        return when (entry.outcome) {
            Outcome.APPLIED -> if (entry.mode == ApplyMode.MANUAL) "You applied." else "Sent through $site."
            Outcome.ALREADY -> "You had already applied to this one."
            Outcome.CHECK -> "It may have been sent. $site did not confirm it."
            Outcome.NEEDS_ANSWER -> "Not sent. A question was left open."
            Outcome.FAILED -> "Not sent. JobPilot could not finish the form."
            Outcome.SKIPPED -> "Skipped."
            Outcome.WEBSITE_ONLY -> "Not sent. This company takes applications on its own website."
            Outcome.GONE -> "Not sent. The job is no longer open."
            Outcome.READ -> "The job page was read. Nothing was sent."
            Outcome.PRACTISED -> "Practice. Nothing was sent."
            Outcome.NOT_A_FIT -> "Not sent. ${why ?: "The job page did not suit you"}."
            Outcome.UNCLEAR -> "Not sent. ${why ?: "JobPilot could not check the job page"}."
        }
    }

    /** What still needs the user, leaving out jobs that a later entry has settled. [history] is newest first. */
    fun waiting(history: List<JobApplication>): List<JobApplication> {
        val seen = mutableSetOf<String>()
        return history.filter { seen.add(it.jobId) && group(it.outcome) == ActivityFilter.NEEDS_YOU }
    }

    /** Applications sent on each of the seven days up to [today], oldest first. */
    fun week(history: List<JobApplication>, today: LocalDate, dayOf: (JobApplication) -> LocalDate): List<Pair<LocalDate, Int>> {
        val sent = history.filter { it.outcome == Outcome.APPLIED }.groupingBy(dayOf).eachCount()
        return (6L downTo 0L).map { today.minusDays(it) }.map { it to (sent[it] ?: 0) }
    }
}
