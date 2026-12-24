package com.jobpilot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun FiltersScreen(model: MainViewModel, onBack: () -> Unit) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val req = settings.requirements
    val change = model::updateRequirements

    val (support, main) = remember(req.skills) { req.skills.partition { it.support }.let { (a, b) -> a.map { it.name } to b.map { it.name } } }
    val mainLines = chipLines(main)
    val supportLines = chipLines(support)
    fun remove(name: String) = change { r -> r.copy(skills = r.skills.filterNot { it.name == name }) }

    LongPage("My skills and preferences", onBack) {
        sectionHead("Main skills", "These decide. A job that names at least one of them matches, whatever its title. Tap a skill to move it to supporting.")
        items(mainLines, key = { "main ${it.first()}" }, contentType = { "chips" }) { ChipLine(it, model::switchSkill, ::remove) }
        item(key = "add main") { AddWord(main, "Add a main skill") { model.addSkills(it, support = false) } }
        sectionHead("Supporting skills", "Shown when a job names them, but not enough for a match alone. Good for general skills such as Git. Tap a skill to move it to main.")
        items(supportLines, key = { "support ${it.first()}" }, contentType = { "chips" }) { ChipLine(it, model::switchSkill, ::remove) }
        item(key = "add support") { AddWord(support, "Add a supporting skill") { model.addSkills(it, support = true) } }
        item(key = "paste") { Part { PasteList(model) } }
        item(key = "preferences") { Part { Preferences(req, change) } }
    }
}

/** An item of the page with the usual space above it. */
@Composable
private fun Part(content: @Composable () -> Unit) = Column(Modifier.padding(top = 28.dp)) { content() }

@Composable
private fun Preferences(req: Requirements, change: ((Requirements) -> Requirements) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(28.dp)) {
    Section("Never show as a match", "Jobs with these words in the title, or from these companies, are left out.") {
        Text("Words in the title")
        ChipEditor(req.excludedWords, "Add a word, such as Sales") { new -> change { it.copy(excludedWords = new) } }
        Text("Companies")
        // "Acme, Inc." is one company, and "Inc." alone would hide far too many.
        ChipEditor(req.hiddenCompanies, "Add a company", split = false) { new -> change { it.copy(hiddenCompanies = new) } }
    }
    Text("Experience and salary hide nothing. JobPilot adds a note to a job outside these, and you decide. Date and place are in the Filter on the Jobs tab.", style = MaterialTheme.typography.titleSmall)
    Section("Experience") {
        StepperRow("My experience", req.years, 0..30, { "$it yrs" }) { n -> change { it.copy(years = n) } }
        StepperRow("Fine with jobs asking for up to", req.stretchYears, 0..5, { "+$it yrs" }) { n ->
            change { it.copy(stretchYears = n) }
        }
    }
    Section("Minimum salary") {
        StepperRow("Lakhs per year", req.minSalaryLpa, 0..60, { if (it == 0) "Any" else "₹$it L" }) { n ->
            change { it.copy(minSalaryLpa = n) }
        }
    }
    Section("Job titles you look for", "A job with such a title is shown to you even when it names none of your skills. It is not a match by itself.") {
        ChipEditor(req.titles, "Add a job title") { new -> change { it.copy(titles = new) } }
    }
}

/** For a list copied from a resume. The user sees what was understood before anything is added. */
@Composable
fun PasteList(model: MainViewModel) {
    var open by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var support by rememberSaveable { mutableStateOf(false) }
    val found = remember(text) { SkillList.parse(text) }
    if (!open) {
        SecondaryButton("Paste a list of skills", { open = true }, Modifier.fillMaxWidth())
        return
    }
    Section("Paste a list of skills", "Separate them by commas or lines.") {
        Field(text, { text = it }, "Your list", singleLine = false, correct = false)
        Choices(listOf(false to "Main", true to "Supporting"), support) { support = it }
        if (found.isNotEmpty()) Note("Found ${found.size}: ${found.joinToString()}")
        ButtonRow {
            SecondaryButton("Cancel", { open = false; text = "" }, Modifier.weight(1f))
            PrimaryButton(
                if (found.size == 1) "Add 1 skill" else "Add ${found.size} skills",
                { model.addSkills(found, support); open = false; text = "" }, Modifier.weight(1f), enabled = found.isNotEmpty(),
            )
        }
    }
}
