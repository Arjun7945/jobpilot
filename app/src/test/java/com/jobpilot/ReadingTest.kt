package com.jobpilot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingTest {
    private val title = "Java Developer"
    private fun text(s: String) = UiNode(NodeKind.TEXT, s)
    private fun button(s: String) = UiNode(NodeKind.BUTTON, s)
    private val filler = List(14) { text("Part $it: design, build and test reliable services") }
    private val page = listOf(text(title), button("Easy Apply")) + filler
    private val start = ReadState("a", movedAt = 0)

    private fun read(nodes: List<UiNode>, scrolled: Boolean = false) = PageReader.read(nodes, title, scrolled)

    private fun go(nodes: List<UiNode>, state: ReadState = start, now: Long = 1000): Pair<ReadStep, ReadState> {
        val seen = read(nodes, state.lines.isNotEmpty())
        val known = PageWalker.notice(seen, state, now)
        return PageWalker.step(seen, known, now) to known
    }

    @Test
    fun `only what unfolds a description may ever be pressed`() {
        listOf("Show more", "Read more", "see full job description").forEach { assertTrue(it, PageReader.mayPress(button(it))) }
        listOf(
            "Easy Apply", "Apply with Indeed", "Apply Now", "Apply on company site", "Continue", "Continue applying", "Next", "Submit", "Submit your application", "Save", "Follow",
            "Show more jobs", "Read more and apply", "I'm interested", "Sign in", "",
        ).forEach { assertFalse(it, PageReader.mayPress(button(it))) }
        assertFalse(PageReader.mayPress(UiNode(NodeKind.INPUT, "Show more")))
    }

    @Test
    fun `whatever is on screen, the only press is one that may be pressed`() {
        val screens = listOf(
            page, page + button("Show more"), listOf(text(title), button("Apply Now")) + filler, listOf(text("Review your application"), button("Submit your application")),
            listOf(text(title), button("Continue"), UiNode(NodeKind.INPUT)), listOf(text("Something else")), listOf(text("Sign in to continue")), emptyList(),
        )
        val states = listOf(start, start.copy(lines = setOf("Java")), start.copy(atEnd = true), start.copy(scrolls = 10), start.copy(unfolded = true), start.copy(reopens = 2))
        for (nodes in screens) for (state in states) for (now in listOf(0L, 11_000L, 90_000L)) {
            val step = go(nodes, state, now).first
            if (step is ReadStep.Unfold) assertTrue(PageReader.mayPress(nodes[step.node]))
        }
    }

    @Test
    fun `a page is unfolded, read to its end and kept`() {
        val folded = page + button("Show more")
        val (unfold, seen) = go(folded)
        assertEquals("Show more", folded[(unfold as ReadStep.Unfold).node].text)
        val open = PageWalker.after(unfold, seen, 1000)
        assertEquals(ReadStep.ScrollDown, go(folded, open).first)
        // Further down neither the title nor the Apply button shows.
        val (step, later) = go(listOf(text("You know Docker and Kubernetes")), open)
        assertEquals(ReadStep.ScrollDown, step)
        assertTrue("You know Docker and Kubernetes" in later.lines && later.lines.size > filler.size)
        val end = PageWalker.after(step, later, 2000, moved = false)
        assertEquals(ReadStep.Finish(ReadResult.READ), go(listOf(text("You know Docker and Kubernetes")), end, 2000).first)
    }

    @Test
    fun `jobs listed below the description are not part of it`() {
        val seen = read(page + text("Similar jobs") + text("PHP Developer") + button("Show more")) as Page.Job
        assertTrue(seen.ended)
        assertFalse("PHP Developer" in seen.text)
        assertEquals("nor is their button", -1, seen.more)
        assertEquals(ReadStep.Finish(ReadResult.READ), go(page + text("Similar jobs")).first)
    }

    @Test
    fun `pages without a description to read`() {
        assertEquals(Page.Applied, read(listOf(text(title), button("Applied")) + filler))
        assertEquals(Page.Gone, read(listOf(text("This job is no longer available"))))
        assertEquals(Page.SignIn, read(page + UiNode(NodeKind.INPUT, password = true)))
        assertEquals(Page.Robot, read(listOf(text("Verify you are human"))))
        assertEquals(Page.Other, read(listOf(text("PHP Developer"), button("Easy Apply"))))
        assertTrue("a job may write about robots", read(page + text("Security check systems for airports")) is Page.Job)
        assertTrue("one to apply to on a website", read(listOf(text(title), button("Apply on company site")) + filler) is Page.Job)
        assertEquals(ReadStep.Finish(ReadResult.UNREADABLE), go(listOf(text(title), button("Easy Apply")), start.copy(atEnd = true)).first)
        assertTrue(go(listOf(text("Sign in to continue"))).first is ReadStep.GiveUp)
    }

    @Test
    fun `a job that does not appear is opened twice more, then left`() {
        val home = listOf(text("Jobs for you"))
        assertEquals(ReadStep.Wait, go(home, now = 7_000).first)
        assertEquals(ReadStep.Reopen, go(home, now = 9_000).first)
        val again = PageWalker.after(ReadStep.Reopen, start, 9_000)
        assertEquals(ReadStep.Wait, go(home, again, 15_000).first)
        assertEquals(ReadStep.Reopen, go(home, again, 17_000).first)
        assertEquals(ReadStep.Wait, go(home, start.copy(reopens = 2), 30_000).first)
        assertEquals(ReadStep.Finish(ReadResult.UNREADABLE), go(home, start.copy(reopens = 2), 41_000).first)
    }

    @Test
    fun `a reading takes a few unread jobs, only from Indeed and Glassdoor`() {
        fun item(id: String, source: Source = Source.INDEED, at: Long = 0, match: Match = Match.YES, readAt: Long? = null) = JobItem(
            JobEntity(id, source, title, "Acme", "Pune", "u", ApplyType.EASY, at, "", "", null, null, "f", 0, readAt = readAt), Verdict(match),
        )
        val items = listOf(item("shy", match = Match.NOT_SHOWN, at = 9), item("old", at = 1), item("new", at = 2), item("read", readAt = 5), item("n", Source.NAUKRI), item("l", Source.LINKEDIN))
        assertEquals(listOf("new", "old", "shy"), Reading.waiting(items).map { it.job.id })
        assertEquals(Reading.AT_ONCE, Reading.of(List(50) { item("i$it") })!!.jobs.size)
        assertNull(Reading.of(listOf(item("n", Source.NAUKRI), item("l", Source.LINKEDIN))))
        assertEquals(listOf(Source.INDEED, Source.GLASSDOOR), Source.entries.filter { it.canRead })
        val two = Reading.of(items.take(2))!!
        val one = two.with(two.jobs[0].id, ReadResult.READ)
        assertEquals(2, one.number)
        assertEquals("only the current one", one, one.with(one.jobs[0].id, ReadResult.GONE))
        assertTrue(one.with(one.jobs[1].id, ReadResult.UNREADABLE).over && one.copy(stopped = true).over)
    }
}
