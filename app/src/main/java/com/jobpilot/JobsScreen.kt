package com.jobpilot

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Opens the job in the site's own app when that app accepts the link, otherwise wherever Android sends it. */
fun openJob(context: Context, source: Source, url: String, flags: Int = 0) {
    val view = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    // [flags] are for the site's own app only, not for a browser with the user's other pages.
    val attempts = listOfNotNull(source.appPackage?.let { Intent(view).setPackage(it).addFlags(flags) }, view)
    for (intent in attempts) {
        try {
            return context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            continue
        }
    }
    Toast.makeText(context, "No app on this phone can open the link.", Toast.LENGTH_LONG).show()
}

/** Every job found, or only those that name one of the user's skills, for all sites or one. */
@Composable
fun JobsScreen(model: MainViewModel, list: JobList, onList: (JobList) -> Unit, openFilters: () -> Unit) {
    val loaded by model.shown.collectAsStateWithLifecycle()
    var filtering by remember { mutableStateOf(false) }
    val settings by model.settings.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<JobItem?>(null) }
    val all = loaded?.items.orEmpty()
    val site = settings.jobsSite
    // Worked out once per change, not on every redraw.
    val matches = remember(all) { all.filter { it.verdict.match == Match.YES } }
    val inList = if (list == JobList.ALL) all else matches
    val bySite = remember(inList) { inList.groupingBy { it.job.source }.eachCount() }
    val items = remember(inList, site) { if (site == null) inList else inList.filter { it.job.source == site } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            PageTitle("Jobs", modifier = Modifier.weight(1f))
            QuietButton("My skills", openFilters)
        }
        Column(Modifier.padding(horizontal = 20.dp)) {
            Choices(listOf(JobList.ALL to "${JobList.ALL.label} ${all.size}", JobList.MATCHES to "${JobList.MATCHES.label} ${matches.size}"), list, onSelect = onList)
        }
        Row(
            Modifier.padding(top = 12.dp, bottom = 12.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Choice("All sites", site == null) { model.update { it.copy(jobsSite = null) } }
            // A portal shows up once it is switched on, or as long as there are jobs from it.
            Source.entries.filter { it in settings.connected || it in bySite }.forEach { source ->
                Choice("${source.label} ${bySite[source] ?: 0}", site == source) { model.update { it.copy(jobsSite = source) } }
            }
        }
        FilterLine(model, { filtering = true }, Modifier.padding(horizontal = 20.dp))
        Rule()
        if (items.isEmpty()) {
            Text(
                when {
                    loaded == null -> "Loading jobs"
                    site != null && inList.isNotEmpty() -> "No ${site.label} jobs in this list."
                    loaded?.all == 0 -> "No jobs yet. Go to Hunt to find some."
                    all.isEmpty() -> "No job passes your filter. Pick more days or places, or clear it."
                    settings.requirements.skills.isEmpty() -> "Add your skills first. Tap My skills above."
                    else -> "None of the jobs names one of your skills yet. One is enough for a match."
                },
                Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            // Another list starts at its top, not where the last one was left.
            val scroll = rememberSaveable(list, site, settings.filter, saver = LazyListState.Saver) { LazyListState() }
            LazyColumn(Modifier.fillMaxSize(), scroll, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
                items(items, key = { it.job.id }) { item ->
                    Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Show the job") { open = item }) {
                        JobFacts(item, Modifier.padding(vertical = 14.dp))
                        Rule()
                    }
                }
            }
        }
    }
    open?.let { item ->
        JobSheet(item, onClose = { open = null }, onStatus = { model.setStatus(PickedJob.of(item.job), it); open = null })
    }
    if (filtering) FilterSheet(model) { filtering = false }
}

/** What is special about a job, in a few words, or null. */
private fun label(item: JobItem): String? = when {
    item.job.status == JobStatus.APPLIED -> "Applied"
    item.job.status == JobStatus.CHECK -> "Check this one: the site did not confirm it"
    item.job.status == JobStatus.SKIPPED -> "Skipped"
    item.job.applyType == ApplyType.WEBSITE -> "Apply on website"
    else -> null
}

/** What the coloured mark of a job means, in words, or null for a match. */
private fun meaning(item: JobItem): String? = when (item.verdict.match) {
    Match.YES -> null
    Match.LEFT_OUT -> "Not for you: you left out ${item.verdict.leftOut}"
    Match.NO -> "Not for you: none of your main skills"
    Match.NOT_SHOWN -> if (item.verdict.wanted != null) "Fits ${item.verdict.wanted}. Skills not shown" else "Skills not shown in the email"
}

