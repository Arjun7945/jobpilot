package com.jobpilot

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** The first page: how it works in three lines, and the button to begin. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HuntScreen(model: MainViewModel, links: Links) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val connected by model.hasPassword.collectAsStateWithLifecycle()
    val checking by model.checking.collectAsStateWithLifecycle()
    val offline by model.waitingForNet.collectAsStateWithLifecycle()
    val last by model.lastCheck.collectAsStateWithLifecycle()
    val missing = missingForHunt(model)
    val sites = settings.connected
    val hunted = settings.hunted
    val free = connected && !checking

    FormPage("Hunt", action = { MoreMenu(links.guide, links.about) }) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (settings.fullName.isNotBlank()) Text("Hi ${settings.fullName}", style = MaterialTheme.typography.titleMedium)
            Text("1. Hunt reads your job alert emails.")
            Text("2. You choose the jobs.")
            Text("3. JobPilot takes you to each one, and you apply.")
        }
        if (missing.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Before the first hunt: ${missing.joinToString()}", color = MaterialTheme.colorScheme.primary)
            PrimaryButton("Set up JobPilot", links.guide, Modifier.fillMaxWidth())
        } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Email", style = MaterialTheme.typography.titleSmall)
            if (settings.accounts.size > 1) Choices(settings.accounts.map { it.id to it.address }, settings.activeId, enabled = !checking, onSelect = model::useAccount)
            else Text(settings.gmailAddress)
            QuietButton("Add or remove emails", links.sites)
            Text("Where to hunt", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (sites.size > 1) TickChip("All", hunted.size == sites.size, enabled = free) { model.update { it.copy(huntPick = emptySet()) } }
                sites.forEach { site -> TickChip(site.label, site in hunted, enabled = free) { on -> model.update { it.tick(site, on) } } }
            }
            QuietButton("Add or remove portals", links.sites)
            PrimaryButton(
                when {
                    offline -> "Waiting for internet"
                    checking -> "Hunting"
                    sites.isEmpty() -> "Add a portal first"
                    hunted.size == 1 -> "Hunt ${hunted.first().label}"
                    hunted.size == sites.size -> "Hunt all ${sites.size} portals"
                    else -> "Hunt ${hunted.size} portals"
                },
                model::checkNow, Modifier.fillMaxWidth(), enabled = free && sites.isNotEmpty(),
            )
            if (offline) {
                Note("The phone is not online. The hunt starts by itself once it is connected to Wi-Fi or mobile data.")
                QuietButton("Cancel this hunt", model::cancelHunt)
            }
        }
        HuntLive(model)
        // The result before is out of date while a new hunt is on.
        if (!checking) last?.let { Result(it, model, links) }
    }
}

/** What the last hunt found, and the way on. */
@Composable
private fun Result(check: LastCheck, model: MainViewModel, links: Links) = Section(
    "Last hunt", "Finished ${relative(check.at)}" + (if (check.sites.isEmpty()) "" else ", in ${HuntProgress.names(check.sites)}") + ".",
) {
    if (check.error != null) {
        Problem("It did not work. ${check.error}")
        return@Section
    }
    if (check.jobsAdded == 0) Text(if (check.emailsRead == 0) "No new alert emails since the hunt before." else "No new jobs in ${check.emailsRead} new emails.")
    else {
        Text("${check.jobsAdded}", style = Figures.large)
        Text((if (check.jobsAdded == 1) "new job. " else "new jobs. ") + if (check.matches == 1) "1 matches your skills." else "${check.matches} match your skills.")
        val unclear = check.found.values.sumOf { it.unclear }
        if (unclear > 0) Note("$unclear more do not show their skills in the email.")
        if (check.found.size > 1) Note(check.found.entries.sortedBy { it.key }.joinToString(". ") { (site, f) -> "${site.label}: ${f.new} new" } + ".")
    }
    if (check.coverage.values.any { it.read < it.total }) {
        Note("Emails read with your effort setting: " + check.coverage.entries.sortedBy { it.key }.joinToString { (site, c) -> "${site.label} ${c.read} of ${c.total}" })
    }
    if (check.unreadableEmails > 0) Note("No jobs found in ${check.unreadableEmails} of the emails.")
    val settings by model.settings.collectAsStateWithLifecycle()
    val offered by model.offered.collectAsStateWithLifecycle()
    val waiting = remember(offered) { Picks.firstOfEach(offered.orEmpty()).count { it.verdict.match == Match.YES } }
    if (settings.filter.on) Note("Your filter hides other jobs: ${settings.filter.describe()}.")
    SecondaryButton(if (waiting > 0) "Choose from $waiting matching jobs" else "Choose jobs", links.pilot, Modifier.fillMaxWidth())
    QuietButton("See all jobs", { links.jobs(JobList.ALL) })
}

private fun relative(time: Long): String =
    DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
        .toString().replaceFirstChar(Char::lowercase)

/** The ⋮ menu at the top of the Hunt tab. */
@Composable
private fun MoreMenu(openGuide: () -> Unit, openAbout: () -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    IconButton({ open = true }) { Icon(Icons.Filled.MoreVert, "More") }
    DropdownMenu(open, { open = false }) {
        DropdownMenuItem({ Text("How it works") }, onClick = { open = false; openGuide() })
        DropdownMenuItem({ Text("About JobPilot") }, onClick = { open = false; openAbout() })
    }
}
