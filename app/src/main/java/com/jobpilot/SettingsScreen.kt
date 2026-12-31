package com.jobpilot

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Where the Settings menu leads to. */
class SettingsLinks(val profile: () -> Unit, val skills: () -> Unit, val sites: () -> Unit, val permissions: () -> Unit, val fresh: () -> Unit)

/** A short menu. Each row says how things stand, so most visits end here. */
@Composable
fun SettingsScreen(model: MainViewModel, links: SettingsLinks) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val connected by model.hasPassword.collectAsStateWithLifecycle()
    val skills = settings.requirements.skills
    val bar = rememberMayShowBar()

    FormPage("Settings") {
        Column {
            MenuRow("Profile", listOf(settings.fullName, settings.files(letters = false).maxByOrNull { it.usedAt }?.name ?: "no resume yet").filter { it.isNotBlank() }.joinToString().replaceFirstChar { it.uppercase() }, settings.files(letters = false).isEmpty(), links.profile)
            MenuRow("My skills and preferences", if (skills.isEmpty()) "No skills yet" else skills.take(4).joinToString { it.name } + if (skills.size > 4) " and ${skills.size - 4} more" else "", skills.isEmpty(), links.skills)
            MenuRow("Gmail and job sites", if (connected) settings.gmailAddress + (settings.accounts.size - 1).let { if (it > 0) " and $it more" else "" } else "Gmail is not connected", !connected, links.sites)
            MenuRow("Permissions", if (bar) "Floating pilot is on" else "Floating pilot is off", !bar, links.permissions)
            MenuRow("Start fresh", "Clear the jobs found so far, or everything", false, links.fresh)
            Rule()
        }
    }
}

