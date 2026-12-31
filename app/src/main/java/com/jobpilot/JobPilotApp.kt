package com.jobpilot

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.content.pm.PackageManager
import androidx.core.app.NotificationManagerCompat
import androidx.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

/** Holds the app's few long-lived objects. */
class JobPilotApp : Application() {
    val store by lazy { SettingsStore(this) }
    val jobs by lazy { Room.databaseBuilder(this, JobDb::class.java, "jobpilot.db").addMigrations(JobDb.ADD_APPLICATIONS, JobDb.ADD_DESCRIPTIONS, JobDb.REOPEN_UNFIT, JobDb.ADD_ACCOUNTS).build().jobs() }
    val resumes by lazy { ResumeStore(this, store) }
    val collector by lazy { Collector(store, jobs) }
    val scheduler by lazy { Scheduler(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val rounds by lazy { Rounds(this, store, jobs, scope) }

    /** True while one of JobPilot's own pages is on screen. */
    val inFront = MutableStateFlow(false)

    /** The user made the floating pilot small. It stays that way for the next job. */
    val barSmall = MutableStateFlow(false)

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel(ROUND, "While you apply", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows the job you are at, with Done and Skip."
                },
            ),
        )
        // Left from older versions.
        listOf("questions", "jobs").forEach { getSystemService(NotificationManager::class.java).deleteNotificationChannel(it) }
    }

    fun mayNotify() = NotificationManagerCompat.from(this).areNotificationsEnabled() && (
        Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )

    companion object {
        const val ROUND = "round"
    }
}
