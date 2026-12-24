package com.jobpilot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private enum class GuideStep(val title: String) {
    WELCOME("Welcome to JobPilot"), PHONE("Set up your phone"), YOU("About you"), SKILLS("What can you do?"), WISHES("What are you looking for?"),
    GMAIL("Connect Gmail"), PORTALS("Choose your portals"), READY("Your first hunt")
}

/**
 * The first start, one thing at a time: the phone, the user, then where the jobs come from. The step is saved, because several
 * of them send the user to another app. It can be left at any point and opened again from the Hunt tab.
 */
@Composable
fun GuideScreen(model: MainViewModel, onDone: () -> Unit) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val steps = GuideStep.entries
    val at = settings.guideStep.coerceIn(0, steps.lastIndex)
    val connected by model.hasPassword.collectAsStateWithLifecycle()
    val bar = rememberMayShowBar()
    fun go(to: Int) = model.update { it.copy(guideStep = to) }
    fun close() {
        model.update { it.copy(guiding = false, guideStep = 0) }
        onDone()
    }
    val step = steps[at]
    val done = when (step) {
        GuideStep.PHONE -> bar
        GuideStep.YOU -> settings.field.isNotEmpty()
        GuideStep.SKILLS -> settings.requirements.skills.isNotEmpty()
        GuideStep.WISHES -> settings.requirements.titles.isNotEmpty()
        GuideStep.GMAIL -> connected
        GuideStep.PORTALS -> settings.connected.isNotEmpty()
        GuideStep.WELCOME, GuideStep.READY -> true
    }
    // Each step is a page of its own, so it starts at the top.
    key(step) {
        FormPage(step.title, action = { QuietButton(if (settings.guiding) "Skip setup" else "Close", ::close) }) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Note("Step ${at + 1} of ${steps.size}")
                Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    steps.indices.forEach { i ->
                        Box(Modifier.weight(1f).height(3.dp).background(if (i <= at) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
                    }
                }
            }
            when (step) {
                GuideStep.WELCOME -> Welcome()
                GuideStep.PHONE -> {
                    Text("Android lets only you change these. Tap a button, switch it on, and come back here.")
                    BarPermission()
                    NotificationPermission()
                    ReadingPermission()
                }
                GuideStep.YOU -> You(model, settings)
                GuideStep.SKILLS -> Skills(model, settings)
                GuideStep.WISHES -> Wishes(model, settings)
                GuideStep.GMAIL -> {
                    Text("Your job alerts arrive in Gmail. JobPilot reads them there, on this phone, and changes nothing.")
                    GmailSection(model, settings)
                }
                GuideStep.PORTALS -> {
                    PortalPicker(model)
                    AlertHelp()
                }
                GuideStep.READY -> Ready(settings, missingForHunt(model), bar)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    step == GuideStep.READY -> PrimaryButton(if (connected) "Start my first hunt" else "Go to the app", { if (connected) model.checkNow(); close() }, Modifier.fillMaxWidth())
                    step == GuideStep.WELCOME -> PrimaryButton("Let's start", { go(at + 1) }, Modifier.fillMaxWidth())
                    else -> PrimaryButton(if (done) "Next" else "Do this later", { go(at + 1) }, Modifier.fillMaxWidth())
                }
                if (at > 0) QuietButton("Back", { go(at - 1) })
            }
        }
    }
}

@Composable
private fun Welcome() = Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
    Icon(painterResource(R.drawable.ic_plane), contentDescription = null, Modifier.size(120.dp), tint = Color.Unspecified)
    Text("Your pilot from the job alert to the application.", style = MaterialTheme.typography.headlineSmall)
    Part(rememberVectorPainter(Icons.Filled.Search), "Hunt", "Job portals email you new jobs. JobPilot collects them from your Gmail.")
    Part(rememberVectorPainter(Icons.AutoMirrored.Filled.List), "Choose", "You see which jobs ask for your skills, and tick the ones you want.")
    Part(painterResource(R.drawable.ic_notification), "Fly", "JobPilot takes you to each job. You apply, tap Done, and the next one opens.")
    Note("JobPilot never applies for you. It has no server: everything stays on this phone.")
}

@Composable
private fun Part(picture: Painter, title: String, text: String) = Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(picture, contentDescription = null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(text)
    }
}

