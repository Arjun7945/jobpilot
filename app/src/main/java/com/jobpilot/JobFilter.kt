package com.jobpilot

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.Serializable

/** What the user wants to see on the Jobs, Choose and Pilot pages. Null or empty means anything goes. */
@Serializable
data class JobFilter(
    val days: Int? = null,
    /** States and cities as [Places] names them. */
    val places: Set<String> = emptySet(),
    /** Remote jobs pass whatever the [places]. */
    val remote: Boolean = true,
    /** Also show jobs whose place is not clear, such as "India". */
    val unclear: Boolean = false,
) {
    val on: Boolean get() = days != null || places.isNotEmpty()

    /** For example "1 day, Kerala, remote too". */
    fun describe(): String = listOfNotNull(
        days?.let { n -> PERIODS.firstOrNull { it.first == n }?.second ?: "$n days" },
        places.takeIf { it.isNotEmpty() }?.let { all -> all.take(3).joinToString { it.substringBefore(", ") } + if (all.size > 3) " and ${all.size - 3} more" else "" },
        "remote too".takeIf { places.isNotEmpty() && remote },
    ).joinToString(", ")

    /** Counted in calendar days, because sites write "1 day ago": one day means today and yesterday. */
    private fun recent(job: JobEntity, today: LocalDate, zone: ZoneId): Boolean =
        days == null || !Instant.ofEpochMilli(job.postedAt).atZone(zone).toLocalDate().isBefore(today.minusDays(days.toLong()))

    private fun place(job: JobEntity): Boolean? = when {
        places.isEmpty() -> true
        remote && Places.isRemote(job.location) -> true
        Places.matches(job.location, places) -> true
        Places.isClear(job.location) || Places.isRemote(job.location) -> false
        else -> null
    }

    fun apply(items: List<JobItem>, today: LocalDate, zone: ZoneId): Filtered {
        val recent = items.filter { recent(it.job, today, zone) }
        val placed = recent.associateWith { place(it.job) }
        return Filtered(recent.filter { placed[it] == true || placed[it] == null && unclear }, noPlace = placed.values.count { it == null })
    }

    companion object {
        val PERIODS = listOf(1 to "1 day", 3 to "3 days", 7 to "1 week", 14 to "2 weeks", 30 to "1 month")
    }
}

/** [noPlace] jobs passed the date but do not say clearly where they are. */
data class Filtered(val items: List<JobItem>, val noPlace: Int)
