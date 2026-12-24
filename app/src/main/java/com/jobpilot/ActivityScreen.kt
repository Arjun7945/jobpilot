package com.jobpilot

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val day = DateTimeFormatter.ofPattern("EEEE, d MMMM")
private val shortDay = DateTimeFormatter.ofPattern("EEE")
private val clock = DateTimeFormatter.ofPattern("HH:mm")

/** What happened to every job the user went through: this week at a glance, what needs the user, then the days. */
@Composable
fun ActivityScreen(model: MainViewModel) {
    val history by model.applications.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(ActivityFilter.ALL) }
    val zone = ZoneId.systemDefault()
    val all = history.orEmpty()
    fun dayOf(entry: JobApplication) = Instant.ofEpochMilli(entry.at).atZone(zone).toLocalDate()
    val waiting = remember(all) { ActivityStory.waiting(all) }
    val days = remember(all, filter) {
        val pinned = waiting.map { it.id }.toSet()
        all.filter { if (filter == ActivityFilter.ALL) it.id !in pinned else ActivityStory.group(it.outcome) == filter }.groupBy(::dayOf)
    }
    val shown = if (filter == ActivityFilter.NEEDS_YOU) emptyMap() else days

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 32.dp)) {
        item { PageTitle("Activity") }
        when {
            history == null -> item { Note("Loading your history", Modifier.padding(top = 20.dp)) }
            all.isEmpty() -> item {
                Text("Nothing yet. Every job you apply to or skip shows up here.", Modifier.padding(top = 20.dp))
            }
            else -> item {
                Week(remember(all) { ActivityStory.week(all, LocalDate.now(), ::dayOf) }, waiting.size)
                Row(Modifier.padding(top = 20.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActivityFilter.entries.forEach { Choice(it.label, it == filter) { filter = it } }
                }
            }
        }
        if (waiting.isNotEmpty() && (filter == ActivityFilter.ALL || filter == ActivityFilter.NEEDS_YOU)) {
            item(key = "waiting") { DayTitle("Needs you") }
            items(waiting, key = { it.id }) { Entry(it, Instant.ofEpochMilli(it.at).atZone(zone).format(clock), model) }
        }
        shown.forEach { (date, entries) ->
            item(key = date.toString()) {
                DayTitle(
                    when (date) {
                        LocalDate.now() -> "Today"
                        LocalDate.now().minusDays(1) -> "Yesterday"
                        else -> date.format(day)
                    },
                )
            }
            items(entries, key = { it.id }) { Entry(it, Instant.ofEpochMilli(it.at).atZone(zone).format(clock), model) }
        }
        if (all.isNotEmpty() && (if (filter == ActivityFilter.NEEDS_YOU) waiting.isEmpty() else shown.isEmpty() && waiting.isEmpty())) item {
            Note(if (filter == ActivityFilter.NEEDS_YOU) "Nothing needs you right now." else "Nothing here yet.", Modifier.padding(top = 20.dp))
        }
    }
}

@Composable
private fun DayTitle(text: String) =
    Text(text, Modifier.padding(top = 28.dp, bottom = 10.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)

/** Applications sent in the last seven days, with a bar for each day. */
@Composable
private fun Week(days: List<Pair<LocalDate, Int>>, waiting: Int) = Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val total = days.sumOf { it.second }
    val most = days.maxOf { it.second }.coerceAtLeast(1)
    Text("$total", style = Figures.large)
    Text((if (total == 1) "application sent in the last 7 days" else "applications sent in the last 7 days") + if (waiting == 1) ". 1 needs you." else if (waiting > 1) ". $waiting need you." else ".")
    val spoken = days.joinToString { (date, n) -> "${date.format(shortDay)} $n" }
    Row(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Sent by day: $spoken" },
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom,
    ) {
        days.forEach { (date, n) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (n > 0) "$n" else "", style = Figures.tiny)
                Box(Modifier.fillMaxWidth().height(if (n == 0) 2.dp else (48 * n / most).coerceAtLeast(6).dp).background(if (n == 0) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.onSurface))
                Text(date.format(shortDay), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Entry(entry: JobApplication, time: String, model: MainViewModel) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var open by rememberSaveable(entry.id) { mutableStateOf(false) }
    val group = ActivityStory.group(entry.outcome)
    Column {
        Rule()
        Column(
            Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Hide details" else "Show details") { open = !open }.padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row {
                Text(entry.title, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.titleSmall)
                Text(time, style = Figures.tiny, color = colors.onSurfaceVariant)
            }
            Note("${entry.company}, ${entry.source.label}")
            Text(
                ActivityStory.sentence(entry), style = MaterialTheme.typography.bodySmall,
                color = when (group) {
                    ActivityFilter.NEEDS_YOU -> colors.primary
                    ActivityFilter.SENT -> colors.onSurface
                    else -> colors.onSurfaceVariant
                },
            )
        }
        if (entry.outcome == Outcome.CHECK) Column(Modifier.padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Note("Look it up on ${entry.source.label}, then say how it went.")
            ButtonRow {
                SecondaryButton("It was sent", { model.settle(entry, sent = true) }, Modifier.weight(1f))
                SecondaryButton("Not sent", { model.settle(entry, sent = false) }, Modifier.weight(1f))
            }
        }
        if (open) Column(Modifier.padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val answers = entry.answers.filterNot { it.question == WHY_NOT }
            if (answers.isNotEmpty()) Text("Answers in the form", style = MaterialTheme.typography.titleSmall)
            answers.forEach { Column { Note(it.question); Text(it.answer) } }
            if (entry.outcome == Outcome.SKIPPED && entry.mode == ApplyMode.MANUAL) QuietButton(
                "Put it back on my list",
                {
                    model.putBack(entry.jobId) { done ->
                        Toast.makeText(context, if (done) "It is back on your list." else "This job is not skipped any more, or no longer stored.", Toast.LENGTH_LONG).show()
                    }
                },
            )
            ButtonFlow {
                if (entry.outcome == Outcome.APPLIED) QuietButton("I did not apply", { model.settle(entry, sent = false) })
                QuietButton("Open on ${entry.source.label}", { openJob(context, entry.source, entry.url) })
            }
        }
    }
}
