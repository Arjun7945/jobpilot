package com.jobpilot

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }

    FormPage("About JobPilot", onBack) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Image(
                painterResource(R.drawable.ic_notification), contentDescription = null, Modifier.size(56.dp),
                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
            )
            Text("JobPilot finds jobs that suit you and takes you through them, one by one.", style = MaterialTheme.typography.titleMedium)
        }
        Section("What it does") {
            Text("Hunt reads the job alert emails from Naukri, Indeed, Glassdoor and LinkedIn, for all of them or one, and lists the jobs under Jobs.")
            Text("It shows which jobs name one of your skills, and notes what else to know, such as the experience they ask for.")
            Text("You tick the jobs you want. JobPilot opens each one, you apply, and one tap brings you to the next.")
            Text("Activity keeps track of every job you applied to or skipped.")
        }
        Section("How it helps") {
            Text("All your job alerts are in one place, the jobs that ask for your skills come first, and you never have to look for a link or remember where you applied.")
        }
        Section("What it never does") {
            Text("It never applies for you. You fill in and send every application yourself.")
            Text("It never reads LinkedIn, Naukri or your browser. It only opens the links.")
            Text("It has no server of its own. Your jobs and settings stay on this phone.")
        }
        Section("Developer") { Text("Arjun PS") }
        Section("Version") { Text(version, style = Figures.small) }
    }
}
