package com.jobpilot

import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material3.LocalTextStyle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val colors @Composable get() = MaterialTheme.colorScheme
private val type @Composable get() = MaterialTheme.typography

/** A scrolling page under one title. [onBack] is given on pages that have no tab of their own. */
@Composable
fun FormPage(title: String, onBack: (() -> Unit)? = null, action: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 32.dp),
    verticalArrangement = Arrangement.spacedBy(28.dp),
) {
    if (action == null) PageTitle(title, onBack)
    else Row(verticalAlignment = Alignment.CenterVertically) {
        PageTitle(title, onBack, Modifier.weight(1f))
        action()
    }
    content()
}

/** Like [FormPage], but builds only what is on screen. For pages whose length grows with what the user adds. */
@Composable
fun LongPage(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) =
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 32.dp)) {
        item(key = "title") { PageTitle(title, onBack) }
        content()
    }

/** The top of a [Section] whose content follows as items of a [LongPage]. */
fun LazyListScope.sectionHead(title: String, help: String) = item(key = "head $title") {
    Column(Modifier.padding(top = 28.dp, bottom = 10.dp)) {
        Rule()
        Text(title, Modifier.padding(top = 14.dp, bottom = 10.dp).semantics { heading() }, style = type.titleMedium)
        Note(help)
    }
}

@Composable
fun PageTitle(title: String, onBack: (() -> Unit)? = null, modifier: Modifier = Modifier) = Column(modifier) {
    onBack?.let { QuietButton("Back", it, Modifier.padding(bottom = 8.dp), icon = Icons.AutoMirrored.Filled.ArrowBack) }
    Text(title, Modifier.semantics { heading() }, style = type.headlineMedium)
}

@Composable
fun Section(title: String, help: String? = null, content: @Composable ColumnScope.() -> Unit) = Column {
    Rule()
    Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, Modifier.semantics { heading() }, style = type.titleMedium)
        help?.let { Note(it) }
        content()
    }
}

@Composable
fun Rule() = HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)

@Composable
fun Note(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = type.bodySmall, color = colors.onSurfaceVariant)

/** Says whose jobs a list shows, for those who hunt in more than one account. */
@Composable
fun AccountLine(settings: Settings) {
    if (settings.accounts.size > 1) Note("Jobs from ${settings.gmailAddress}", Modifier.padding(bottom = 10.dp))
}

@Composable
fun Problem(text: String) = Text(text, style = type.bodySmall, color = colors.error)

// Buttons: one orange action on a screen, the rest outlined, and small filled ones for what matters less.

@Composable
fun PrimaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    Button(onClick, modifier.heightIn(min = 52.dp), enabled, MaterialTheme.shapes.small) { Text(label, textAlign = TextAlign.Center) }

@Composable
fun SecondaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) = OutlinedButton(
    onClick, modifier.heightIn(min = 52.dp), enabled, MaterialTheme.shapes.small,
    border = BorderStroke(1.dp, if (enabled) colors.outline else colors.outlineVariant),
    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
) { Text(label, textAlign = TextAlign.Center) }

/** The smallest button. Its fill sets it apart from the choices, which are outlined only. */
@Composable
fun QuietButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) = OutlinedButton(
    onClick, modifier.heightIn(min = 42.dp), enabled, MaterialTheme.shapes.small,
    border = BorderStroke(1.dp, if (enabled) colors.outline else colors.outlineVariant),
    colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.surfaceVariant, contentColor = colors.onSurface),
    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
) {
    icon?.let { Icon(it, contentDescription = null, Modifier.padding(end = 6.dp).size(18.dp)) }
    Text(label, style = type.labelLarge, textAlign = TextAlign.Center)
}

/** Small buttons next to each other, on as many lines as they need. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ButtonFlow(content: @Composable () -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }

/** A line with a name on the left and a figure on the right. */
@Composable
fun FigureRow(label: String, figure: String, modifier: Modifier = Modifier, muted: Boolean = false) = Row(
    modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val tint = if (muted) colors.onSurfaceVariant else colors.onSurface
    Text(label, Modifier.weight(1f).padding(end = 12.dp), color = tint)
    Text(figure, style = Figures.small, color = tint)
}

