package com.jobpilot

enum class HuntStage { CONNECTING, LOOKING, READING }

/** A job just taken from an email. */
data class Catch(val id: String, val title: String, val company: String, val match: Match)

/** What a hunt is doing at this moment, for the Hunt page. Nothing here is estimated. */
data class HuntProgress(
    /** The sites being hunted, if not all. */
    val sites: Set<Source> = emptySet(),
    val stage: HuntStage = HuntStage.CONNECTING,
    /** The site of the email read last. */
    val reading: Source? = null,
    val read: Int = 0,
    val total: Int = 0,
    val found: Int = 0,
    val matches: Int = 0,
    /** The newest jobs, latest first. */
    val latest: List<Catch> = emptyList(),
) {
    fun connected() = copy(stage = HuntStage.LOOKING)

    fun reading(emails: Int) = copy(stage = HuntStage.READING, total = emails)

    /** One more email was read, and [jobs] in it were new. */
    fun email(source: Source, jobs: List<Catch>) = copy(
        reading = source, read = read + 1, found = found + jobs.size, matches = matches + jobs.count { it.match == Match.YES },
        latest = (jobs.asReversed() + latest).take(KEEP),
    )

    companion object {
        private const val KEEP = 30

        /** " Naukri and Indeed", or nothing when all are hunted. */
        fun names(sites: Set<Source>) = sites.sorted().map { it.label }.let { if (it.isEmpty()) "" else if (it.size == 1) it[0] else it.dropLast(1).joinToString() + " and " + it.last() }
    }
}
