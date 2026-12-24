package com.jobpilot

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Long enough that a second tap meant for the last job does not answer for the next one. */
private const val SETTLE_MS = 1_500L

@Composable
fun rememberSettled(jobId: String): Boolean {
    var settled by remember(jobId) { mutableStateOf(false) }
    LaunchedEffect(jobId) {
        delay(SETTLE_MS)
        settled = true
    }
    return settled
}

/** Done and Skip on JobPilot's own page, for whoever comes back here between the jobs. */
@Composable
fun RoundPage(model: MainViewModel, round: Round) {
    val context = LocalContext.current
    val job = round.current ?: return
    val settled = rememberSettled(job.id)
    var stopping by rememberSaveable { mutableStateOf(false) }
    FormPage("Applying") {
        Progress(round.jobs.size, round.number - 1, "Job ${round.number} of ${round.jobs.size}") { round.answers[round.jobs[it].id] == Answer.APPLIED }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(job.title, style = MaterialTheme.typography.headlineSmall)
            Text(job.company)
            Note(job.source.label)
        }
        SecondaryButton("Open the job again", { model.openAgain(context) }, Modifier.fillMaxWidth())
        Section("Have you applied?", "Done marks this job as applied and opens the next one.") {
            PrimaryButton(if (round.isLast) "Done, finish" else "Done, next", { model.answer(job, Answer.APPLIED, context) }, Modifier.fillMaxWidth(), enabled = settled)
            SecondaryButton(if (round.isLast) "Skip it and finish" else "Skip, next job", { model.answer(job, Answer.SKIPPED, context) }, Modifier.fillMaxWidth(), enabled = settled)
        }
        if (!rememberMayShowBar()) Section("The floating pilot", "JobPilot can float over the job app with Done and Skip, so you need not come back here. " + HOW_TO_ALLOW_BAR) {
            SecondaryButton("Allow the pilot", { openBarPermission(context) }, Modifier.fillMaxWidth())
        }
        if (round.answers.isNotEmpty()) Section("So far") { Answers(model, round) }
        QuietButton("Stop here", { stopping = true })
    }
    if (stopping) AlertDialog(
        onDismissRequest = { stopping = false },
        title = { Text("Stop here?") },
        text = { Text("What you did so far is kept. The other jobs stay on your list.") },
        confirmButton = { PrimaryButton("Stop", { stopping = false; model.stopRound() }) },
        dismissButton = { SecondaryButton("Keep going", { stopping = false }) },
    )
}

/** The end of a round. A slip of the finger can still be put right here. */
@Composable
fun RoundDone(model: MainViewModel, round: Round, links: Links) {
    val applied = round.count(Answer.APPLIED)
    val left = round.jobs.count { it.id !in round.answers }
    FormPage(if (round.stopped) "Stopped" else "All done") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("$applied", style = Figures.large)
            Text(if (applied == 1) "application sent" else "applications sent", style = MaterialTheme.typography.titleMedium)
            Note(
                listOfNotNull("${round.count(Answer.SKIPPED)} skipped", "$left still on your list".takeIf { left > 0 }).joinToString(", ") + ". Everything is saved in Activity.",
            )
        }
        PrimaryButton("Finish", { model.closeRound(); links.hunt() }, Modifier.fillMaxWidth())
        QuietButton("Choose more jobs", model::closeRound)
        if (round.answers.isNotEmpty()) Section("Your jobs", "Tap Change if one is wrong.") { Answers(model, round) }
    }
}

@Composable
private fun Answers(model: MainViewModel, round: Round) = Column {
    round.jobs.filter { it.id in round.answers }.forEach { job ->
        val applied = round.answers[job.id] == Answer.APPLIED
        Rule()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 10.dp).padding(end = 12.dp)) {
                Text(job.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Note("${job.company}, ${job.source.label}")
                Text(if (applied) "Applied" else "Skipped", style = MaterialTheme.typography.bodySmall)
            }
            QuietButton("Change", { model.correct(job, if (applied) Answer.SKIPPED else Answer.APPLIED) }, Modifier.semantics { contentDescription = "Change ${job.title} to ${if (applied) "skipped" else "applied"}" })
        }
    }
}

/** One mark for each job, with the plane of the logo at the current one. [at] counts from 0 and may lie past the end. */
@Composable
private fun Progress(count: Int, at: Int, text: String, filled: (Int) -> Boolean) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text, style = MaterialTheme.typography.titleMedium)
        Canvas(Modifier.fillMaxWidth().height(30.dp)) {
            val base = size.height - 8.dp.toPx()
            val gap = size.width / count
            val mark = minOf(8.dp.toPx(), gap * 0.6f)
            fun x(i: Int) = gap * (i + 0.5f)
            drawLine(colors.outlineVariant, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
            if (at < count) drawLine(colors.tertiary, Offset(0f, base), Offset(x(at), base), 2.dp.toPx())
            repeat(count) { i ->
                val corner = Offset(x(i) - mark / 2, base - mark / 2)
                when {
                    i == at -> {
                        val s = 14.dp.toPx()
                        val plane = Path().apply {
                            moveTo(x(i) + s * 0.6f, base - s * 1.45f)
                            lineTo(x(i) - s * 0.8f, base - s * 0.82f)
                            lineTo(x(i) - s * 0.2f, base - s * 0.62f)
                            lineTo(x(i), base)
                            close()
                        }
                        drawPath(plane, colors.tertiary)
                    }
                    i < at -> drawRect(if (filled(i)) colors.onSurface else colors.outline, corner, Size(mark, mark))
                    else -> {
                        drawRect(colors.surface, corner, Size(mark, mark))
                        drawRect(colors.outline, corner, Size(mark, mark), style = Stroke(1.dp.toPx()))
                    }
                }
            }
        }
    }
}

// Reading job pages

@Composable
fun ReadingPage(model: MainViewModel, reading: Reading) {
    if (!reading.over) return FormPage("Reading job pages") {
        Progress(reading.jobs.size, reading.number - 1, "Job ${reading.number} of ${reading.jobs.size}") { reading.results[reading.jobs[it].id] == ReadResult.READ }
        Text("JobPilot opens each job and reads its page. It does not apply to any of them. Leave the job app open.")
        reading.current?.let { Column { Text(it.title, style = MaterialTheme.typography.titleSmall); Note("${it.company}, ${it.source.label}") } }
        SecondaryButton("Stop reading", model::stopReading, Modifier.fillMaxWidth())
    }
    FormPage(if (reading.stopped) "Reading stopped" else "Details read") {
        reading.why?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${reading.results.count { it.value == ReadResult.READ }}", style = Figures.large)
            Text(if (reading.jobs.size == 1) "of 1 job page read" else "of ${reading.jobs.size} job pages read", style = MaterialTheme.typography.titleMedium)
        }
        val other = reading.results.values.filter { it != ReadResult.READ }.groupingBy { it }.eachCount()
        if (other.isNotEmpty()) Column { other.forEach { (result, n) -> FigureRow(result.label, "$n") } }
        PrimaryButton("See the jobs", model::closeReading, Modifier.fillMaxWidth())
    }
}
