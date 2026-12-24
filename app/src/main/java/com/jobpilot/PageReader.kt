package com.jobpilot

enum class NodeKind { TEXT, BUTTON, INPUT }

/** One screen element in reading order, free of Android types so the rules below can be tested. */
data class UiNode(
    val kind: NodeKind,
    val text: String = "",
    /** The element's own label, if the app gives one. */
    val label: String = "",
    val viewId: String = "",
    val password: Boolean = false,
) {
    val wording: String get() = text.ifBlank { label }.trim()
}

sealed interface Page {
    /** Nothing JobPilot recognises for this job. */
    data object Other : Page

    /**
     * The job's own page. [text] is the description as far as it shows, [ended] whether its end shows, and [more] the
     * position of the button that unfolds the rest of it, or -1.
     */
    data class Job(val text: List<String>, val ended: Boolean = false, val more: Int = -1) : Page
    data object Applied : Page
    data object Gone : Page
    data object SignIn : Page
    data object Robot : Page
}

/** Recognises a job's page in the Indeed and Glassdoor apps. */
object PageReader {
    /** Exact wordings, so a button that merely mentions one of them is never pressed. */
    private val unfold = setOf("show more", "read more", "see more", "show full description", "see full job description")
    private const val APPLY_ID = "viewjob-indeed-apply"

    /** The ways to apply. They only tell that this is a job's page; JobPilot never presses them. */
    private val apply = Regex(
        """^(apply with indeed|easy apply|continue applying|apply now|apply on company.*|(apply|continue) (on|at) (the )?(company|employer|external)( web)?site.*)$""", RegexOption.IGNORE_CASE,
    )
    private val applied = Regex("""^applied( on .{1,20}| \d.{0,20})?$|^you('ve| have)? applied\b""", RegexOption.IGNORE_CASE)
    private val gone = Regex(
        """we can.?t find this page|^the job listing for .+ has expired|this job (has expired|is no longer)|no longer (available|accepting applications)""", RegexOption.IGNORE_CASE,
    )
    private val robot = Regex("""verify (that )?you are (a )?human|i.?m not a robot|are you a robot|security check""", RegexOption.IGNORE_CASE)
    private val signIn = Regex("""sign in to continue""", RegexOption.IGNORE_CASE)

    /** What follows the description. Other jobs are listed there, and their skills say nothing about this one. */
    private val afterDescription = Regex(
        """^(similar|related|recommended|other|more|explore other) jobs\b|^(people|job seekers) also|^jobs you (may|might)|^you (may|might) also|^report (this )?job""",
        RegexOption.IGNORE_CASE,
    )

    /** [scrolled] is true once the page of this job was seen, when its title and buttons may be out of view. */
    fun read(nodes: List<UiNode>, jobTitle: String, scrolled: Boolean): Page {
        if (nodes.any { it.password }) return Page.SignIn
        val wanted = TextMatch.words(jobTitle)
        val title = if (wanted.isEmpty()) -1 else nodes.indexOfFirst { it.kind == NodeKind.TEXT && TextMatch.words(it.text) == wanted }
        fun names(pattern: Regex) = nodes.any { pattern.containsMatchIn(it.wording) }
        return when {
            // A job's description may mention robots or signing in, so its own page is recognised first.
            title >= 0 && names(applied) && nodes.none(::isApply) -> Page.Applied
            title >= 0 && nodes.any(::isApply) -> description(nodes, title + 1)
            scrolled -> description(nodes, 0)
            names(robot) -> Page.Robot
            names(signIn) -> Page.SignIn
            names(gone) -> Page.Gone
            else -> Page.Other
        }
    }

    /** The only thing JobPilot may press: what unfolds the description. */
    fun mayPress(node: UiNode) = node.kind != NodeKind.INPUT && node.wording.lowercase() in unfold

    private fun isApply(node: UiNode) = node.viewId.endsWith(APPLY_ID) || node.kind != NodeKind.INPUT && apply.matches(node.wording)

    private fun description(nodes: List<UiNode>, from: Int): Page.Job {
        val rest = nodes.drop(from)
        val end = rest.indexOfFirst { afterDescription.containsMatchIn(it.wording) }
        val own = if (end < 0) rest else rest.take(end)
        val more = own.indexOfFirst(::mayPress)
        return Page.Job(own.filter { it.kind != NodeKind.INPUT }.map { it.wording }.filter { it.isNotEmpty() }, ended = end >= 0, more = if (more < 0) -1 else from + more)
    }
}