/** "3 of your skills: Java, Docker, Git", or null when the job names none. */
private fun skillLine(item: JobItem): String? = item.verdict.skills.takeIf { it.isNotEmpty() }
    ?.let { (if (it.size == 1) "1 of your skills: " else "${it.size} of your skills: ") + it.joinToString() }

/** The lines that describe a job in a list. [full] adds what else it asks for in the user's line of [work] and its description, which can be opened. */
@Composable
fun JobFacts(item: JobItem, modifier: Modifier = Modifier, full: Boolean = false, work: Profession? = null) {
    val job = item.job
    val mark = markColor(item.verdict.match)
    Column(
        modifier.drawBehind { drawRect(mark, size = Size(3.dp.toPx(), size.height)) }.padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(job.title, style = MaterialTheme.typography.titleSmall, maxLines = if (full) 4 else 2, overflow = TextOverflow.Ellipsis)
        Note(listOf(job.company, job.location, job.source.label).filter { it.isNotBlank() }.joinToString(", ") + ". ${item.verdict.posted}")
        skillLine(item)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (full) {
            val also = remember(item) { KnownSkills.others("${job.title}\n${job.toJob().text}", item.verdict.skills, work) }
            if (also.isNotEmpty()) Note("Also asks: ${also.take(12).joinToString()}")
        }
        if (item.verdict.notes.isNotEmpty()) Note(item.verdict.notes.joinToString(". "))
        meaning(item)?.let { if (item.verdict.match == Match.NOT_SHOWN) Note(it) else Problem(it) }
        label(item)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = if (job.status == JobStatus.CHECK) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (full) Description(job)
    }
}

/** The job's text, three lines at first. It says where the text comes from, because an email gives only a small part. */
@Composable
fun Description(job: JobEntity, startOpen: Boolean = false) {
    var open by rememberSaveable(job.id) { mutableStateOf(startOpen) }
    val text = remember(job.id, job.description) { if (job.description.isBlank()) job.snippet else PageText.tidy(job.description.lines()) }
    if (text.isBlank()) {
        if (job.readAt != null) Note("The job page could not be read.")
        return
    }
    Column(Modifier.padding(top = 4.dp)) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (open) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
        QuietButton(
            (if (open) "Show less" else "Show all") + if (job.description.isBlank()) " (from the email)" else " (full job page)", { open = !open },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JobSheet(item: JobItem, onClose: () -> Unit, onStatus: (JobStatus) -> Unit) {
    val job = item.job
    val context = LocalContext.current
    ModalBottomSheet(
        onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = MaterialTheme.shapes.large, dragHandle = null,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(job.title, style = MaterialTheme.typography.titleLarge)
            Text(listOf(job.company, job.location, job.salary).filter { it.isNotBlank() }.joinToString("\n"))
            meaning(item)?.let { if (item.verdict.match == Match.NOT_SHOWN) Text(it) else Text(it, color = MaterialTheme.colorScheme.error) }
            label(item)?.let { Text(it) }
            Text(skillLine(item) ?: if (job.description.isBlank()) "The email names none of your skills." else "The job page names none of your skills.")
            Description(job)
            Column {
                item.verdict.reasons.forEach { reason ->
                    Rule()
                    Row(Modifier.padding(vertical = 8.dp)) {
                        Text(reason.text, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodySmall)
                        Text(
                            when (reason.ok) { true -> "Suits you"; false -> "Outside your preferences"; null -> "" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            PrimaryButton("Open on ${job.source.label}", { openJob(context, job.source, job.url) }, Modifier.fillMaxWidth())
            ButtonRow {
                when (job.status) {
                    JobStatus.APPLIED -> SecondaryButton("Not applied", { onStatus(JobStatus.NEW) }, Modifier.weight(1f))
                    JobStatus.CHECK -> {
                        SecondaryButton("It was sent", { onStatus(JobStatus.APPLIED) }, Modifier.weight(1f))
                        SecondaryButton("Not sent", { onStatus(JobStatus.NEW) }, Modifier.weight(1f))
                    }
                    JobStatus.SKIPPED -> {
                        SecondaryButton("I applied", { onStatus(JobStatus.APPLIED) }, Modifier.weight(1f))
                        SecondaryButton("Put it back", { onStatus(JobStatus.NEW) }, Modifier.weight(1f))
                    }
                    else -> {
                        SecondaryButton("I applied", { onStatus(JobStatus.APPLIED) }, Modifier.weight(1f))
                        SecondaryButton("Hide job", { onStatus(JobStatus.HIDDEN) }, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
