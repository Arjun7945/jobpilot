package com.jobpilot

import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val Rounded = RoundedCornerShape(22.dp)
private val Buttons = RoundedCornerShape(14.dp)

/** Over the job app: which job this is and the two ways on, as a card or as a small round badge. */
@Composable
fun FloatingPilot(app: JobPilotApp) {
    val round by app.store.round.collectAsStateWithLifecycle()
    val small by app.barSmall.collectAsStateWithLifecycle()
    val now = round ?: return
    val job = now.current ?: return
    if (small) Badge(now) { app.barSmall.value = false }
    else Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ring(now, 46.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 4.dp)) {
                Text(job.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Note("Job ${now.number} of ${now.jobs.size}, ${job.source.label}")
            }
            // The app sometimes shows its home page instead of the job.
            Tool(Icons.Filled.Refresh, "Open the job again") { app.rounds.openCurrent(app) }
            Tool(Icons.Filled.KeyboardArrowDown, "Make it small") { app.barSmall.value = true }
        }
        FilesLine(app, job.id)
        val settled = rememberSettled(job.id)
        ButtonRow {
            SecondaryButton("Skip", { app.rounds.answer(job.id, Answer.SKIPPED) }, Modifier.weight(1f), enabled = settled)
            PrimaryButton(if (now.isLast) "Done, finish" else "Done, next", { app.rounds.answer(job.id, Answer.APPLIED) }, Modifier.weight(1.6f), enabled = settled)
        }
    }
}

/** Android opens the folder used last, which need not be the recent files. */
const val FIND_FILE = "If you don't see it there, tap the three lines and choose JobPilot."

/**
 * Gets a resume or cover letter ready for the job site's upload button: it becomes the newest file, so Android's file picker
 * shows it first. JobPilot cannot and does not put it into the page; the user picks it.
 */
@Composable
private fun FilesLine(app: JobPilotApp, jobId: String) {
    val context = LocalContext.current
    val settings by app.store.settings.collectAsStateWithLifecycle()
    /** What the user is choosing between: true for the cover letters, false for the resumes. */
    var choosing by remember(jobId) { mutableStateOf<Boolean?>(null) }
    var ready by remember(jobId) { mutableStateOf<String?>(null) }
    fun use(file: Resume) {
        app.resumes.bringUp(file.id)
        ready = file.name
        choosing = null
    }
    choosing?.let { letters ->
        Column {
            Note("Which one?")
            settings.files(letters).forEach { QuietButton(it.name, { use(it) }) }
        }
        return
    }
    Column {
        ready?.let {
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                Text("$it is ready", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                Note("Now tap upload on the job site and pick it. $FIND_FILE")
            }
        }
        if (settings.resumes.isEmpty()) QuietButton("Add my resume", {
            context.startActivity(Intent(context, MainActivity::class.java).putExtra(MainActivity.OPEN_PROFILE, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        else Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            listOf(false, true).forEach { letters ->
                val files = settings.files(letters)
                if (files.isNotEmpty()) QuietButton(if (letters) "My cover letter" else "My resume", { files.singleOrNull()?.let(::use) ?: run { choosing = letters } })
            }
        }
    }
}

/** Over the job app while JobPilot reads. */
@Composable
fun FloatingReader(app: JobPilotApp) {
    val reading by app.store.reading.collectAsStateWithLifecycle()
    val now = reading?.takeIf { !it.over } ?: return
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ring((now.number - 1) / now.jobs.size.toFloat(), 46.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("Reading job ${now.number} of ${now.jobs.size}", style = MaterialTheme.typography.titleSmall)
                Note("Only reading. Nothing is sent.")
            }
            SecondaryButton("Stop", { app.readings.stop() })
        }
    }
}

/** The frame both share. The short line at the top shows that it can be dragged. */
@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val width = (LocalConfiguration.current.screenWidthDp - 16).coerceAtMost(380).dp
    MaterialTheme(shapes = Shapes(Buttons, Buttons, Buttons, Buttons, Buttons), colorScheme = colors, typography = MaterialTheme.typography) {
        Column(
            Modifier.appear().padding(8.dp).width(width - 16.dp).shadow(10.dp, Rounded).background(colors.surfaceContainerLow, Rounded).border(1.dp, colors.outlineVariant, Rounded)
                .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(width = 36.dp, height = 4.dp).background(colors.outline, CircleShape))
            }
            content()
        }
    }
}

/** The small form: the logo in a ring that fills up, with the count below it. */
@Composable
private fun Badge(round: Round, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.appear().padding(6.dp).semantics { contentDescription = "JobPilot, job ${round.number} of ${round.jobs.size}. Show Done and Skip" }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(Modifier.padding(bottom = 9.dp).shadow(8.dp, CircleShape)) { Ring(round, 62.dp) }
        Text(
            "${round.number}/${round.jobs.size}",
            Modifier.clearAndSetSemantics { }.background(colors.primary, CircleShape).padding(horizontal = 9.dp, vertical = 1.dp), style = Figures.tiny, color = colors.onPrimary,
        )
    }
}

@Composable
private fun Ring(round: Round, size: Dp) = Ring(round.answers.size / round.jobs.size.toFloat(), size)

/** The logo on a dark disc, and around it how much is done. */
@Composable
private fun Ring(done: Float, size: Dp) {
    val colors = MaterialTheme.colorScheme
    val shown by animateFloatAsState(done, tween(600, easing = FastOutSlowInEasing), label = "done")
    Box(Modifier.size(size).background(colors.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val line = 3.dp.toPx()
            val box = Size(this.size.width - line, this.size.height - line)
            drawArc(colors.outlineVariant, 0f, 360f, false, Offset(line / 2, line / 2), box, style = Stroke(line))
            if (shown > 0f) drawArc(colors.primary, -90f, 360f * shown, false, Offset(line / 2, line / 2), box, style = Stroke(line, cap = StrokeCap.Round))
        }
        Icon(painterResource(R.drawable.ic_notification), contentDescription = null, Modifier.size(size * 0.5f), tint = colors.primary)
    }
}

@Composable
private fun Tool(icon: ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.size(44.dp).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }

/** Grows into place once. With animations switched off in Android it is simply there. */
@Composable
private fun Modifier.appear(): Modifier {
    val scale = remember { Animatable(0.9f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, tween(180, easing = FastOutSlowInEasing)) }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
        alpha = ((scale.value - 0.9f) * 10f).coerceIn(0f, 1f)
    }
}
