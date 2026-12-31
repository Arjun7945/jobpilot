package com.jobpilot

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A main skill is enough for a job to match. A [support] skill is listed when a job names it, but is not enough alone. */
@Serializable
data class Skill(val name: String, val support: Boolean = false)

@Serializable
data class Requirements(
    val titles: List<String> = emptyList(),
    val skills: List<Skill> = emptyList(),
    val years: Int = 0,
    val stretchYears: Int = 1,
    val excludedWords: List<String> = emptyList(),
    val minSalaryLpa: Int = 0,
    val hiddenCompanies: List<String> = emptyList(),
)

/** One Gmail address to hunt in. [name] is the user's name as Gmail has it. The app password is kept apart, encrypted. */
@Serializable
data class MailAccount(val id: Int, val address: String, val name: String = "")

/** The account that the only Gmail address of versions up to 3.4 became. */
const val FIRST_ACCOUNT = 1

@Serializable
data class Settings(
    val accounts: List<MailAccount> = emptyList(),
    /** The account that hunts and lists are about. */
    val activeId: Int = 0,
    /** Ids are never used twice, so what was kept for a removed account cannot turn up under a new one. */
    val nextAccountId: Int = FIRST_ACCOUNT,
    val gmailFolder: String = "INBOX",
    /** How many days before today a hunt reads. Zero is today only. */
    val lookBackDays: Int = 3,
    val disabledSources: Set<Source> = emptySet(),
    val senders: Map<Source, List<String>> = Source.entries.associateWith { it.defaultSenders },
    val requirements: Requirements = Requirements(),
    val priorityOn: Boolean = false,
    /** Percentage of each site's alert emails to read while [priorityOn]. A missing site counts as 100. */
    val effort: Map<Source, Int> = emptyMap(),
    /** What the user typed in 3.1, which had asked for their name. */
    val name: String = "",
    /** Their line of work as a [Profession] name. */
    val field: String = "",
    /** Resumes and cover letters, see [files]. */
    val resumes: List<Resume> = emptyList(),
    /** True until a new user has finished or skipped the guided first start, which goes on at [guideStep]. */
    val guiding: Boolean = false,
    val guideStep: Int = 0,
    val filter: JobFilter = JobFilter(),
    /** The sites ticked on the Hunt page. Empty means all that are switched on. */
    val huntPick: Set<Source> = emptySet(),
    /** Which sites these settings know about, so that sites added later start switched off. See [knowNewSites]. */
    val sites: Int = 0,
    /** The site that the Jobs and Pilot pages are limited to, or null for all. */
    val jobsSite: Source? = null,
) {
    /** Hunts for jobs of the last [days] days and shows only those, since a new email also lists older jobs. */
    fun withDays(days: Int): Settings = copy(lookBackDays = days, filter = filter.copy(days = days))

    val account: MailAccount? get() = accounts.firstOrNull { it.id == activeId }

    val gmailAddress: String get() = account?.address.orEmpty()

    /** The user's full name, or "" when it is not known. */
    val fullName: String get() = account?.name.orEmpty().ifBlank { name }

    /** Adds an account and makes it the active one. An address that is there already keeps its id, and so its jobs. */
    fun withAccount(address: String, name: String): Settings {
        val known = accounts.firstOrNull { it.address.equals(address, ignoreCase = true) }
        return if (known != null) copy(accounts = accounts.map { if (it == known) it.copy(name = name.ifBlank { it.name }) else it }, activeId = known.id)
        else copy(accounts = accounts + MailAccount(nextAccountId, address, name), activeId = nextAccountId, nextAccountId = nextAccountId + 1)
    }

    /** Removes an account. If it was the active one, the first of the others takes over. */
    fun withoutAccount(id: Int): Settings {
        val left = accounts.filter { it.id != id }
        return copy(accounts = left, activeId = if (activeId == id) left.firstOrNull()?.id ?: 0 else activeId)
    }

    fun activate(id: Int): Settings = if (accounts.any { it.id == id }) copy(activeId = id) else this

    /** The cover letters, or the resumes. */
    fun files(letters: Boolean): List<Resume> = resumes.filter { it.letter == letters }

    val enabledSenders: Map<Source, List<String>>
        get() = senders.filterKeys { it !in disabledSources }.filterValues { it.isNotEmpty() }

    /** The sites a hunt can read. */
    val connected: List<Source> get() = Source.entries.filter { it in enabledSenders }

    /** The sites the next hunt reads: the ticked ones that are still switched on, or all. */
    val hunted: Set<Source> get() = connected.filter { it in huntPick }.ifEmpty { connected }.toSet()

    /** Ticks or unticks [site]. When nothing is left ticked, all are hunted again. */
    fun tick(site: Source, on: Boolean): Settings {
        val next = if (on) hunted + site else hunted - site
        return copy(huntPick = if (next.size == connected.size) emptySet() else next)
    }

    fun switch(site: Source, on: Boolean) = copy(
        disabledSources = if (on) disabledSources - site else disabledSources + site,
        senders = if (on && senders[site].isNullOrEmpty()) senders + (site to site.defaultSenders) else senders,
    )
}

