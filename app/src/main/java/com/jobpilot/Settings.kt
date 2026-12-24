package com.jobpilot

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.booleanOrNull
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
) {
    companion object {
        /** Versions up to 1.0 had these built in and did not save them, so an update has to write them down. */
        val BUILT_IN_1_0 = Requirements(
            titles = listOf(
                "Java Developer", "Java Full Stack Developer", "Full Stack Developer", "Backend Developer",
                "Spring Boot Developer", "Software Engineer", "Flutter Developer",
            ),
            skills = listOf(
                "Java", "Spring Boot", "Microservices", "Flutter", "REST API", "PostgreSQL", "MySQL", "Docker", "Kubernetes",
            ).map { Skill(it) },
            years = 3, excludedWords = listOf("PHP", ".NET", "Sales", "Intern"),
        )
    }
}

@Serializable
data class Settings(
    val gmailAddress: String = "",
    val gmailFolder: String = "INBOX",
    val lookBackDays: Int = 3,
    val disabledSources: Set<Source> = emptySet(),
    val senders: Map<Source, List<String>> = Source.entries.associateWith { it.defaultSenders },
    val requirements: Requirements = Requirements(),
    /** False only for settings saved by 1.0 or older, whose [requirements] still relied on the built-in lists. */
    val ownLists: Boolean = false,
    val priorityOn: Boolean = false,
    /** Percentage of each site's alert emails to read while [priorityOn]. A missing site counts as 100. */
    val effort: Map<Source, Int> = emptyMap(),
    /** The user's name as Gmail has it. [name] is what they typed in 3.1, which had asked for it. */
    val gmailName: String = "",
    val name: String = "",
    /** Their line of work as a [Profession] name. */
    val field: String = "",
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
    /** The user's full name, or "" when it is not known. */
    val fullName: String get() = gmailName.ifBlank { name }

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

fun firstSettings() = Settings(ownLists = true, guiding = true).knowNewSites()

/**
 * Reads saved settings. Whatever 1.0 left out because it equalled its built-in lists is filled in from them, once. Up to 2.1
 * the date and the places were requirements; they become the filter.
 */
fun readSettings(text: String, json: Json): Settings {
    val saved = json.parseToJsonElement(text).jsonObject["requirements"]?.jsonObject.orEmpty()
    val settings = json.decodeFromString<Settings>(text).let { if (isOldFilter(saved)) it.copy(filter = oldFilter(saved)) else it }.knowNewSites()
    if (settings.ownLists) return settings
    val (req, old) = settings.requirements to Requirements.BUILT_IN_1_0
    return settings.copy(
        ownLists = true,
        requirements = req.copy(
            titles = if ("titles" in saved) req.titles else old.titles,
            skills = if ("skills" in saved) req.skills else old.skills,
            years = if ("years" in saved) req.years else old.years,
            excludedWords = if ("excludedWords" in saved) req.excludedWords else old.excludedWords,
        ),
    )
}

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
    return "ownLists" !in root || "sites" !in root || isOldFilter(root["requirements"]?.jsonObject.orEmpty())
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
)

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
        // What was converted from an older version is written down at once, so it is never converted again.
        if (prefs.getString("settings", null)?.let { needsSaving(it, json) } != false) {
            prefs.edit().putString("settings", json.encodeToString(_settings.value)).apply()
        }
    }

    private val _lastCheck = MutableStateFlow(read<LastCheck>("lastCheck"))
    val lastCheck: StateFlow<LastCheck?> = _lastCheck.asStateFlow()

    private val _round = MutableStateFlow(read<Round>("round"))

    /** The jobs the user is applying to now, or has just gone through. Null when there is no round. */
    val round: StateFlow<Round?> = _round.asStateFlow()

    private val _reading = MutableStateFlow(read<Reading>("reading"))
    val reading: StateFlow<Reading?> = _reading.asStateFlow()

    private val _hasPassword = MutableStateFlow(prefs.contains("password"))
    val hasPassword: StateFlow<Boolean> = _hasPassword.asStateFlow()

    init {
        // Up to 2.2 JobPilot filled in forms. The answers for that, such as phone number and salary, and the state of such a
        // run have no use any more, so they do not stay on the phone.
        if (prefs.contains("answers") || prefs.contains("run")) prefs.edit().remove("answers").remove("run").apply()
    }

    @Synchronized
    fun update(change: (Settings) -> Settings) {
        val next = change(_settings.value)
        prefs.edit().putString("settings", json.encodeToString(next)).apply()
        _settings.value = next
    }

    /** Forgets the last round, the last reading and the last hunt. */
    @Synchronized
    fun startFresh() {
        updateRound { null }
        updateReading { null }
        prefs.edit().remove("lastCheck").apply()
        _lastCheck.value = null
    }

    fun saveLastCheck(check: LastCheck) {
        prefs.edit().putString("lastCheck", json.encodeToString(check)).apply()
        _lastCheck.value = check
    }

    /** Saved on every step, so a round goes on where it was after a restart. */
    @Synchronized
    fun updateRound(change: (Round?) -> Round?) {
        val next = change(_round.value)
        save("round", next?.let { json.encodeToString(it) })
        _round.value = next
    }

    @Synchronized
    fun updateReading(change: (Reading?) -> Reading?) {
        val next = change(_reading.value)
        save("reading", next?.let { json.encodeToString(it) })
        _reading.value = next
    }

    private fun save(key: String, text: String?) = prefs.edit().apply { if (text == null) remove(key) else putString(key, text) }.apply()

    /** Where the user put the floating pilot. */
    var floatPlace: Pair<Int, Int>?
        get() = if (prefs.contains("floatX")) prefs.getInt("floatX", 0) to prefs.getInt("floatY", 0) else null
        set(value) = prefs.edit().apply { if (value != null) putInt("floatX", value.first).putInt("floatY", value.second) }.apply()

    fun savePassword(password: String) {
        prefs.edit().putString("password", box.seal(password)).apply()
        _hasPassword.value = true
    }

    fun password(): String? = prefs.getString("password", null)?.let(box::open)

    fun forgetPassword() {
        prefs.edit().remove("password").apply()
        _hasPassword.value = false
    }

    private inline fun <reified T> read(key: String): T? =
        prefs.getString(key, null)?.let { json.decodeFromString<T>(it) }
}