/** [urgent] marks a row that needs the user. */
@Composable
private fun MenuRow(title: String, state: String, urgent: Boolean, onClick: () -> Unit) {
    Rule()
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(state, style = MaterialTheme.typography.bodySmall, color = if (urgent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SitesScreen(model: MainViewModel, onBack: () -> Unit) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val connected by model.hasPassword.collectAsStateWithLifecycle()
    var more by rememberSaveable { mutableStateOf(false) }
    FormPage("Gmail and job sites", onBack) {
        GmailSection(model, settings)
        PortalPicker(model)
        AlertHelp()
        Section("How new should jobs be?", "Pick how far back a hunt reads your emails. Your lists then show only jobs of those days, and you can still change that with their filter.") {
            Choices(JobFilter.PERIODS.filter { it.first <= 14 }, settings.lookBackDays) { n -> model.update { it.withDays(n) } }
            Note(
                (when (settings.lookBackDays) {
                    0 -> "Today starts at midnight. "
                    1 -> "1 day means today and yesterday. "
                    else -> ""
                }) + "Indeed and Glassdoor say how old a job is. For other portals, the day of the alert email counts.",
            )
        }
        if (connected) FolderSection(settings.gmailFolder) { name -> model.update { it.copy(gmailFolder = name) } }
        QuietButton(if (more) "Show less" else "More", { more = !more })
        if (more) {
            Section("Effort for each site") {
                SwitchRow(
                    "Read only part of the emails", settings.priorityOn,
                    "At 60%, JobPilot reads the newest 60% of that site's alert emails, so it finds fewer jobs there.",
                ) { on -> model.update { it.copy(priorityOn = on) } }
                if (settings.priorityOn) settings.connected.forEach { source ->
                    PercentRow(source.label, settings.effort[source] ?: 100) { n -> model.update { it.copy(effort = it.effort + (source to n)) } }
                }
            }
            SendersSection(model, settings)
        }
    }
}

@Composable
private fun FolderSection(saved: String, onSave: (String) -> Unit) = Section("Where to look in Gmail") {
    var other by rememberSaveable { mutableStateOf(false) }
    val chosen = if (other) MailFolder.OTHER else MailFolder.of(saved)
    Choices(MailFolder.entries.map { it to it.label }, chosen) {
        other = it == MailFolder.OTHER
        it.folder?.let(onSave)
    }
    when (chosen) {
        MailFolder.INBOX -> Note("Includes the Promotions, Social and Updates tabs.")
        MailFolder.ALL -> Note("Your inbox, archived emails and all labels. Spam and Trash are left out.")
        MailFolder.OTHER -> {
            val current = MailFolder.of(saved)
            var label by rememberSaveable(saved) { mutableStateOf(if (current == MailFolder.OTHER) saved else "") }
            Field(label, { label = it }, "Name of your label", correct = false)
            Note(if (current == MailFolder.OTHER) "JobPilot reads only this label. For a label inside another, type Jobs/Naukri." else "Until you save a label, JobPilot reads ${current.label}. For a label inside another, type Jobs/Naukri.")
            if (label.isNotBlank() && label.trim() != saved) SecondaryButton("Save label", {
                onSave(label.trim())
                other = false
            })
        }
    }
}

@Composable
fun PermissionsScreen(onBack: () -> Unit) = FormPage("Permissions", onBack) {
    BarPermission()
    NotificationPermission()
}

@Composable
fun FreshScreen(model: MainViewModel, onBack: () -> Unit) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val round by model.round.collectAsStateWithLifecycle()
    val checking by model.checking.collectAsStateWithLifecycle()
    val connected by model.hasPassword.collectAsStateWithLifecycle()
    val applying = round?.over == false
    val free = !applying && !checking
    /** What is being asked about: true for everything, false for the found jobs, null for nothing. */
    var asking by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var cleared by rememberSaveable { mutableStateOf<Boolean?>(null) }
    FormPage("Start fresh", onBack) {
        if (applying) Note("You are still going through jobs. Finish or stop that on the Pilot tab first.")
        if (checking) Note("JobPilot is hunting. Try again when it is done.")
        when (cleared) {
            true -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Cleared. The next hunt reads your recent alert emails again.", style = MaterialTheme.typography.titleSmall)
                SecondaryButton("Hunt now", { cleared = null; model.checkNow() }, Modifier.fillMaxWidth(), enabled = connected && free)
            }
            false -> Problem("Nothing was cleared, because JobPilot is busy. Try again in a moment.")
            null -> Unit
        }
        val several = settings.accounts.size > 1
        Section("Clear found jobs", (if (several) "Only those of ${settings.gmailAddress}. " else "") + "Keeps the jobs you applied to, skipped or hid, and your Activity, so they do not come up again.") {
            SecondaryButton("Clear found jobs", { asking = false }, Modifier.fillMaxWidth(), enabled = free)
        }
        Section("Clear everything", (if (several) "Clears the jobs of all your emails. " else "") + "Also clears the jobs you applied to, skipped or hid, and all of your Activity.") {
            SecondaryButton("Clear everything", { asking = true }, Modifier.fillMaxWidth(), enabled = free)
        }
        Note("Both keep your profile, resumes, cover letters, skills, settings and Gmail.")
    }
    asking?.let { everything ->
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(if (everything) "Clear everything?" else "Clear found jobs?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (everything) {
                        Text("All jobs${if (settings.accounts.size > 1) " of all your emails" else ""}, the jobs you applied to and your whole Activity are deleted. This cannot be undone.")
                        Text("JobPilot will no longer know where you applied. If such a job is hunted again, it is offered to you again.")
                    } else {
                        Text("The jobs found so far${if (settings.accounts.size > 1) " in ${settings.gmailAddress}" else ""} are deleted. This cannot be undone.")
                        Text("Jobs you applied to, skipped or hid stay, and so does your Activity.")
                    }
                }
            },
            confirmButton = {
                PrimaryButton(if (everything) "Delete everything" else "Clear", { asking = null; model.startFresh(everything) { cleared = it } })
            },
            dismissButton = { SecondaryButton("Cancel", { asking = null }) },
        )
    }
}

fun openPage(context: Context, url: String) = openSystem(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)), "Open $url in a browser.")

