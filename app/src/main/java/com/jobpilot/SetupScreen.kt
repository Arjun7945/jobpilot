package com.jobpilot

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.net.Uri
import android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS
import android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
import android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION
import android.provider.Settings.EXTRA_APP_PACKAGE
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Reads again each time the user comes back, for things that are switched on outside JobPilot. */
@Composable
private fun rememberOnResume(read: (Context) -> Boolean): Boolean {
    val context = LocalContext.current
    var value by remember { mutableStateOf(read(context)) }
    LifecycleResumeEffect(Unit) {
        value = read(context)
        onPauseOrDispose { }
    }
    return value
}

@Composable
fun rememberServiceOn() = rememberOnResume(FillService::isOn)

/** Whether JobPilot may float over the job apps. */
@Composable
fun rememberMayShowBar() = rememberOnResume(Rounds::mayShowBar)

/** Whether Android shows its own JobPilot button on top of every app, all the time. */
@Composable
fun rememberShortcutOn() = rememberOnResume { context ->
    // Some phones may not let apps read this. Then there is just no warning.
    val targets = runCatching { android.provider.Settings.Secure.getString(context.contentResolver, "accessibility_button_targets") }.getOrNull()
    isShortcutFor(context.packageName, targets)
}

/** [targets] is Android's list of the services with a button on the screen, such as "a.b/a.b.Service:c.d/c.d.Other". */
fun isShortcutFor(packageName: String, targets: String?) = targets.orEmpty().split(':').any { it.substringBefore('/') == packageName }

@Composable
private fun rememberMayNotify() = rememberOnResume { (it.applicationContext as JobPilotApp).mayNotify() }

/** What a hunt cannot do without. */
@Composable
fun missingForHunt(model: MainViewModel): List<String> {
    val connected by model.hasPassword.collectAsStateWithLifecycle()
    val settings by model.settings.collectAsStateWithLifecycle()
    return listOfNotNull("Gmail".takeIf { !connected }, "your skills".takeIf { settings.requirements.skills.isEmpty() })
}

@Composable
private fun Permission(title: String, help: String, on: Boolean, button: String, onClick: () -> Unit) = Section(title, help) {
    Text(if (on) "On" else "Off", color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary)
    SecondaryButton(if (on) "Change" else button, onClick, Modifier.fillMaxWidth())
}

@Composable
fun BarPermission() {
    val context = LocalContext.current
    Permission(
        "Floating pilot", "Floats over the job app while you apply, with Done and Skip. Drag it wherever you like, or make it small. It reads nothing from that app. " + HOW_TO_ALLOW_BAR,
        rememberMayShowBar(), "Allow the pilot",
    ) { openBarPermission(context) }
}

@Composable
fun NotificationPermission() {
    val context = LocalContext.current
    val on = rememberMayNotify()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    Permission("Notifications", "Shows the job you are at, with Done and Skip, also when the floating pilot is off.", on, "Allow notifications") {
        if (!on && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        else openSystem(
            context, Intent(ACTION_APP_NOTIFICATION_SETTINGS).putExtra(EXTRA_APP_PACKAGE, context.packageName), "Open Notifications in the phone's Settings.",
        )
    }
}

@Composable
fun ReadingPermission() {
    val context = LocalContext.current
    fun open() = openSystem(context, Intent(ACTION_ACCESSIBILITY_SETTINGS), "Open Accessibility in the phone's Settings.")
    if (rememberShortcutOn()) Section("Remove the button from your screen", "Android shows a JobPilot button on top of every app, even when JobPilot is closed. You don't need it.") {
        Problem("Open Accessibility, tap JobPilot, and switch off JobPilot shortcut. If the button covers that switch, drag the button away first.")
        SecondaryButton("Open Accessibility to remove it", ::open, Modifier.fillMaxWidth())
    }
    Permission(
        "Read full details (optional)",
        "Lets JobPilot read job pages in the Indeed and Glassdoor apps, so all your matching skills show. It reads only when you tap Read full details, and it cannot apply. On that page, switch on only Use JobPilot. Leave JobPilot shortcut off: it puts a button on top of every app, all the time. " +
            "Android warns strongly about this switch, because it lets an app read the screen. On newer phones, Android may first ask you to allow restricted settings for JobPilot.",
        rememberServiceOn(), "Open Accessibility", ::open,
    )
}

const val HOW_TO_ALLOW_BAR = "In the list that opens, scroll to JobPilot, tap it, and switch on Allow display over other apps."

/** Opens the page where the user allows the floating pilot; JobPilot cannot do that itself. Android shows a list of all apps there. */
fun openBarPermission(context: Context) {
    openSystem(
        context, Intent(ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")), "Open Display over other apps in the phone's Settings.",
    )
    Toast.makeText(context, "Scroll to JobPilot, tap it, and switch it on.", Toast.LENGTH_LONG).show()
}

fun openSystem(context: Context, intent: Intent, otherwise: String) = try {
    context.startActivity(intent)
} catch (e: ActivityNotFoundException) {
    Toast.makeText(context, otherwise, Toast.LENGTH_LONG).show()
}
