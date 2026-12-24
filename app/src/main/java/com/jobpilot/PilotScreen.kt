package com.jobpilot

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Choose the jobs, go through them, see how it went. */
@Composable
fun PilotScreen(model: MainViewModel, links: Links) {
    val round by model.round.collectAsStateWithLifecycle()
    val reading by model.reading.collectAsStateWithLifecycle()
    val now = round
    val pages = reading
    when {
        now != null && !now.over -> RoundPage(model, now)
        now != null -> RoundDone(model, now, links)
        pages != null -> ReadingPage(model, pages)
        else -> Choose(model, links)
    }
}

/** The matching jobs with everything known about them. The user ticks those they want to apply to. */
@Composable
private fun Choose(model: MainViewModel, links: Links) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val offered by model.offered.collectAsStateWithLifecycle()
    val chosen by model.chosen.collectAsStateWithLifecycle()
    val site = settings.jobsSite
    val bySite = remember(offered) { offered.orEmpty().filter { it.verdict.match == Match.YES }.groupingBy { it.job.source }.eachCount() }
    val choices = remember(offered, site) { Picks.firstOfEach(offered.orEmpty().filter { site == null || it.job.source == site }) }
    val (matching, unclear) = remember(choices) { choices.partition { it.verdict.match == Match.YES } }
    val shown by model.shown.collectAsStateWithLifecycle()
    val leftOut = remember(shown, site) {
        shown?.items.orEmpty().filter { it.verdict.match == Match.LEFT_OUT && it.job.status == JobStatus.NEW && (site == null || it.job.source == site) }
    }
    val all = remember(choices, leftOut) { choices + leftOut }
    val count = remember(all, chosen) { all.count { it.job.id in chosen } }
    var openUnclear by rememberSaveable { mutableStateOf(false) }
    var openLeftOut by rememberSaveable { mutableStateOf(false) }
    var filtering by remember { mutableStateOf(false) }
    var ready by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 20.dp)) {
            item {
                PageTitle("Pilot")
                Text("Tick the jobs you want. JobPilot takes you to each one, and you apply.", Modifier.padding(top = 6.dp, bottom = 14.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice("All sites", site == null) { model.update { it.copy(jobsSite = null) } }
                    Source.entries.filter { it in settings.connected || it in bySite }.forEach { source -> Choice("${source.label} ${bySite[source] ?: 0}", site == source) { model.update { it.copy(jobsSite = source) } } }
                }
                FilterLine(model, { filtering = true })
                ReadMore(model, remember(choices) { Reading.waiting(choices) })
                if (matching.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    QuietButton("Select all ${matching.size}", { model.chosen.value += matching.map { it.job.id } })
                    if (count > 0) QuietButton("Clear", { model.chosen.value = emptySet() })
                }
                if (matching.isEmpty()) Nothing(offered, settings, site, links)
                Rule()
            }
            fun list(jobs: List<JobItem>) = items(jobs, key = { it.job.id }) { item -> Tick(model, item, item.job.id in chosen) { model.choose(item.job.id, it) } }
            list(matching)
            if (unclear.isNotEmpty()) item(key = "unclear") {
                Group("Skills not shown (${unclear.size})", "Open them to see whether they suit you.", Match.NOT_SHOWN, openUnclear) { openUnclear = !openUnclear }
            }
            if (openUnclear) list(unclear)
            if (leftOut.isNotEmpty()) item(key = "left out") {
                Group("Not for you (${leftOut.size})", "You left these out, by a word in the title or by the company.", Match.LEFT_OUT, openLeftOut) { openLeftOut = !openLeftOut }
            }
            if (openLeftOut) list(leftOut)
        }
        Rule()
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            PrimaryButton(
                if (count == 0) "Tick at least one job" else if (count == 1) "Apply to 1 job" else "Apply to $count jobs",
                { ready = true }, Modifier.fillMaxWidth(), enabled = count > 0,
            )
        }
    }
    if (filtering) FilterSheet(model) { filtering = false }
    if (ready && count > 0) ReadyDialog(count, onClose = { ready = false }) {
        ready = false
        model.startRound(all)
    }
}

