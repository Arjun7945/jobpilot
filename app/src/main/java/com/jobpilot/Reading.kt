package com.jobpilot

import kotlin.math.max
import kotlinx.serialization.Serializable

enum class ReadResult(val label: String) { READ("Details read"), UNREADABLE("Could not be read"), APPLIED("Already applied"), GONE("No longer open") }

/** A pass through job pages to save their text. It opens and scrolls them, and nothing else. */
@Serializable
data class Reading(val jobs: List<PickedJob>, val results: Map<String, ReadResult> = emptyMap(), val stopped: Boolean = false, val why: String? = null) {
    val current: PickedJob? get() = if (stopped) null else jobs.firstOrNull { it.id !in results }
    val over: Boolean get() = current == null
    val number: Int get() = jobs.indexOfFirst { it.id == current?.id } + 1

    fun with(jobId: String, result: ReadResult) = if (current?.id == jobId) copy(results = results + (jobId to result)) else this

    companion object {
        /** Most pages read in one go: each takes a while, and many page views in a row look like a robot. */
        const val AT_ONCE = 20

        /** The jobs whose page can and should still be read: matches before those that show no skills, newest first. */
        fun waiting(items: List<JobItem>): List<JobItem> = items.filter { it.job.source.canRead && it.job.readAt == null }
            .sortedWith(compareByDescending<JobItem> { it.verdict.match == Match.YES }.thenByDescending { it.job.postedAt })

        fun of(items: List<JobItem>): Reading? = items.map { it.job }.filter { it.source.canRead }.take(AT_ONCE).ifEmpty { null }
            ?.let { jobs -> Reading(jobs.sortedBy { it.source }.map(PickedJob::of)) }
    }
}

/** The next thing to do to read the job on screen. There is no step that applies, continues or submits. */
sealed interface ReadStep {
    data object Wait : ReadStep

    /** Open the job once more: the app sometimes shows its home page instead. */
    data object Reopen : ReadStep
    data object ScrollDown : ReadStep

    /** Unfold a shortened description. */
    data class Unfold(val node: Int) : ReadStep
    data class Finish(val result: ReadResult) : ReadStep

    /** The site wants something from the user, so reading ends here. */
    data class GiveUp(val why: String) : ReadStep
}

/** What is known about the page being read. Kept in memory only. */
data class ReadState(
    val jobId: String,
    /** When something last changed, so a page that never appears is noticed. */
    val movedAt: Long,
    val lines: Set<String> = emptySet(),
    val scrolls: Int = 0,
    val atEnd: Boolean = false,
    val unfolded: Boolean = false,
    val reopens: Int = 0,
)

/** Decides how to read a job's page. No Android here, so it can be tested. */
object PageWalker {
    private const val MAX_SCROLLS = 10
    private const val MAX_REOPENS = 2
    private const val REOPEN_MS = 8_000L
    private const val LOST_MS = 40_000L

    fun notice(page: Page, state: ReadState, now: Long): ReadState =
        if (page is Page.Job) state.copy(movedAt = now, lines = state.lines + page.text, atEnd = state.atEnd || page.ended) else state

    fun step(page: Page, state: ReadState, now: Long): ReadStep = when (page) {
        is Page.Job -> when {
            state.atEnd || state.scrolls >= MAX_SCROLLS -> ReadStep.Finish(if (JobMatcher.readable(state.lines)) ReadResult.READ else ReadResult.UNREADABLE)
            page.more >= 0 && !state.unfolded -> ReadStep.Unfold(page.more)
            else -> ReadStep.ScrollDown
        }
        Page.Applied -> ReadStep.Finish(ReadResult.APPLIED)
        Page.Gone -> ReadStep.Finish(ReadResult.GONE)
        Page.SignIn -> ReadStep.GiveUp("The site asks you to sign in. Do that in its app, then try again.")
        Page.Robot -> ReadStep.GiveUp("The site wants to check that you are a person. Open a job there yourself first, then try again.")
        Page.Other -> when {
            now - state.movedAt > LOST_MS -> ReadStep.Finish(ReadResult.UNREADABLE)
            state.lines.isEmpty() && state.reopens < MAX_REOPENS && now - state.movedAt > REOPEN_MS * max(1, state.reopens + 1) -> ReadStep.Reopen
            else -> ReadStep.Wait
        }
    }

    /** Records that [step] was carried out. [moved] is false when the page went no further. */
    fun after(step: ReadStep, state: ReadState, now: Long, moved: Boolean = true): ReadState = when (step) {
        ReadStep.ScrollDown -> state.copy(movedAt = now, scrolls = state.scrolls + 1, atEnd = !moved)
        is ReadStep.Unfold -> state.copy(movedAt = now, unfolded = true)
        ReadStep.Reopen -> state.copy(reopens = state.reopens + 1)
        else -> state
    }
}
