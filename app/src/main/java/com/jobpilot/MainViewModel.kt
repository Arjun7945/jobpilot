package com.jobpilot

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.ZoneId
import javax.mail.AuthenticationFailedException
import javax.mail.MessagingException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The two lists on the Jobs page. */
enum class JobList(val label: String) { ALL("All jobs"), MATCHES("My matches") }

/** What the lists show: the jobs that pass the filter, of [all] there are. */
data class Shown(val items: List<JobItem>, val noPlace: Int, val all: Int)

data class JobItem(val job: JobEntity, val verdict: Verdict)

sealed interface Finder {
    data object Idle : Finder
    data object Looking : Finder
    data class Done(val found: FoundAlerts) : Finder
    data class Failed(val message: String) : Finder
}

sealed interface GmailState {
    data object Idle : GmailState
    data object Checking : GmailState
    data class Failed(val message: String) : GmailState
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as JobPilotApp

    val settings = app.store.settings
    val lastCheck = app.store.lastCheck
    val hasPassword = app.store.hasPassword
    val checking = app.scheduler.checking.stateIn(viewModelScope, WHILE_VISIBLE, false)
    val waitingForNet = app.scheduler.waitingForNet.stateIn(viewModelScope, WHILE_VISIBLE, false)

    /** Verdicts are worked out here, not stored, so changing a skill re-sorts every job at once. Null while loading. */
    val jobs: StateFlow<List<JobItem>?> = combine(app.jobs.all(), settings.map { it.requirements }.distinctUntilChanged()) { all, req ->
        val now = System.currentTimeMillis()
        all.filter { it.status != JobStatus.HIDDEN }.map {
            JobItem(it, JobMatcher.check(it.toJob(), req, now))
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, WHILE_VISIBLE, null)

    /** The ids of the jobs that came to the active account. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val mine = settings.map { it.activeId }.distinctUntilChanged().flatMapLatest { app.jobs.idsIn(it) }.map { it.toSet() }

    /** The jobs of the active account that pass the user's filter. Every list and count on the Jobs, Choose and Pilot pages starts from these. */
    val shown: StateFlow<Shown?> = combine(jobs, mine, settings.map { it.filter }.distinctUntilChanged()) { all, mine, filter ->
        all?.filter { it.job.id in mine }?.let { list -> filter.apply(list, LocalDate.now(), ZoneId.systemDefault()).let { Shown(it.items, it.noPlace, list.size) } }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, WHILE_VISIBLE, null)

    val huntProgress = app.collector.progress

    val round = app.store.round
    val applications: StateFlow<List<JobApplication>?> = app.jobs.applications().stateIn(viewModelScope, WHILE_VISIBLE, null)

    /** The open jobs the user can choose from, best first. Null while loading. */
    val offered: StateFlow<List<JobItem>?> = combine(jobs, shown) { all, shown ->
        if (all == null || shown == null) null
        else {
            // Judged among all jobs, so one that was applied to elsewhere is noticed even when the filter or another account hides it.
            val pass = shown.items.map { it.job.id }.toSet()
            Picks.open(all).filter { it.job.id in pass }
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, WHILE_VISIBLE, null)

    /** The jobs ticked on the Pilot page. Nothing is ticked until the user does it. */
    val chosen = MutableStateFlow(emptySet<String>())

    fun choose(id: String, on: Boolean) = chosen.update { if (on) it + id else it - id }

    private val _gmail = MutableStateFlow<GmailState>(GmailState.Idle)
    val gmail = _gmail.asStateFlow()

    fun update(change: (Settings) -> Settings) = app.store.update(change)

    fun updateRequirements(change: (Requirements) -> Requirements) = update { it.copy(requirements = change(it.requirements)) }

    /** Adds [names], or changes the kind of those already there. */
    fun addSkills(names: List<String>, support: Boolean) = updateRequirements { it.copy(skills = it.skills.plusAll(names, support)) }

    /** A main skill becomes a supporting one, or the other way round. */
    fun switchSkill(name: String) = updateRequirements { r -> r.copy(skills = r.skills.map { if (it.name == name) it.copy(support = !it.support) else it }) }

    fun changeFilter(change: (JobFilter) -> JobFilter) = update { it.copy(filter = change(it.filter)) }

    /** Why the last file could not be added, and whether it was to be a cover letter. */
    val resumeProblem = MutableStateFlow<Pair<Boolean, String>?>(null)

    fun addResume(from: Uri, letter: Boolean) {
        viewModelScope.launch { resumeProblem.value = app.resumes.add(from, letter)?.let { letter to it } }
    }

    fun removeResume(id: String) {
        viewModelScope.launch { app.resumes.remove(id) }
    }

    fun resumeUri(id: String): Uri = app.resumes.uri(id)

    fun checkNow() = app.scheduler.checkNow()

    private val _finder = MutableStateFlow<Finder>(Finder.Idle)

    /** The search for portals that already email the user. */
    val finder = _finder.asStateFlow()

    fun findAlerts() {
        if (_finder.value == Finder.Looking) return
        _finder.value = Finder.Looking
        val account = settings.value.activeId
        viewModelScope.launch {
            val result = try {
                Finder.Done(app.collector.findAlerts())
            } catch (e: AuthenticationFailedException) {
                Finder.Failed("Gmail rejected the sign-in. Check the address and app password.")
            } catch (e: FolderMissing) {
                Finder.Failed(e.message.orEmpty())
            } catch (e: MessagingException) {
                Finder.Failed("Could not reach Gmail. Check the internet connection.")
            }
            if (settings.value.activeId == account) _finder.value = result
        }
    }

    fun cancelHunt() = app.scheduler.cancelWaiting()

    /** Clears the jobs found so far. [onDone] is told whether it was done: not during a round or a hunt. */
    fun startFresh(everything: Boolean, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val done = round.value?.over != false && app.collector.startFresh(everything)
            if (done) chosen.value = emptySet()
            onDone(done)
        }
    }

    /** Takes the user to the first of the ticked jobs among [choices]. */
    fun startRound(choices: List<JobItem>) {
        val next = Round.of(choices, chosen.value, System.currentTimeMillis()) ?: return
        chosen.value = emptySet()
        app.rounds.start(next)
    }

    /** [from] opens the next job. */
    fun answer(job: PickedJob, answer: Answer, from: Context) = app.rounds.answer(job.id, answer, from)

    fun correct(job: PickedJob, answer: Answer) = app.rounds.correct(job, answer)

    fun openAgain(from: Context) = app.rounds.openCurrent(from)

    fun stopRound() = app.rounds.stop()

    fun closeRound() = app.rounds.close()

    /** What the user says about a job on the Jobs and Activity pages. */
    fun setStatus(job: PickedJob, status: JobStatus) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            when (status) {
                JobStatus.APPLIED -> app.jobs.corrected(job, Answer.APPLIED, now)
                JobStatus.NEW -> app.jobs.reopened(job.id, now)
                else -> app.jobs.setStatus(job.id, status, now)
            }
        }
    }

    /** [onDone] is told whether the job was still there and skipped. */
    fun putBack(jobId: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch { onDone(app.jobs.putBack(jobId, System.currentTimeMillis()) > 0) }
    }

    /** The user looked up an application that an older version had left unsure, or takes back that they applied. */
    fun settle(entry: JobApplication, sent: Boolean) {
        viewModelScope.launch {
            app.jobs.setOutcome(entry.id, if (sent) Outcome.APPLIED else Outcome.SKIPPED)
            app.jobs.setStatus(entry.jobId, if (sent) JobStatus.APPLIED else JobStatus.NEW, System.currentTimeMillis())
        }
    }

    /** Signs in once before saving, so a typo shows up now and not hours later in the background. [onDone] is called when it worked. */
    fun connectGmail(address: String, appPassword: String, onDone: () -> Unit) {
        val password = appPassword.filterNot(Char::isWhitespace)
        _gmail.value = GmailState.Checking
        viewModelScope.launch {
            _gmail.value = try {
                val name = withContext(Dispatchers.IO) { GmailClient(address.trim(), password).signIn() }
                app.store.connect(address.trim(), password, name.orEmpty())
                switched()
                onDone()
                GmailState.Idle
            } catch (e: AuthenticationFailedException) {
                GmailState.Failed("Gmail rejected the sign-in. Use a 16-letter app password, not your normal password.")
            } catch (e: MessagingException) {
                GmailState.Failed("Could not reach Gmail. Check the internet connection and try again.")
            }
        }
    }

    /** Hunt, Jobs and Pilot are about this account from now on. Not during a hunt. */
    fun useAccount(id: Int) {
        if (checking.value || id == settings.value.activeId) return
        update { it.activate(id) }
        switched()
    }

    /** [onDone] is told whether it was done: not during a round or a hunt. */
    fun removeAccount(id: Int, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val done = round.value?.over != false && app.collector.removeAccount(id)
            if (done) switched()
            onDone(done)
        }
    }

    /** What was ticked, looked up or typed wrong belongs to the account before. */
    private fun switched() {
        chosen.value = emptySet()
        _finder.value = Finder.Idle
        _gmail.value = GmailState.Idle
    }

    private val askedForName = mutableSetOf<Int>()

    /** For those who connected Gmail before JobPilot showed their name. Tried once for each account while the app runs. */
    fun loadName() {
        val account = settings.value.account ?: return
        if (account.name.isNotEmpty() || !hasPassword.value || !askedForName.add(account.id)) return
        viewModelScope.launch {
            val name = try {
                withContext(Dispatchers.IO) { GmailClient(account.address, app.store.password(account.id).orEmpty()).signIn() }
            } catch (_: MessagingException) {
                null // The page shows the address instead, and a hunt tells the user when Gmail does not work.
            }
            if (name != null) update { now -> now.copy(accounts = now.accounts.map { if (it.id == account.id) it.copy(name = name) else it }) }
        }
    }

    private companion object {
        val WHILE_VISIBLE = SharingStarted.WhileSubscribed(5_000)
    }
}
