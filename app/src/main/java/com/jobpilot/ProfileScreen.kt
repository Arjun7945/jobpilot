package com.jobpilot

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** What the user does, in one line: "Software and IT, 3 years". */
fun Settings.inShort(): String = listOfNotNull(
    Profession.of(field)?.takeIf { it != Profession.OTHER }?.label,
    requirements.years.takeIf { it > 0 }?.let { if (it == 1) "1 year" else "$it years" },
).joinToString()

/** Up to two letters for the round picture: "Asha Mary Nair" gives "AN". */
fun initials(name: String): String = name.split(' ').filter { it.isNotBlank() }.let { words -> listOfNotNull(words.firstOrNull(), words.drop(1).lastOrNull()) }
    .joinToString("") { it.take(1).uppercase() }

/** Everything about the user on one page. Name and address come from Gmail; skills have a page of their own. Only the files are changed here. */
@Composable
fun ProfileScreen(model: MainViewModel, onBack: () -> Unit, openSkills: () -> Unit, openSites: () -> Unit) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val connected by model.hasPassword.collectAsStateWithLifecycle()
    LaunchedEffect(connected) { model.loadName() }
    FormPage("Profile", onBack) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val colors = MaterialTheme.colorScheme
            val shown = settings.fullName.ifBlank { if (connected) settings.gmailAddress else "" }
            Box(Modifier.size(64.dp).background(colors.primary, CircleShape).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
                if (shown.isEmpty()) Icon(painterResource(R.drawable.ic_notification), contentDescription = null, Modifier.size(32.dp), tint = colors.onPrimary)
                else Text(initials(shown), style = MaterialTheme.typography.headlineSmall, color = colors.onPrimary)
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (settings.fullName.isNotBlank()) Text(settings.fullName, style = MaterialTheme.typography.headlineSmall)
                Text(if (connected) settings.gmailAddress else "Gmail is not connected")
                settings.inShort().takeIf { it.isNotEmpty() }?.let { Note(it) }
            }
        }
        if (!connected) SecondaryButton("Connect Gmail", openSites, Modifier.fillMaxWidth())
        Files(model, settings.files(letters = false), letters = false)
        Files(model, settings.files(letters = true), letters = true)
        Section("My skills") {
            val (support, main) = settings.requirements.skills.partition { it.support }
            Text(if (main.isEmpty()) "No main skills yet." else main.joinToString { it.name })
            if (support.isNotEmpty()) Note("And ${support.size} supporting skills.")
            if (settings.requirements.titles.isNotEmpty()) Note("Looking for: ${settings.requirements.titles.joinToString()}")
            QuietButton("Change skills and preferences", openSkills)
        }
    }
}

@Composable
private fun Files(model: MainViewModel, files: List<Resume>, letters: Boolean) {
    val one = if (letters) "cover letter" else "resume"
    val context = LocalContext.current
    val problem by model.resumeProblem.collectAsStateWithLifecycle()
    var removing by remember { mutableStateOf<Resume?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) model.addResume(uri, letters) }
    Section(
        if (letters) "My cover letters" else "My resumes",
        if (letters) "Optional, for sites that ask for one. It works like the resume: tap My cover letter on the floating pilot, then upload on the site."
        else "Add it once, from wherever it is on your phone. When a job site asks for it, tap My resume on the floating pilot, then upload on the site, and pick it from the list. $FIND_FILE",
    ) {
        files.forEach { resume ->
            Column {
                Text(resume.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Note(ResumeRules.size(resume.size))
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    QuietButton("Open", {
                        openSystem(
                            context, Intent(Intent.ACTION_VIEW).setDataAndType(model.resumeUri(resume.id), resume.type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                            "No app on this phone can show this file. Job sites can still use it.",
                        )
                    })
                    QuietButton("Remove", { removing = resume })
                }
            }
        }
        problem?.takeIf { it.first == letters }?.let { Problem(it.second) }
        SecondaryButton(
            if (files.isEmpty()) "Add my $one" else "Add another $one", { model.resumeProblem.value = null; pick.launch(ResumeRules.TYPES.toTypedArray()) },
            Modifier.fillMaxWidth(), enabled = files.size < ResumeRules.MAX_COUNT,
        )
        Note(if (files.size < ResumeRules.MAX_COUNT) "PDF or Word, up to 10 MB. JobPilot keeps its own copy." else "You have ${files.size}, which is the most JobPilot keeps.")
    }
    removing?.let { resume ->
        AlertDialog(
            onDismissRequest = { removing = null }, title = { Text("Remove this $one?") },
            text = { Text("JobPilot deletes its copy of ${resume.name}. The file you added it from stays.") },
            confirmButton = { PrimaryButton("Remove", { removing = null; model.removeResume(resume.id) }) },
            dismissButton = { SecondaryButton("Cancel", { removing = null }) },
        )
    }
}
