package com.jobpilot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Where the user signs up and switches on job alerts. */
private val Source.page: String?
    get() = when (this) {
        Source.NAUKRI -> "https://www.naukri.com"
        Source.INDEED -> "https://www.indeed.com"
        Source.GLASSDOOR -> "https://www.glassdoor.com"
        Source.LINKEDIN -> "https://www.linkedin.com/jobs"
        Source.FOUNDIT -> "https://www.foundit.in"
        Source.CUTSHORT -> "https://cutshort.io"
        Source.INSTAHYRE -> "https://www.instahyre.com"
        Source.CAREERS -> null
    }

/** The portals JobPilot can read, each with a switch, and a look into the mailbox for those that already send alerts. */
@Composable
fun PortalPicker(model: MainViewModel) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val connected by model.hasPassword.collectAsStateWithLifecycle()
    val state by model.finder.collectAsStateWithLifecycle()
    val found = (state as? Finder.Done)?.found
    Section("Find my job alerts", "JobPilot looks at the senders and subjects of your last ${AlertFinder.DAYS} days of email, to see which portals write to you. It opens none of them.") {
        SecondaryButton(
            if (state == Finder.Looking) "Looking" else "Find my job alerts", model::findAlerts, Modifier.fillMaxWidth(),
            enabled = connected && state != Finder.Looking,
        )
        if (!connected) Note("Connect Gmail first.")
        (state as? Finder.Failed)?.let { Problem(it.message) }
        if (found != null) {
            val off = found.known.keys - settings.connected.toSet()
            when {
                found.known.isEmpty() -> Text("No job alerts yet. Switch them on at a portal below, with this Gmail address.")
                off.isEmpty() -> Text("Every portal that writes to you is already switched on.")
                else -> {
                    Text("These also write to you: ${HuntProgress.names(off)}.")
                    PrimaryButton(if (off.size == 1) "Switch it on" else "Switch them on", { model.update { off.fold(it) { s, site -> s.switch(site, true) } } }, Modifier.fillMaxWidth())
                }
            }
            if (found.others.isNotEmpty()) Note("JobPilot cannot read these yet: ${found.others.joinToString { it.first }}.")
        }
    }
    Section("Portals", "JobPilot reads the alerts of those that are on.") {
        Source.entries.forEach { site ->
            val emails = found?.known?.get(site)
            SwitchRow(
                site.label, site in settings.connected,
                listOfNotNull(
                    "Capgemini, Wipro and other companies whose alerts come from jobs2web.com".takeIf { site == Source.CAREERS },
                    emails?.let { if (it == 1) "1 email in ${AlertFinder.DAYS} days" else "$it emails in ${AlertFinder.DAYS} days" },
                ).joinToString(". ").ifEmpty { null },
            ) { on -> model.update { it.switch(site, on) } }
        }
    }
}

/** How to get a portal to send its jobs by email. */
@Composable
fun AlertHelp() {
    val context = LocalContext.current
    Section("No alerts from a portal yet?", "A portal has to email you before JobPilot can find its jobs.") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("1. Open the portal and sign in with the same Gmail address.")
            Text("2. Search for a job you would like.")
            Text("3. Switch on the job alert for that search, by email, every day.")
        }
        Note("Two or three searches are enough. The first emails usually come within a day.")
        ButtonFlow {
            Source.entries.forEach { site -> site.page?.let { page -> QuietButton("Open ${site.label}", { openPage(context, page) }) } }
        }
        Text("Company careers come from a company's own career page, when you join its talent community.", style = MaterialTheme.typography.bodySmall)
    }
}