/** Jobs that are not plain matches, behind a line that opens them. */
@Composable
private fun Group(title: String, help: String, match: Match, open: Boolean, onClick: () -> Unit) = Column {
    val mark = markColor(match)
    Column(
        Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Hide them" else "Show them", onClick = onClick).padding(vertical = 16.dp)
            .drawBehind { drawRect(mark, size = Size(3.dp.toPx(), size.height)) }.padding(start = 14.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Note(if (open) help else "Tap to show them.")
    }
    Rule()
}

/** Says why there is nothing to choose from, and what helps. */
@Composable
private fun Nothing(offered: List<JobItem>?, settings: Settings, site: Source?, links: Links) = Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    when {
        offered == null -> Note("Loading your jobs")
        settings.requirements.skills.none { !it.support } -> {
            Text("Add your main skills first, so JobPilot knows which jobs match.")
            PrimaryButton("Add my skills", links.skills, Modifier.fillMaxWidth())
        }
        offered.any { it.verdict.match == Match.YES } && site != null -> Text("No matching ${site.label} jobs. Tap All sites to see the others.")
        settings.filter.on -> Text("No matching job passes your filter. Pick more days or places, or clear it.")
        else -> {
            Text("No matching jobs right now.")
            PrimaryButton("Hunt for jobs", links.hunt, Modifier.fillMaxWidth())
        }
    }
}

/** The last look before the user is taken to the first job. */
@Composable
private fun ReadyDialog(count: Int, onClose: () -> Unit, onStart: () -> Unit) {
    val context = LocalContext.current
    val bar = rememberMayShowBar()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Ready to apply?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (count == 1) "JobPilot opens the job. You fill it in and send it." else "JobPilot opens the first of $count jobs. You fill it in and send it.")
                if (bar) Text("Then tap Done, next on the floating pilot. Skip leaves a job out. You can drag it anywhere.")
                else {
                    Text("To show the floating pilot with Done and Skip over the job app, JobPilot needs your permission to display over other apps.")
                    SecondaryButton("Allow the pilot", { openBarPermission(context) }, Modifier.fillMaxWidth())
                    Note(HOW_TO_ALLOW_BAR)
                    Note("Without it, use JobPilot's notification, or come back here after each job.")
                }
            }
        },
        confirmButton = { PrimaryButton(if (bar) "Start" else "Start without it", onStart) },
        dismissButton = { SecondaryButton("Not yet", onClose) },
    )
}

/** Offers to read the full pages of the jobs that are only known from an email. */
@Composable
private fun ReadMore(model: MainViewModel, waiting: List<JobItem>) {
    if (waiting.isEmpty() || !rememberServiceOn()) return
    val n = minOf(waiting.size, Reading.AT_ONCE)
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SecondaryButton(if (n == 1) "Read full details of 1 job" else "Read full details of $n jobs", { model.readDetails(waiting) }, Modifier.fillMaxWidth())
        Note("Emails show only a few lines. JobPilot opens each job and reads its page, so all your matching skills show here. About half a minute for each job.")
    }
}

@Composable
private fun Tick(model: MainViewModel, item: JobItem, ticked: Boolean, onChange: (Boolean) -> Unit) = Column {
    Row(Modifier.fillMaxWidth().toggleable(ticked, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
        Checkbox(ticked, onCheckedChange = null, Modifier.padding(end = 14.dp, top = 2.dp))
        Column(Modifier.weight(1f)) {
            JobFacts(item, full = true, work = Profession.of(model.settings.value.field))
            if (item.job.description.isBlank() && item.job.source.canRead && rememberServiceOn()) QuietButton("Read full details", { model.readDetails(listOf(item)) })
        }
    }
    Rule()
}