/** Sites that came with version 3.1. */
private val SITES_2 = setOf(Source.FOUNDIT, Source.CUTSHORT, Source.INSTAHYRE, Source.CAREERS)

/** A site that JobPilot learned to read with an update is offered to the user, not read unasked. */
private fun Settings.knowNewSites(): Settings =
    if (sites >= 2) this else copy(sites = 2, disabledSources = disabledSources + SITES_2, senders = SITES_2.associateWith { it.defaultSenders } + senders)

fun firstSettings() = Settings(guiding = true).knowNewSites()

/** Reads saved settings. Up to 2.1 the date and the places were requirements; they become the filter. */
fun readSettings(text: String, json: Json): Settings {
    val root = json.parseToJsonElement(text).jsonObject
    val saved = root["requirements"]?.jsonObject.orEmpty()
    return json.decodeFromString<Settings>(text).let { if (isOldFilter(saved)) it.copy(filter = oldFilter(saved)) else it }.knowNewSites()
        .let { if (hasOldAccount(root)) it.withAccount(root.text("gmailAddress"), root.text("gmailName")) else it }
}

/** Up to 3.4 there was one address, and no list of accounts. */
private fun hasOldAccount(root: Map<String, JsonElement>) = "accounts" !in root && root.text("gmailAddress").isNotBlank()

private fun Map<String, JsonElement>.text(key: String) = this[key]?.jsonPrimitive?.contentOrNull.orEmpty()

private val OLD_FILTER = setOf("locations", "includeRemote", "postedWithinDays")

private fun isOldFilter(requirements: Map<String, JsonElement>) = requirements.keys.any { it in OLD_FILTER }

private fun oldFilter(requirements: Map<String, JsonElement>) = JobFilter(
    days = requirements["postedWithinDays"]?.jsonPrimitive?.intOrNull,
    places = requirements["locations"]?.jsonArray.orEmpty().flatMap { Places.picksFor(it.jsonPrimitive.content) }.toSet(),
    remote = requirements["includeRemote"]?.jsonPrimitive?.booleanOrNull ?: true,
)

/** True for settings that [readSettings] had to convert, so the result has to be saved at once. */
fun needsSaving(text: String, json: Json): Boolean {
    val root = json.parseToJsonElement(text).jsonObject
    return "sites" !in root || hasOldAccount(root) || isOldFilter(root["requirements"]?.jsonObject.orEmpty())
}

/** Outcome of the latest check, shown on the Home screen. */
@Serializable
data class LastCheck(
    val at: Long,
    val error: String? = null,
    val emailsRead: Int = 0,
    val unreadableEmails: Int = 0,
    val jobsAdded: Int = 0,
    val matches: Int = 0,
    val coverage: Map<Source, Coverage> = emptyMap(),
    /** The sites hunted, if not all. */
    val sites: Set<Source> = emptySet(),
    val found: Map<Source, Found> = emptyMap(),
) {
    /** What to say when the hunt brought no job. [coverage] also counts emails that were read before, so it tells whether there are any. */
    val nothingNew: String get() = when {
        emailsRead > 0 -> "No new jobs in $emailsRead new emails."
        coverage.values.any { it.total > 0 } -> "No new alert emails since the hunt before."
        else -> "This email has no alerts" + (if (sites.isEmpty()) "" else " from ${HuntProgress.names(sites)}") + " in the days you chose."
    }
}

/** New jobs from one site: how many match the user's skills ([ready]) and for how many the email does not show skills ([unclear]). */
@Serializable
data class Found(val new: Int, val ready: Int, val unclear: Int) {
    companion object {
        fun of(verdicts: List<Pair<Source, Verdict>>): Map<Source, Found> = verdicts.groupBy({ it.first }, { it.second }).mapValues { (_, v) ->
            Found(v.size, v.count { it.match == Match.YES }, v.count { it.match == Match.NOT_SHOWN })
        }
    }
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val box = SecretBox()

