package com.jobpilot

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

private const val ROWS = 4
private const val EACH_MS = 180L
private const val LINGER_MS = 3_500L

/** The hunt as it happens: the plane passes one letter for each email, and every new job drops into the list. */
@Composable
fun HuntLive(model: MainViewModel) {
    val progress by model.huntProgress.collectAsStateWithLifecycle()
    // A hunt can end within a second of its last email, so its final state stays for a moment.
    var last by remember { mutableStateOf<HuntProgress?>(null) }
    LaunchedEffect(progress) {
        if (progress == null) delay(LINGER_MS)
        last = progress
    }
    val now = progress ?: last ?: return
    val live = MaterialTheme.colorScheme.tertiary
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            when (now.stage) {
                HuntStage.CONNECTING -> "Connecting to Gmail"
                HuntStage.LOOKING -> "Looking for new alerts" + now.sites.takeIf { it.isNotEmpty() }?.let { " from ${HuntProgress.names(it)}" }.orEmpty()
                HuntStage.READING -> when {
                    now.total == 0 -> "No new alert emails"
                    now.read < now.total -> "Reading email ${now.read + 1} of ${now.total}" + (now.reading?.let { ", ${it.label}" } ?: "")
                    now.total == 1 -> "Email read"
                    else -> "All ${now.total} emails read"
                }
            },
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium, color = live,
        )
        Letters(now)
        if (now.found > 0) {
            val found by animateIntAsState(now.found, tween(400), label = "found")
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("$found", style = Figures.medium)
                Note((if (now.found == 1) "new job, " else "new jobs, ") + if (now.matches == 1) "1 matches your skills" else "${now.matches} match your skills", Modifier.padding(bottom = 4.dp))
            }
        }
        Catches(now.latest)
    }
}

/** The way through the emails. Before their number is known, the plane circles between the ends. */
@Composable
private fun Letters(now: HuntProgress) {
    val colors = MaterialTheme.colorScheme
    val counting = now.stage == HuntStage.READING && now.total > 0
    val flown by animateFloatAsState(if (counting) now.read / now.total.toFloat() else 0f, tween(500), label = "flown")
    val searching = if (counting || now.stage == HuntStage.READING) 0f else {
        val loop by rememberInfiniteTransition(label = "search").animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse), label = "search")
        loop
    }
    Canvas(Modifier.fillMaxWidth().height(34.dp).clearAndSetSemantics { }) {
        val base = size.height - 9.dp.toPx()
        val side = 14.dp.toPx()
        val from = side
        val width = size.width - 2 * side
        val at = from + width * if (counting) flown else searching
        drawLine(colors.outline, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
        if (counting) {
            drawLine(colors.tertiary, Offset(0f, base), Offset(at, base), 2.dp.toPx())
            // One letter for each email, as long as they fit side by side.
            val letters = now.total.coerceAtMost((width / 12.dp.toPx()).toInt().coerceAtLeast(1))
            val w = 9.dp.toPx()
            val h = 7.dp.toPx()
            repeat(letters) { i ->
                val x = from + width * (i + 1) / letters
                if (x > at) {
                    val corner = Offset(x - w / 2, base - h / 2)
                    drawRect(colors.surfaceVariant, corner, Size(w, h))
                    drawRect(colors.outline, corner, Size(w, h), style = Stroke(1.dp.toPx()))
                    drawLine(colors.outline, corner, Offset(x, base), 1.dp.toPx())
                    drawLine(colors.outline, Offset(x + w / 2, base - h / 2), Offset(x, base), 1.dp.toPx())
                }
            }
        }
        val s = 14.dp.toPx()
        drawPath(
            Path().apply {
                moveTo(at + s * 0.6f, base - s * 1.45f)
                lineTo(at - s * 0.8f, base - s * 0.82f)
                lineTo(at - s * 0.2f, base - s * 0.62f)
                lineTo(at, base)
                close()
            },
            colors.tertiary,
        )
    }
}

/**
 * The jobs one after the other, although an email brings many at once. When more arrive than can be shown, the display
 * skips ahead, so it never lags behind the hunt.
 */
@Composable
private fun Catches(latest: List<Catch>) {
    val newest by rememberUpdatedState(latest)
    val shown = remember { mutableStateListOf<Catch>() }
    LaunchedEffect(Unit) {
        val seen = mutableSetOf<String>()
        while (true) {
            val waiting = newest.filter { it.id !in seen }
            val next = waiting.lastOrNull()
            if (next != null) {
                if (waiting.size > ROWS * 2) seen += waiting.drop(ROWS * 2).map { it.id }
                seen += next.id
                shown.add(0, next)
                if (shown.size > ROWS) shown.removeAt(shown.lastIndex)
            }
            delay(EACH_MS)
        }
    }
    if (shown.isNotEmpty()) Column(Modifier.heightIn(min = 44.dp).clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shown.forEach { job ->
            key(job.id) {
                AnimatedVisibility(remember { MutableTransitionState(false) }.apply { targetState = true }, enter = slideInHorizontally { -it / 3 } + fadeIn() + expandVertically()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(8.dp).background(markColor(job.match)))
                        Text("${job.title}, ${job.company}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Note("Orange matches your skills. Red is not for you.")
    }
}
