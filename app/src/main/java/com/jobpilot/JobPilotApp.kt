package com.jobpilot

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

/** Holds the app's few long-lived objects. */
class JobPilotApp : Application() {
    val store by lazy { SettingsStore(this) }
    val jobs by lazy { Room.databaseBuilder(this, JobDb::class.java, "jobpilot.db").addMigrations(JobDb.ADD_APPLICATIONS, JobDb.ADD_DESCRIPTIONS, JobDb.REOPEN_UNFIT).build().jobs() }
    val resumes by lazy { ResumeStore(this, store) }
    val collector by lazy { Collector(store, jobs) }
    val scheduler by lazy { Scheduler(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val rounds by lazy { Rounds(this, store, jobs, scope) }
    val readings by lazy { Readings(store, jobs, scope, ::notify) }

    /** True while one of JobPilot's own pages is on screen. */
    val inFront = MutableStateFlow(false)

    /** The user made the floating pilot small. It stays that way for the next job. */
    val barSmall = MutableStateFlow(false)

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL, "Job updates", NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(ROUND, "While you apply", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows the job you are at, with Done and Skip."
                },
            ),
        )
        getSystemService(NotificationManager::class.java).deleteNotificationChannel("questions")
    }

    /** Tapping the notification opens the Pilot page. */
    fun notify(title: String, text: String) {
        if (!mayNotify()) return
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java).putExtra(MainActivity.OPEN_PILOT, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        NotificationManagerCompat.from(this).notify(
            UPDATE_ID,
            NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notification).setColor(getColor(R.color.brand))
                .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open).setAutoCancel(true).build(),
        )
    }

    fun mayNotify() = NotificationManagerCompat.from(this).areNotificationsEnabled() && (
        Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )

    companion object {
        const val ROUND = "round"
        private const val CHANNEL = "jobs"
        private const val UPDATE_ID = 1
    }
}
