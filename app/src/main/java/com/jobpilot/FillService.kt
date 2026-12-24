package com.jobpilot

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.provider.Settings.Secure
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityWindowInfo
import kotlin.random.Random
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Reads job pages in the Indeed and Glassdoor apps while a [Reading] the user started is going on, and does nothing at any
 * other time. It scrolls, and presses only what [PageReader.mayPress] allows: the button that unfolds a description. It
 * cannot fill in, continue or send an application. Nothing read from the screen is logged.
 *
 * It keeps its name from the time when it filled in forms, because Android would switch it off under a new one.
 */
class FillService : AccessibilityService() {
    private val app get() = application as JobPilotApp
    private val scope = MainScope()
    private val window by lazy { FloatingWindow(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) }

    private var state: ReadState? = null
    private var awaySince: Long? = null
    private var restUntil = 0L

    /** The last look at the page, and how many looks in a row it had changed. */
    private var lastLook = 0
    private var restless = 0

    private class Look(val views: List<AccessibilityNodeInfo>, val nodes: List<UiNode>, val scrollable: List<AccessibilityNodeInfo>)

    override fun onServiceConnected() {
        scope.launch {
            app.store.reading.map { it?.over == false }.distinctUntilChanged().collectLatest { going ->
                state = null
                awaySince = null
                restUntil = 0
                if (going) try {
                    while (true) {
                        val reading = app.store.reading.value
                        val job = reading?.current ?: break
                        tick(job)
                        delay(LOOK_MS)
                    }
                } finally {
                    window.hide()
                }
            }
        }
    }