/** The accounts to hunt in, and the way to add one. The first is needed; the setup is the same for all. */
@Composable
fun GmailSection(model: MainViewModel, settings: Settings) {
    val connected by model.hasPassword.collectAsStateWithLifecycle()
    val hunting by model.checking.collectAsStateWithLifecycle()
    val round by model.round.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<MailAccount?>(null) }
    var failed by rememberSaveable { mutableStateOf(false) }
    if (settings.accounts.isNotEmpty()) Section(
        "Your Gmail",
        "JobPilot reads your job alerts, and your name from an email you sent. It changes nothing in Gmail." +
            if (settings.accounts.size > 1) " It hunts in one email at a time, and each has its own job list. Skills, portals and all other settings are the same." else "",
    ) {
        val applying = round?.over == false
        settings.accounts.forEach { account ->
            val active = account.id == settings.activeId
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(account.address, style = MaterialTheme.typography.titleSmall)
                if (active) Text(if (connected) "In use" else "Needs its app password again", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                ButtonFlow {
                    if (!active) QuietButton("Use this email", { adding = false; model.useAccount(account.id) }, enabled = !hunting)
                    QuietButton("Remove", { failed = false; removing = account }, enabled = !hunting && !applying)
                }
            }
        }
        if (hunting) Note("JobPilot is hunting. You can switch or remove an email when it is done.")
        else if (applying) Note("You can remove an email when your round on the Pilot tab is over.")
        if (failed) Problem("Nothing was removed, because JobPilot is busy. Try again in a moment.")
        if (connected && !adding) SecondaryButton("Add another email", { adding = true }, Modifier.fillMaxWidth(), enabled = !hunting)
    }
    if (!connected || adding) ConnectSection(model, if (connected) "" else settings.gmailAddress, onDone = { adding = false }, onCancel = { adding = false }.takeIf { connected })
    removing?.let { account ->
        AlertDialog(
            onDismissRequest = { removing = null }, title = { Text("Remove this email?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("JobPilot deletes the app password of ${account.address} and the jobs found in it. This cannot be undone. Your Gmail itself does not change.")
                    Text("Jobs you applied to or skipped are remembered, and Activity stays.")
                    if (settings.accounts.size == 1) Text("This is your only email. JobPilot cannot hunt until you add one again.")
                }
            },
            confirmButton = { PrimaryButton("Remove", { removing = null; model.removeAccount(account.id) { failed = !it } }) },
            dismissButton = { SecondaryButton("Cancel", { removing = null }) },
        )
    }
}

/** [known] is the address to start with. [onCancel] is null when an account is needed. */
@Composable
private fun ConnectSection(model: MainViewModel, known: String, onDone: () -> Unit, onCancel: (() -> Unit)?) {
    val state by model.gmail.collectAsStateWithLifecycle()
    val hunting by model.checking.collectAsStateWithLifecycle()
    Section(
        if (onCancel == null) "Connect Gmail" else "Add another email",
        "JobPilot needs an app password, a separate 16-letter password that only it uses. Your normal password stays with you.",
    ) {
        val context = LocalContext.current
        Text("1. Switch on 2-Step Verification in your Google account, if it is off.")
        QuietButton("Open Google security", { openPage(context, "https://myaccount.google.com/security") })
        Text("2. Create an app password. Any name will do, such as JobPilot.")
        QuietButton("Open app passwords", { openPage(context, "https://myaccount.google.com/apppasswords") })
        if (onCancel != null) Note("Check the picture at the top of that page: it must be the account you are adding.")
        Text("3. Copy the 16 letters and paste them here. They are stored encrypted, on this phone only.")
        var address by rememberSaveable(known) { mutableStateOf(known) }
        var password by remember { mutableStateOf("") }
        Field(address, { address = it }, "Gmail address", keyboard = KeyboardType.Email)
        OutlinedTextField(
            password, { password = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("App password") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        )
        (state as? GmailState.Failed)?.let { Problem(it.message) }
        val checking = state == GmailState.Checking
        SecondaryButton(
            if (checking) "Connecting" else if (onCancel == null) "Connect Gmail" else "Add this email", { model.connectGmail(address, password, onDone) }, Modifier.fillMaxWidth(),
            enabled = !checking && !hunting && '@' in address && password.isNotBlank(),
        )
        if (onCancel != null) QuietButton("Cancel", onCancel, enabled = !checking)
    }
}

@Composable
private fun SendersSection(model: MainViewModel, settings: Settings) {
    var open by rememberSaveable { mutableStateOf(false) }
    Section("Alert senders", "Only emails from these addresses or domains are read.") {
        QuietButton(if (open) "Hide senders" else "Edit senders", { open = !open })
        if (open) {
            Source.entries.forEach { source ->
                Text(source.label, style = MaterialTheme.typography.titleSmall)
                ChipEditor(settings.senders[source].orEmpty(), "Add an address or domain") { new ->
                    model.update { it.copy(senders = it.senders + (source to new)) }
                }
            }
        }
    }
}
