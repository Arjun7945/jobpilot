package com.jobpilot

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Says that a filter is on and what it leaves out, so an empty list is never a riddle. */
@Composable
fun FilterLine(model: MainViewModel, openFilter: () -> Unit, modifier: Modifier = Modifier) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val shown by model.shown.collectAsStateWithLifecycle()
    val filter = settings.filter
    Column(modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!filter.on) QuietButton("Filter by date or place", openFilter)
            else {
                QuietButton("Filter: ${filter.describe()}", openFilter, Modifier.weight(1f, fill = false))
                QuietButton("Clear", { model.changeFilter { JobFilter() } })
            }
        }
        shown?.let { now ->
            if (filter.on) Note("Shows ${now.items.size} of ${now.all} jobs.")
            if (now.noPlace > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Note(if (filter.unclear) "${now.noPlace} of them have no clear place." else "${now.noPlace} more have no clear place.", Modifier.weight(1f, fill = false))
                QuietButton(if (filter.unclear) "Hide them" else "Show them", { model.changeFilter { it.copy(unclear = !it.unclear) } })
            }
        }
    }
}

/** Posted within and places. Every tap works at once, so the button can say how many jobs are left. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FilterSheet(model: MainViewModel, onClose: () -> Unit) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val shown by model.shown.collectAsStateWithLifecycle()
    val filter = settings.filter
    var search by rememberSaveable { mutableStateOf("") }
    var openState by rememberSaveable { mutableStateOf<String?>(null) }
    val rows = remember(search, openState) { rows(search.trim(), openState) }
    fun pick(place: String, on: Boolean) = model.changeFilter { it.copy(places = if (on) it.places + place else it.places - place) }

    ModalBottomSheet(
        onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = MaterialTheme.shapes.large, dragHandle = null,
    ) {
        Column(Modifier.fillMaxHeight(0.92f)) {
            LazyColumn(Modifier.weight(1f).padding(horizontal = 20.dp)) {
                item {
                    Column(Modifier.padding(top = 24.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("Filter", style = MaterialTheme.typography.titleLarge)
                        Text("Posted within", style = MaterialTheme.typography.titleSmall)
                        Choices(listOf<Pair<Int?, String>>(null to "Any time") + JobFilter.PERIODS, filter.days) { days -> model.changeFilter { it.copy(days = days) } }
                        if (filter.days == 0) Note("Today starts at midnight. Where an email does not say how old a job is, the day it came counts.")
                        if (filter.days == 1) Note("1 day means today and yesterday.")
                        Text("Places", style = MaterialTheme.typography.titleSmall)
                        if (filter.places.isEmpty()) Note("Anywhere. Pick a state for all of its cities, or single cities.")
                        else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            filter.places.sorted().forEach { place ->
                                SecondaryButton("${place.substringBefore(", ")}  ×", { pick(place, false) })
                            }
                        }
                        SwitchRow("Remote jobs too", filter.remote, enabled = filter.places.isNotEmpty()) { on -> model.changeFilter { it.copy(remote = on) } }
                        Field(
                            search, { search = it }, "Search a state or city",
                            trailing = if (search.isEmpty()) null else { { Icon(Icons.Filled.Close, "Clear the search", Modifier.clickable { search = "" }) } },
                        )
                    }
                }
                if (rows.isEmpty()) item { Note("No state or city with that name in the list.", Modifier.padding(vertical = 12.dp)) }
                items(rows, key = { it.place }) { row ->
                    val within = row.state != null && row.state in filter.places
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.weight(1f).heightIn(min = 48.dp)
                                .toggleable(row.place in filter.places || within, enabled = !within, role = Role.Checkbox) { pick(row.place, it) }
                                .padding(start = if (row.state != null && search.isBlank()) 28.dp else 0.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(row.place in filter.places || within, onCheckedChange = null, Modifier.padding(end = 14.dp), enabled = !within)
                            Text(if (search.isBlank()) row.place.substringBefore(", ") else row.place)
                        }
                        if (row.state == null && search.isBlank() && Places.states[row.place].orEmpty().isNotEmpty()) {
                            val open = openState == row.place
                            Icon(
                                if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, if (open) "Hide the cities of ${row.place}" else "Show the cities of ${row.place}",
                                Modifier.clickable { openState = if (open) null else row.place }.padding(12.dp).size(24.dp),
                            )
                        }
                    }
                }
            }
            Rule()
            ButtonRowPadded {
                SecondaryButton("Clear filter", { model.changeFilter { JobFilter() } }, Modifier.weight(1f), enabled = filter.on)
                PrimaryButton(shown?.takeIf { it.all > 0 }?.let { if (it.items.size == 1) "Show 1 job" else "Show ${it.items.size} jobs" } ?: "Done", onClose, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ButtonRowPadded(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)

/** [state] is null for a state itself. */
private data class PlaceRow(val place: String, val state: String?)

private fun rows(search: String, open: String?): List<PlaceRow> =
    if (search.isBlank()) Places.states.flatMap { (state, cities) ->
        listOf(PlaceRow(state, null)) + if (state == open) cities.map { PlaceRow("$it, $state", state) } else emptyList()
    } else {
        // An older spelling such as Cochin finds Kochi.
        val picks = Places.picksFor(search)
        Places.states.flatMap { (state, cities) ->
            listOf(PlaceRow(state, null)).filter { state.contains(search, true) || state in picks } +
                cities.map { PlaceRow("$it, $state", state) }.filter { it.place.substringBefore(", ").contains(search, true) || it.place in picks }
        }
    }
