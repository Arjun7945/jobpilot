package com.jobpilot

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keeps JobPilot alive while the user is applying in another app. It floats over that app when the user allows it,
 * and always a notification with the same two buttons. It reads nothing from the screen.
 */
class RoundService : Service() {
    private val app get() = application as JobPilotApp
    private val scope = MainScope()
    private val window by lazy { FloatingWindow(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, { app.store.floatPlace }) { x, y -> app.store.floatPlace = x to y } }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            combine(app.store.round, app.inFront, app.barSmall) { round, inFront, small -> Triple(round, inFront, small) }.collect { (round, inFront, small) ->
                val job = round?.current
                if (job == null) {
                    window.hide()
                    stopSelf()
                    return@collect
                }
                getSystemService(android.app.NotificationManager::class.java).notify(ID, notification(round, job))
                // On JobPilot's own pages the same buttons are on the Pilot tab.
                if (!inFront && Rounds.mayShowBar(this@RoundService)) window.show(small) { FloatingPilot(app) } else window.hide()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val round = app.store.round.value
        val job = round?.current
        // Android wants the notification at once, even if the round has just ended.
        val note = if (round != null && job != null) notification(round, job) else NotificationCompat.Builder(this, JobPilotApp.ROUND).setSmallIcon(R.drawable.ic_notification).build()
        ServiceCompat.startForeground(this, ID, note, if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        if (job == null) stopSelf()
        // Android may bring the service back by itself only for an app that is allowed to show over others. Otherwise it
        // comes back when JobPilot is opened.
        return if (Rounds.mayShowBar(this)) START_STICKY else START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        window.settle()
    }

    override fun onDestroy() {
        window.hide()
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(round: Round, job: PickedJob): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).putExtra(MainActivity.OPEN_PILOT, true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, JobPilotApp.ROUND)
            .setSmallIcon(R.drawable.ic_notification).setColor(getColor(R.color.brand))
            .setContentTitle("Job ${round.number} of ${round.jobs.size}: ${job.title}")
            .setContentText("Apply, then tap Done. ${job.company}")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(0, if (round.isLast) "Done, finish" else "Done, next", answer(job, Answer.APPLIED))
            .addAction(0, "Skip", answer(job, Answer.SKIPPED))
            .build()
    }

    private fun answer(job: PickedJob, answer: Answer) = PendingIntent.getActivity(
        this, 1 + answer.ordinal, AnswerActivity.intent(this, job, answer), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val ID = 3


        fun start(context: Context) = ContextCompat.startForegroundService(context, Intent(context, RoundService::class.java))
    }
}

/** Takes the answer from the notification. Android lets only a page, not a service, open the next app from there. It shows nothing. */
class AnswerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val jobId = intent.getStringExtra(JOB)
        val answer = Answer.entries.firstOrNull { it.name == intent.getStringExtra(ANSWER) }
        if (jobId != null && answer != null) (application as JobPilotApp).rounds.answer(jobId, answer, this)
        finish()
    }

    companion object {
        private const val JOB = "job"
        private const val ANSWER = "answer"

        fun intent(context: Context, job: PickedJob, answer: Answer) = Intent(context, AnswerActivity::class.java)
            .putExtra(JOB, job.id).putExtra(ANSWER, answer.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
