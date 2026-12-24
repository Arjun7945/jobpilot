package com.jobpilot

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlin.math.abs

/** Where a floating window may be: numbers only, so the rules can be tested. */
object FloatRules {
    /** The place nearest to [at] at which a window of [size] is fully inside [room]. */
    fun inside(at: Int, size: Int, room: Int): Int = at.coerceIn(0, (room - size).coerceAtLeast(0))

    /** A small window goes to the nearer side, out of the way of the text. */
    fun side(x: Int, width: Int, room: Int): Int = if (x + width / 2 < room / 2) 0 else (room - width).coerceAtLeast(0)
}

/**
 * JobPilot over another app. The user can drag it anywhere, and it stays where they put it. It never takes the keyboard.
 * [type] is the kind of window Android allows here. [load] and [save] keep the place for next time.
 */
class FloatingWindow(
    private val context: Context, private val type: Int, private val load: () -> Pair<Int, Int>? = { null }, private val save: (Int, Int) -> Unit = { _, _ -> },
) {
    private val manager = context.getSystemService(WindowManager::class.java)
    private var view: Draggable? = null
    private var owner: Owner? = null
    private var params: WindowManager.LayoutParams? = null

    /** The small form, which rests at a side of the screen. */
    private var small = false

    fun show(small: Boolean, content: @Composable () -> Unit) {
        val changed = this.small != small
        this.small = small
        if (view != null) {
            if (changed) view?.post(::settle)
            return
        }
        val owner = Owner().also { owner = it }
        val at = load()
        val layout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = "JobPilot"
            x = at?.first ?: 0
            y = at?.second ?: 0
        }
        params = layout
        val frame = Draggable(context, at == null)
        frame.setViewTreeLifecycleOwner(owner)
        frame.setViewTreeSavedStateRegistryOwner(owner)
        frame.addView(ComposeView(context).apply { setContent { JobPilotTheme { CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface, content = content) } } })
        view = frame
        manager.addView(frame, layout)
        owner.resume()
    }

    fun hide() {
        view?.let(manager::removeView)
        owner?.destroy()
        view = null
        owner = null
        params = null
    }

    /** Brings it back into view after the screen was turned. */
    fun settle() {
        val frame = view ?: return
        val now = params ?: return
        val (width, height) = room()
        val x = if (small) FloatRules.side(now.x, frame.width, width) else FloatRules.inside(now.x, frame.width, width)
        frame.glide(x, FloatRules.inside(now.y, frame.height, height))
    }

    /** The screen without the system's own bars. */
    private fun room(): Pair<Int, Int> {
        val metrics = manager.currentWindowMetrics
        val bars = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
        return metrics.bounds.width() - bars.left - bars.right to metrics.bounds.height() - bars.top - bars.bottom
    }

    /** Takes over once a finger moves, wherever it started, so its buttons can still be tapped. */
    @SuppressLint("ViewConstructor")
    private inner class Draggable(context: Context, private var unplaced: Boolean) : FrameLayout(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var fromX = 0
        private var fromY = 0
        private var glide: ValueAnimator? = null

        init {
            // Not seen until its first place is known.
            if (unplaced) alpha = 0f
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            super.onLayout(changed, left, top, right, bottom)
            if (!changed) return
            post {
                val now = params ?: return@post
                val (width, height) = room()
                if (unplaced) {
                    unplaced = false
                    // Job apps keep their Apply button at the very bottom, so it starts above that.
                    place((width - this.width) / 2, height - this.height - (FIRST_LIFT_DP * resources.displayMetrics.density).toInt())
                    alpha = 1f
                } else if (glide?.isRunning != true) place(if (small) FloatRules.side(now.x, this.width, width) else now.x, now.y)
            }
        }

        override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    glide?.cancel()
                    downX = event.rawX
                    downY = event.rawY
                    fromX = params?.x ?: 0
                    fromY = params?.y ?: 0
                }
                MotionEvent.ACTION_MOVE -> return abs(event.rawX - downX) > slop || abs(event.rawY - downY) > slop
            }
            return false
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> place(fromX + (event.rawX - downX).toInt(), fromY + (event.rawY - downY).toInt())
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    settle()
                    performClick()
                }
            }
            return true
        }

        override fun performClick(): Boolean = super.performClick()

        fun place(x: Int, y: Int) {
            val now = params ?: return
            val (width, height) = room()
            now.x = FloatRules.inside(x, this.width, width)
            now.y = FloatRules.inside(y, this.height, height)
            if (isAttachedToWindow) manager.updateViewLayout(this, now)
        }

        fun glide(toX: Int, toY: Int) {
            val now = params ?: return
            val (startX, startY) = now.x to now.y
            glide?.cancel()
            glide = ValueAnimator.ofFloat(0f, 1f).setDuration(GLIDE_MS).apply {
                addUpdateListener { place(startX + ((toX - startX) * it.animatedFraction).toInt(), startY + ((toY - startY) * it.animatedFraction).toInt()) }
                start()
            }
            save(toX, toY)
        }
    }

    private class Owner : SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

        init {
            saved.performRestore(null)
        }

        fun resume() = registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        fun destroy() = registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    }

    private companion object {
        const val GLIDE_MS = 180L
        const val FIRST_LIFT_DP = 72
    }
}
