package com.jobpilot

import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.concurrent.TimeUnit
import javax.mail.AuthenticationFailedException
import javax.mail.MessagingException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Result of a check. [retry] is true when trying again later could help, such as after a dropped connection. */
data class CheckResult(val check: LastCheck, val retry: Boolean = false)

/** One full check: read new alert emails, pull the jobs out, store them and count the matches. */
class Collector(private val store: SettingsStore, private val jobs: JobDao) {
    private val oneAtATime = Mutex()

    private val _progress = MutableStateFlow<HuntProgress?>(null)

    /** What the hunt is doing now, or null when none is going on. */
    val progress: StateFlow<HuntProgress?> = _progress.asStateFlow()

    /** Reads the sites ticked for the hunt, in the account that is active when it starts. */
    suspend fun run(): CheckResult = oneAtATime.withLock {
        val settings = store.settings.value
        _progress.value = HuntProgress(settings.huntPick)
        try {
            withContext(Dispatchers.IO) { collect(settings) }.also { store.saveLastCheck(settings.activeId, it.check) }
        } finally {
            _progress.value = null
        }
    }

    /** Clears what was found in the active account, or with [everything] all jobs of all accounts. Returns false, and changes nothing, while a check is going on. */
    suspend fun startFresh(everything: Boolean): Boolean = unlessHunting {
        if (everything) jobs.clearEverything() else jobs.clearFound(store.settings.value.activeId)
        store.startFresh(everything)
    }

    /** Forgets an account, its app password and its open jobs. Returns false, and changes nothing, while a check is going on. */
    suspend fun removeAccount(id: Int): Boolean = unlessHunting {
        store.removeAccount(id)
        jobs.removeAccount(id)
    }

    private suspend fun unlessHunting(action: suspend () -> Unit): Boolean {
        if (!oneAtATime.tryLock()) return false
        try {
            action()
        } finally {
            oneAtATime.unlock()
        }
        return true
    }

    /** Looks who sends job alerts to this mailbox. It reads only senders and subjects. */
    suspend fun findAlerts(): FoundAlerts = withContext(Dispatchers.IO) {
        val settings = store.settings.value
        val senders = settings.senders + Source.entries.filter { settings.senders[it].isNullOrEmpty() }.associateWith { it.defaultSenders }
        val since = Date(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(AlertFinder.DAYS))
        AlertFinder.sort(GmailClient(settings.gmailAddress, store.password(settings.activeId).orEmpty()).envelopes(settings.gmailFolder, since, senders.values.flatten()), senders)
    }

    private suspend fun collect(settings: Settings): CheckResult {
        val account = settings.activeId
        val sites = settings.hunted.takeIf { it.size < settings.connected.size }.orEmpty()
        val senders = settings.enabledSenders.filterKeys { it in settings.hunted }
        val now = System.currentTimeMillis()
        val password = runCatching { store.password(account) }.getOrNull()
        if (settings.gmailAddress.isBlank() || password == null) return failed(now, "Connect your Gmail in Settings first.")
        if (senders.isEmpty()) return failed(now, "No job site is switched on. See Settings, Gmail and job sites.")

        jobs.deleteOldJobs(now - TimeUnit.DAYS.toMillis(KEEP_DAYS))
        jobs.deleteOldSeen(now - TimeUnit.DAYS.toMillis(KEEP_DAYS))
        val seen = jobs.seenIds(account).toSet()
        var read = 0
        var unreadable = 0
        val added = mutableListOf<Pair<JobEntity, Verdict>>()
        val job = currentCoroutineContext().job
        val coverage = try {
            GmailClient(settings.gmailAddress, password).readAlerts(
                folderName = settings.gmailFolder,
                since = Date(JobFilter.startOf(settings.lookBackDays, LocalDate.now(), ZoneId.systemDefault())),
                senders = senders,
                isSeen = seen::contains,
                effort = settings.effort.takeIf { settings.priorityOn },
                onConnected = { _progress.update { it?.connected() } },
                onChosen = { emails -> _progress.update { it?.reading(emails) } },
            ) { email ->
                job.ensureActive() // Stops promptly when Android ends the work; saved emails are not read again.
                val found = AlertParser.parse(email.source, email.body, email.receivedAt)
                read++
                if (found.isEmpty()) unreadable++
                val new = runBlocking { jobs.saveEmail(SeenEmail(email.messageId, now, account), found.map { JobEntity.of(it, now) }) }
                    .map { it to JobMatcher.check(it.toJob(), settings.requirements, now) }
                added += new
                _progress.update { it?.email(email.source, new.map { (job, verdict) -> Catch(job.id, job.title, job.company, verdict.match) }) }
            }
        } catch (e: AuthenticationFailedException) {
            return failed(now, "Gmail rejected the sign-in. Check the address and app password in Settings.", sites)
        } catch (e: FolderMissing) {
            return failed(now, e.message.orEmpty(), sites)
        } catch (e: MessagingException) {
            return failed(now, "Could not reach Gmail. Check the internet connection.", sites, retry = true)
        }
        val verdicts = added.map { (job, verdict) -> job.source to verdict }
        return CheckResult(
            LastCheck(now, null, read, unreadable, added.size, verdicts.count { it.second.match == Match.YES }, coverage, sites, Found.of(verdicts)),
        )
    }

    private fun failed(at: Long, message: String, sites: Set<Source> = emptySet(), retry: Boolean = false) = CheckResult(LastCheck(at, message, sites = sites), retry)

    private companion object {
        const val KEEP_DAYS = 30L
    }
}
