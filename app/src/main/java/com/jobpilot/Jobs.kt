package com.jobpilot

/**
 * Job sites whose alert emails JobPilot can read. [linkHosts] is an allowlist: links to any other host are ignored. The names
 * are stored with every job, so they must never change.
 */
enum class Source(
    val label: String,
    val linkHosts: List<String>,
    val defaultSenders: List<String>,
    val appPackage: String? = null,
) {
    NAUKRI("Naukri", listOf("naukri.com"), listOf("naukrialerts@naukri.com"), "naukriApp.appModules.login"),
    INDEED("Indeed", listOf("indeed.com"), listOf("jobalert.indeed.com"), "com.indeed.android.jobsearch"),
    GLASSDOOR(
        "Glassdoor", listOf("glassdoor.com", "glassdoor.co.in"), listOf("noreply@glassdoor.com"), "com.glassdoor.app",
    ),
    LINKEDIN("LinkedIn", listOf("linkedin.com"), listOf("jobalerts-noreply@linkedin.com")),

    // foundit also sends reminders about the user's profile, from other addresses. Those hold no jobs.
    FOUNDIT("foundit", listOf("foundit.in"), listOf("jobmessenger@monsterindia.com", "opportunities@foundit.in"), "com.monsterindia.seeker.views"),
    CUTSHORT("Cutshort", listOf("cutshort.io"), listOf("notify@cutshort.io")),
    INSTAHYRE("Instahyre", listOf("instahyre.com"), listOf("noreply@instahyre.com")),

    /**
     * Career sites of single companies, such as Capgemini or Wipro, that run on SAP's recruiting system. All of them send their
     * alerts from the same domain in the same layout. The links go to each company's own site, so there is no fixed list.
     */
    CAREERS("Company careers", emptyList(), listOf("jobs2web.com"));

    /** Sites whose job pages JobPilot can read. LinkedIn must never be one: the user does not want to risk that profile. */
    val canRead: Boolean get() = this == INDEED || this == GLASSDOOR
}

/** How the job can be applied to, as far as the email says. */
enum class ApplyType(val label: String) { EASY("Easy apply"), WEBSITE("Website"), UNSURE("Not sure") }

/** [SKIPPED] is a job the user passed over in a round. [CHECK] is left from versions that applied by themselves: the site never confirmed it. */
enum class JobStatus { NEW, APPLIED, HIDDEN, CHECK, SKIPPED }

/** Years of experience asked for. [max] is null for "6+ years". */
data class Experience(val min: Int, val max: Int?) {
    override fun toString() = if (max == null) "$min+ yrs" else "$min–$max yrs"
}

data class ParsedJob(
    val source: Source,
    val key: String,
    val title: String,
    val company: String,
    val location: String,
    val url: String,
    val applyType: ApplyType,
    val postedAt: Long,
    val salary: String = "",
    val snippet: String = "",
    val experience: Experience? = null,
    /** The full text of the job's own page, once it was read. */
    val description: String = "",
) {
    /** The most that is known about the job. */
    val text: String get() = description.ifBlank { snippet }
}
