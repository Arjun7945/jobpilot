package com.jobpilot

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    /** The page an intent asks for. */
    private var asked by mutableStateOf<Screen?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) readIntent(intent)
        setContent { JobPilotTheme { MainScreen(asked, onOpened = { asked = null }) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        val app = application as JobPilotApp
        app.inFront.value = true
        // A round goes on after a restart of the phone or the app.
        if (app.store.round.value?.over == false) RoundService.start(this)
    }

    override fun onStop() {
        (application as JobPilotApp).inFront.value = false
        super.onStop()
    }

    private fun readIntent(intent: Intent) {
        asked = when {
            intent.getBooleanExtra(OPEN_PROFILE, false) -> Screen.PROFILE
            intent.getBooleanExtra(OPEN_PILOT, false) -> Screen.PILOT
            else -> null
        }
    }

    companion object {
        const val OPEN_PILOT = "openPilot"
        const val OPEN_PROFILE = "openProfile"
    }
}

/** Where the pages can lead to. */
class Links(val guide: () -> Unit, val jobs: (JobList) -> Unit, val about: () -> Unit, val hunt: () -> Unit, val pilot: () -> Unit, val skills: () -> Unit, val sites: () -> Unit)

/** The five tabs, then the pages that open on top of them. */
private enum class Screen(val label: String, val isTab: Boolean = false, val icon: ImageVector? = null) {
    HUNT("Hunt", true, Icons.Filled.Search),
    JOBS("Jobs", true, Icons.AutoMirrored.Filled.List),
    PILOT("Pilot", true),
    ACTIVITY("Activity", true, Icons.Filled.CheckCircle),
    SETTINGS("Settings", true, Icons.Filled.Settings),
    GUIDE("How it works"),
    ABOUT("About JobPilot"),
    PROFILE("Profile"),
    SKILLS("My skills and preferences"),
    SITES("Gmail and job sites"),
    PERMISSIONS("Permissions"),
    FRESH("Start fresh"),
}

@Composable
private fun MainScreen(asked: Screen?, onOpened: () -> Unit, model: MainViewModel = viewModel()) {
    /** The open tab, then the pages opened on top of it, so Back always returns to where the user came from. */
    var path by rememberSaveable { mutableStateOf(listOf(if (model.settings.value.guiding) Screen.GUIDE else Screen.HUNT)) }
    var list by rememberSaveable { mutableStateOf(JobList.ALL) }
    val screen = path.last()
    fun open(to: Screen) {
        path = if (to.isTab) listOf(to) else path + to
    }
    fun back() {
        path = if (path.size > 1) path.dropLast(1) else listOf(Screen.HUNT)
    }
    LaunchedEffect(asked) {
        if (asked != null) {
            path = if (asked.isTab) listOf(asked) else listOf(Screen.SETTINGS, asked)
            onOpened()
        }
    }
    BackHandler(enabled = path != listOf(Screen.HUNT)) { back() }
    val links = Links(
        guide = { open(Screen.GUIDE) }, jobs = { list = it; open(Screen.JOBS) }, about = { open(Screen.ABOUT) }, hunt = { open(Screen.HUNT) },
        pilot = { open(Screen.PILOT) }, skills = { open(Screen.SKILLS) }, sites = { open(Screen.SITES) },
    )
    Scaffold(bottomBar = { if (screen != Screen.GUIDE) Tabs(model, path.first(), ::open) }) { insets ->
        Box(Modifier.padding(insets).consumeWindowInsets(insets).imePadding()) {
            when (screen) {
                Screen.HUNT -> HuntScreen(model, links)
                Screen.JOBS -> JobsScreen(model, list, onList = { list = it }, openFilters = { open(Screen.SKILLS) })
                Screen.PILOT -> PilotScreen(model, links)
                Screen.ACTIVITY -> ActivityScreen(model)
                Screen.SETTINGS -> SettingsScreen(
                    model,
                    SettingsLinks(
                        profile = { open(Screen.PROFILE) }, skills = { open(Screen.SKILLS) }, sites = { open(Screen.SITES) }, permissions = { open(Screen.PERMISSIONS) }, fresh = { open(Screen.FRESH) },
                    ),
                )
                Screen.GUIDE -> GuideScreen(model, onDone = { open(Screen.HUNT) })
                Screen.ABOUT -> AboutScreen(::back)
                Screen.PROFILE -> ProfileScreen(model, ::back, openSkills = { open(Screen.SKILLS) }, openSites = { open(Screen.SITES) })
                Screen.SKILLS -> FiltersScreen(model, ::back)
                Screen.SITES -> SitesScreen(model, ::back)
                Screen.PERMISSIONS -> PermissionsScreen(::back)
                Screen.FRESH -> FreshScreen(model, ::back)
            }
        }
    }
}

@Composable
private fun Tabs(model: MainViewModel, selected: Screen, onSelect: (Screen) -> Unit) = Column {
    val round by model.round.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    Rule()
    NavigationBar(containerColor = colors.surface) {
        Screen.entries.filter { it.isTab }.forEach {
            // Jobs of a round that are still to be done.
            val open = if (it == Screen.PILOT) round?.takeIf { r -> !r.over }?.let { r -> r.jobs.size - r.answers.size } ?: 0 else 0
            NavigationBarItem(
                selected = selected == it, onClick = { onSelect(it) },
                icon = {
                    BadgedBox({ if (open > 0) Badge(containerColor = colors.primary, contentColor = colors.onPrimary) { Text("$open") } }) {
                        Icon(it.icon?.let { icon -> rememberVectorPainter(icon) } ?: painterResource(R.drawable.ic_notification), contentDescription = null)
                    }
                },
                // Five names share the width, so they stop growing before they would be cut off.
                label = {
                    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1f))) {
                        Text(it.label, maxLines = 1)
                    }
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = colors.primary, selectedTextColor = colors.onSurface, indicatorColor = colors.surface,
                    unselectedIconColor = colors.onSurfaceVariant, unselectedTextColor = colors.onSurfaceVariant,
                ),
            )
        }
    }
}