@Composable
private fun You(model: MainViewModel, settings: Settings) {
    var name by rememberSaveable { mutableStateOf(settings.name) }
    Section("Your name", "Only to greet you. It stays on this phone.") {
        Field(name, { name = it; model.update { s -> s.copy(name = it.trim()) } }, "First name")
    }
    Section("Your line of work", "JobPilot suggests skills and job titles for it. You can add any others.") {
        Choices<Profession?>(Profession.entries.map { it to it.label }, Profession.of(settings.field)) { pick -> model.update { it.copy(field = pick?.name.orEmpty()) } }
    }
    Section("Your experience", "JobPilot tells you when a job asks for more.") {
        StepperRow("Years of work", settings.requirements.years, 0..40, { "$it yrs" }) { n -> model.updateRequirements { it.copy(years = n) } }
    }
}

/** Words to tap, without those in [taken]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Suggestions(words: List<String>, taken: List<String>, onPick: (String) -> Unit) {
    val left = words.filter { word -> taken.none { it.equals(word, true) } }
    if (left.isEmpty()) return
    Note("Tap to add:")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        left.forEach { word -> SecondaryButton(word, { onPick(word) }) }
    }
}

@Composable
private fun Skills(model: MainViewModel, settings: Settings) {
    val (support, main) = settings.requirements.skills.partition { it.support }.let { (a, b) -> a.map { it.name } to b.map { it.name } }
    Section("Your skills", "The most important step. A job that names one of them is a match, so add those you want to work with.") {
        ChipEditor(main, "Add a skill") { names ->
            val gone = main - names.toSet()
            model.addSkills(names - main.toSet(), support = false)
            if (gone.isNotEmpty()) model.updateRequirements { r -> r.copy(skills = r.skills.filterNot { it.name in gone }) }
        }
        Suggestions(Profession.of(settings.field)?.skills.orEmpty(), main + support) { model.addSkills(listOf(it), support = false) }
    }
    PasteList(model)
}

@Composable
private fun Wishes(model: MainViewModel, settings: Settings) {
    val req = settings.requirements
    var places by remember { mutableStateOf(false) }
    Section("Job titles", "A job with such a title is shown to you even when it names no skill.") {
        ChipEditor(req.titles, "Add a job title") { new -> model.updateRequirements { it.copy(titles = new) } }
        Suggestions(Profession.of(settings.field)?.titles.orEmpty(), req.titles) { title -> model.updateRequirements { it.copy(titles = it.titles + title) } }
    }
    Section("Not for you", "Jobs with these words in the title are marked red.") {
        ChipEditor(req.excludedWords, "Add a word") { new -> model.updateRequirements { it.copy(excludedWords = new) } }
        Suggestions(listOf("Intern", "Sales", "Night shift", "Unpaid", "Part time"), req.excludedWords) { word -> model.updateRequirements { it.copy(excludedWords = it.excludedWords + word) } }
    }
    Section("Places and age", if (settings.filter.on) "Now: ${settings.filter.describe()}" else "Now: anywhere, any time") {
        SecondaryButton("Choose places and dates", { places = true }, Modifier.fillMaxWidth())
    }
    if (places) FilterSheet(model) { places = false }
}

@Composable
private fun Ready(settings: Settings, missing: List<String>, bar: Boolean) {
    val todo = missing + listOfNotNull("the floating pilot".takeIf { !bar })
    val state = if (todo.isEmpty()) "Everything is set" else "Almost there"
    Text(if (settings.name.isBlank()) "$state." else "$state, ${settings.name}.", style = MaterialTheme.typography.headlineSmall)
    Column {
        FigureRow("Skills", "${settings.requirements.skills.size}")
        Rule()
        FigureRow("Job titles", "${settings.requirements.titles.size}")
        Rule()
        FigureRow("Portals", "${settings.connected.size}")
    }
    Text("Tap Hunt. Then tick the jobs you want on the Pilot tab, and JobPilot takes you to them one after the other.")
    if (todo.isNotEmpty()) Text("Still to do: ${todo.joinToString()}. You can come back to this from the three dots on the Hunt tab.", color = MaterialTheme.colorScheme.primary)
}