    /** The service looks by itself while it has work to do, so events are not needed. */
    override fun onAccessibilityEvent(event: AccessibilityEvent) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        window.hide()
        scope.cancel()
        super.onDestroy()
    }

    private fun tick(job: PickedJob) {
        val now = System.currentTimeMillis()
        val front = frontPackage()
        val inJobApp = front != null && Source.entries.any { it.canRead && it.appPackage == front }
        if (inJobApp) window.show(small = false) { FloatingReader(app) } else window.hide()
        if (now < restUntil) return
        val known = state
        if (known?.jobId != job.id) {
            // Never take over the screen while the user is doing something else.
            if (!inJobApp && front != packageName) return leave(job, now)
            awaySince = null
            state = ReadState(job.id, movedAt = now)
            openJob(this, job.source, job.url, Intent.FLAG_ACTIVITY_CLEAR_TASK)
            return
        }
        if (front != job.source.appPackage) return leave(job, now)
        awaySince = null
        read(job, known, now)
    }

    private fun leave(job: PickedJob, now: Long) {
        val since = awaySince ?: now.also { awaySince = it }
        if (now - since > AWAY_MS) app.readings.stop("You left ${job.source.label}, so reading stopped. What was read is kept.")
    }

    private fun read(job: PickedJob, before: ReadState, now: Long) {
        val look = look(job) ?: return
        // Pages load in bursts; act only once two looks in a row are the same, or when the page never rests.
        val sign = look.nodes.hashCode()
        if (sign != lastLook && ++restless < MAX_RESTLESS) {
            lastLook = sign
            return
        }
        lastLook = sign
        restless = 0
        val page = PageReader.read(look.nodes, job.title, scrolled = before.lines.isNotEmpty())
        val known = PageWalker.notice(page, before, now)
        var moved = true
        val step = PageWalker.step(page, known, now)
        when (step) {
            ReadStep.Wait -> Unit
            ReadStep.Reopen -> openJob(this, job.source, job.url)
            ReadStep.ScrollDown -> moved = scrollDown(look)
            is ReadStep.Unfold -> press(look, step.node)
            is ReadStep.GiveUp -> return app.readings.stop(step.why)
            is ReadStep.Finish -> {
                val last = app.store.reading.value?.let { r -> r.jobs.count { it.id !in r.results } } == 1
                app.readings.finished(job, step.result, known.lines)
                state = null
                restUntil = now + Random.nextLong(REST_MS.first, REST_MS.last)
                if (last) startActivity(
                    Intent(this, MainActivity::class.java).putExtra(MainActivity.OPEN_PILOT, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                return
            }
        }
        state = PageWalker.after(step, known, now, moved)
    }

    // The screen

    private fun frontWindow(): AccessibilityWindowInfo? =
        windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.maxByOrNull { it.layer }

    private fun frontPackage(): String? = frontWindow()?.root?.packageName?.toString()

    private fun look(job: PickedJob): Look? {
        // Android keeps a copy of the screen, which can lag behind by half a minute. Setting the service's details drops it.
        if (Build.VERSION.SDK_INT >= 33) clearCache() else serviceInfo = serviceInfo
        val root = frontWindow()?.root?.takeIf { it.packageName?.toString() == job.source.appPackage } ?: return null
        val look = Look(mutableListOf(), mutableListOf(), mutableListOf())
        collect(root, look.views as MutableList, look.nodes as MutableList, look.scrollable as MutableList)
        return look
    }

    private fun collect(node: AccessibilityNodeInfo, views: MutableList<AccessibilityNodeInfo>, out: MutableList<UiNode>, scrollable: MutableList<AccessibilityNodeInfo>) {
        if (out.size >= MAX_NODES) return
        val type = node.className?.toString().orEmpty()
        // A web page reports its content only after being asked, and Android may hold an older copy.
        if (type.endsWith("WebView")) node.refresh()
        if (node.isScrollable) scrollable += node
        val text = node.text?.toString().orEmpty()
        val label = node.contentDescription?.toString().orEmpty()
        val named = text.isNotBlank() || label.isNotBlank()
        val kind = when {
            node.isEditable -> NodeKind.INPUT
            type.endsWith("Button") && named -> NodeKind.BUTTON
            named -> NodeKind.TEXT
            else -> null
        }
        if (kind != null) {
            views += node
            // What the user typed is none of JobPilot's business.
            out += UiNode(kind, if (kind == NodeKind.INPUT) "" else text, if (kind == NodeKind.INPUT) "" else label, node.viewIdResourceName.orEmpty(), node.isPassword)
        }
        for (i in 0 until node.childCount) node.getChild(i)?.let { collect(it, views, out, scrollable) }
    }

    private fun press(look: Look, index: Int) {
        if (!PageReader.mayPress(look.nodes[index])) return
        var node = look.views[index]
        repeat(4) {
            if (node.isClickable) {
                node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                return
            }
            node = node.parent ?: return
        }
    }

    /**
     * Scrolls the page itself: the largest part that moves up and down. Anything that also moves sideways is left alone,
     * as that could switch to another page. Returns false when the page goes no further.
     */
    private fun scrollDown(look: Look): Boolean {
        val sideways = setOf(AccessibilityAction.ACTION_SCROLL_LEFT, AccessibilityAction.ACTION_SCROLL_RIGHT)
        val down = listOf(AccessibilityAction.ACTION_SCROLL_DOWN, AccessibilityAction.ACTION_SCROLL_FORWARD)
        val page = look.scrollable.filter { it.actionList.none(sideways::contains) && it.className?.contains("ViewPager") != true && it.actionList.any(down::contains) }
            .maxByOrNull { node -> Rect().also(node::getBoundsInScreen).let { it.width() * it.height() } } ?: return false
        return page.performAction(down.first { it in page.actionList }.id)
    }

    companion object {
        private const val LOOK_MS = 900L
        private const val MAX_RESTLESS = 6
        private const val MAX_NODES = 1500
        private const val AWAY_MS = 20_000L
        private val REST_MS = 3_000L..8_000L

        fun isOn(context: Context): Boolean =
            Secure.getString(context.contentResolver, Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
                .split(':').any { it.startsWith("${context.packageName}/") }
    }
}