@Composable
fun SwitchRow(label: String, checked: Boolean, help: String? = null, enabled: Boolean = true, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled, Role.Switch, onChange),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 16.dp, top = 6.dp, bottom = 6.dp)) {
        Text(label, color = if (enabled) colors.onSurface else colors.onSurfaceVariant)
        help?.let { Note(it) }
    }
    val track by animateColorAsState(if (checked) colors.primary else colors.surface, label = "switch")
    Box(
        Modifier.size(width = 48.dp, height = 26.dp).background(track).border(1.dp, if (checked) colors.primary else colors.outline).padding(5.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Box(Modifier.size(16.dp).background(if (checked) colors.onPrimary else colors.onSurfaceVariant)) }
}

@Composable
fun StepperRow(label: String, value: Int, range: IntRange, show: (Int) -> String = { "$it" }, onChange: (Int) -> Unit) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 8.dp))
        IconButton({ onChange(value - 1) }, enabled = value > range.first) { Icon(Minus, "Less: $label") }
        Text(show(value), Modifier.widthIn(min = 64.dp), textAlign = TextAlign.Center, style = Figures.small)
        IconButton({ onChange(value + 1) }, enabled = value < range.last) { Icon(Icons.Filled.Add, "More: $label") }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PercentRow(label: String, value: Int, onChange: (Int) -> Unit) = Column {
    var draft by remember(value) { mutableIntStateOf(value) }
    StepperRow(label, draft, 0..100, { "$it%" }, onChange)
    Slider(
        draft.toFloat(), { draft = it.roundToInt() }, valueRange = 0f..100f,
        onValueChangeFinished = { onChange(draft) },
        thumb = { Box(Modifier.size(width = 10.dp, height = 24.dp).background(colors.primary)) },
        track = { state ->
            Row(Modifier.fillMaxWidth().height(2.dp)) {
                val part = state.value / 100f
                if (part > 0f) Box(Modifier.weight(part).height(2.dp).background(colors.primary))
                if (part < 1f) Box(Modifier.weight(1f - part).height(2.dp).background(colors.outline))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choices(options: List<Pair<T, String>>, selected: T, enabled: Boolean = true, onSelect: (T) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) -> Choice(label, value == selected, enabled) { onSelect(value) } }
    }

@Composable
fun Choice(label: String, selected: Boolean, enabled: Boolean = true, onSelect: () -> Unit) = Row(
    Modifier.heightIn(min = 48.dp)
        .background(if (selected) colors.surfaceVariant else colors.surface)
        .border(1.dp, if (selected) colors.primary else colors.outlineVariant)
        .selectable(selected, enabled, Role.RadioButton, onSelect)
        .padding(horizontal = 14.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    if (selected) Box(Modifier.size(8.dp).background(colors.primary))
    Text(label, style = type.labelLarge, color = if (enabled) colors.onSurface else colors.onSurfaceVariant)
}

/** Editable list of words. Tapping a word calls [onTap] if given; the cross always removes it. */
@OptIn(ExperimentalLayoutApi::class)
/** One of several that can be on at the same time. The tick shows the choice as well as the colour. */
@Composable
fun TickChip(label: String, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) = Row(
    Modifier.heightIn(min = 48.dp)
        .background(if (on) colors.surfaceVariant else colors.surface).border(1.dp, if (on) colors.primary else colors.outlineVariant)
        .toggleable(value = on, enabled = enabled, role = Role.Checkbox, onValueChange = onChange).padding(horizontal = 14.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    if (on) Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(18.dp), tint = if (enabled) colors.primary else colors.onSurfaceVariant)
    Text(label, style = type.labelLarge, color = if (enabled) colors.onSurface else colors.onSurfaceVariant)
}

@Composable
fun ChipEditor(
    values: List<String>,
    addLabel: String,
    onTap: ((String) -> Unit)? = null,
    split: Boolean = true,
    onChange: (List<String>) -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(CHIP_GAP), verticalArrangement = Arrangement.spacedBy(CHIP_GAP)) {
        values.forEach { value -> Chip(value, onTap?.let { { it(value) } }) { onChange(values - value) } }
    }
    AddWord(values, addLabel, split) { onChange(values + it) }
}

private val CHIP_GAP = 8.dp
private val CHIP_START = 12.dp
private val CHIP_CROSS = 44.dp

/** Tapping the word calls [onTap] if given; the cross always removes it. */
@Composable
private fun Chip(value: String, onTap: (() -> Unit)?, onRemove: () -> Unit) = Row(
    Modifier.background(colors.surface).border(1.dp, colors.outlineVariant), verticalAlignment = Alignment.CenterVertically,
) {
    // A long word is cut short, so that the cross always has room.
    Text(value, Modifier.weight(1f, fill = false).then(if (onTap != null) Modifier.clickable(role = Role.Button, onClick = onTap) else Modifier).padding(start = CHIP_START, top = 10.dp, bottom = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    Box(Modifier.size(CHIP_CROSS).clickable(role = Role.Button, onClick = onRemove), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.Close, "Remove $value", Modifier.size(18.dp), tint = colors.onSurfaceVariant)
    }
}

/** [values] in lines as wide as the page, so a [LongPage] can build them line by line. */
@Composable
fun chipLines(values: List<String>): List<List<String>> {
    val density = LocalDensity.current
    val style = LocalTextStyle.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val width = LocalConfiguration.current.screenWidthDp
    return remember(values, density, style, width) {
        with(density) {
            // One spare pixel for each chip, because every part of it is rounded.
            val sizes = values.map { measurer.measure(it, style, maxLines = 1).size.width + (CHIP_START + CHIP_CROSS).roundToPx() + 1 }
            packLines(sizes, (width.dp - 40.dp).roundToPx(), CHIP_GAP.roundToPx()).map { line -> line.map { values[it] } }
        }
    }
}

/** Puts parts of the given [sizes] into lines of at most [width], in order. A part wider than a line gets one of its own. */
fun packLines(sizes: List<Int>, width: Int, gap: Int): List<List<Int>> {
    val lines = mutableListOf<MutableList<Int>>()
    var used = 0
    sizes.forEachIndexed { i, size ->
        if (lines.isEmpty() || used + gap + size > width) {
            lines += mutableListOf(i)
            used = size
        } else {
            lines.last() += i
            used += gap + size
        }
    }
    return lines
}

@Composable
fun ChipLine(values: List<String>, onTap: (String) -> Unit, onRemove: (String) -> Unit) =
    Row(Modifier.padding(bottom = CHIP_GAP), horizontalArrangement = Arrangement.spacedBy(CHIP_GAP)) {
        values.forEach { value -> Chip(value, { onTap(value) }) { onRemove(value) } }
    }

/** What a user typed, as single words: commas and lines separate them. Leaves out what [taken] has already. */
fun splitWords(text: String, taken: List<String>): List<String> = text.split(',', ';', '\n').map { it.trim() }
    .filter { word -> word.isNotEmpty() && taken.none { it.equals(word, true) } }.distinctBy { it.lowercase() }

/** A box that adds to [values]. With [split], "Java, Spring" gives two. */
@Composable
fun AddWord(values: List<String>, addLabel: String, split: Boolean = true, onAdd: (List<String>) -> Unit) {
    var draft by rememberSaveable { mutableStateOf("") }
    fun add() {
        val words = if (split) splitWords(draft, values) else listOf(draft.trim()).filter { word -> word.isNotEmpty() && values.none { it.equals(word, true) } }
        if (words.isNotEmpty()) onAdd(words)
        draft = ""
    }
    Field(
        draft, { draft = it }, addLabel, ime = ImeAction.Done, onDone = { add() }, correct = false,
        trailing = { IconButton(onClick = ::add, enabled = draft.isNotBlank()) { Icon(Icons.Filled.Add, addLabel) } },
    )
}

@Composable
fun Field(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, keyboard: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true, ime: ImeAction = ImeAction.Default, onDone: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null,
    /** False for names such as OpenAPI, which the keyboard would "correct". */
    correct: Boolean = true,
) = OutlinedTextField(
    value, onChange, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = singleLine, trailingIcon = trailing,
    keyboardOptions = KeyboardOptions(autoCorrectEnabled = correct, keyboardType = keyboard, imeAction = ime),
    keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
    textStyle = if (keyboard == KeyboardType.Decimal || keyboard == KeyboardType.Number) Figures.small else type.bodyLarge,
)

/** Two or three buttons side by side, each as wide as the others. */
@Composable
fun ButtonRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)

private val Minus = androidx.compose.ui.graphics.vector.ImageVector.Builder("Minus", 24.dp, 24.dp, 24f, 24f).apply {
    addPath(
        androidx.compose.ui.graphics.vector.PathParser().parsePathString("M5,11 H19 V13 H5 Z").toNodes(),
        fill = androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Black),
    )
}.build()