    private val _settings = MutableStateFlow(prefs.getString("settings", null)?.let { readSettings(it, json) } ?: firstSettings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    init {
        // What was converted from an older version is written down at once, so it is never converted again. The password and
        // the last hunt of the only account go to its new place in the same step.
        if (prefs.getString("settings", null)?.let { needsSaving(it, json) } != false || prefs.contains("password")) prefs.edit().apply {
            putString("settings", json.encodeToString(_settings.value))
            listOf("password" to passwordKey(FIRST_ACCOUNT), "lastCheck" to checkKey(FIRST_ACCOUNT)).forEach { (old, new) ->
                prefs.getString(old, null)?.let { putString(new, it).remove(old) }
            }
        }.apply()
    }

    private val _lastCheck = MutableStateFlow(read<LastCheck>(checkKey(_settings.value.activeId)))

    /** The last hunt in the active account. */
    val lastCheck: StateFlow<LastCheck?> = _lastCheck.asStateFlow()

    private val _round = MutableStateFlow(read<Round>("round"))

    /** The jobs the user is applying to now, or has just gone through. Null when there is no round. */
    val round: StateFlow<Round?> = _round.asStateFlow()

    private val _hasPassword = MutableStateFlow(prefs.contains(passwordKey(_settings.value.activeId)))

    /** Whether the active account can be read. */
    val hasPassword: StateFlow<Boolean> = _hasPassword.asStateFlow()

    init {
        // Up to 2.2 JobPilot filled in forms. The answers for that, such as phone number and salary, and the state of such a
        // run have no use any more, so they do not stay on the phone. Nor does the state of the page reading, which ended with 3.4.
        val old = listOf("answers", "run", "reading").filter(prefs::contains)
        if (old.isNotEmpty()) prefs.edit().apply { old.forEach(::remove) }.apply()
    }

    @Synchronized
    fun update(change: (Settings) -> Settings) = save(change(_settings.value))

    /** Writes [next], with what [also] adds in the same step, and shows the state of the account that is active now. */
    private fun save(next: Settings, also: SharedPreferences.Editor.() -> Unit = {}) {
        prefs.edit().putString("settings", json.encodeToString(next)).apply { also() }.apply()
        _settings.value = next
        _hasPassword.value = prefs.contains(passwordKey(next.activeId))
        _lastCheck.value = read(checkKey(next.activeId))
    }

    /** Forgets the last round, and the last hunt of the active account or of [all]. */
    @Synchronized
    fun startFresh(all: Boolean) {
        updateRound { null }
        val settings = _settings.value
        save(settings) { settings.accounts.filter { all || it.id == settings.activeId }.forEach { remove(checkKey(it.id)) } }
    }

    @Synchronized
    fun saveLastCheck(account: Int, check: LastCheck) {
        if (_settings.value.accounts.none { it.id == account }) return
        save(_settings.value) { putString(checkKey(account), json.encodeToString(check)) }
    }

    /** Saved on every step, so a round goes on where it was after a restart. */
    @Synchronized
    fun updateRound(change: (Round?) -> Round?) {
        val next = change(_round.value)
        save("round", next?.let { json.encodeToString(it) })
        _round.value = next
    }

    private fun save(key: String, text: String?) = prefs.edit().apply { if (text == null) remove(key) else putString(key, text) }.apply()

    /** Where the user put the floating pilot. */
    var floatPlace: Pair<Int, Int>?
        get() = if (prefs.contains("floatX")) prefs.getInt("floatX", 0) to prefs.getInt("floatY", 0) else null
        set(value) = prefs.edit().apply { if (value != null) putInt("floatX", value.first).putInt("floatY", value.second) }.apply()

    /** Keeps an account whose sign-in worked, and makes it the active one. */
    @Synchronized
    fun connect(address: String, password: String, name: String) {
        val next = _settings.value.withAccount(address, name)
        save(next) { putString(passwordKey(next.activeId), box.seal(password)) }
    }

    fun password(account: Int): String? = prefs.getString(passwordKey(account), null)?.let(box::open)

    @Synchronized
    fun removeAccount(id: Int) = save(_settings.value.withoutAccount(id)) { remove(passwordKey(id)).remove(checkKey(id)) }

    private fun passwordKey(account: Int) = "password:$account"

    private fun checkKey(account: Int) = "lastCheck:$account"

    private inline fun <reified T> read(key: String): T? =
        prefs.getString(key, null)?.let { json.decodeFromString<T>(it) }
}
