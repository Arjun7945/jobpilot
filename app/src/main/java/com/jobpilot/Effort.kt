package com.jobpilot

import kotlinx.serialization.Serializable

/** How many of a site's alert emails in the look-back period have been read. */
@Serializable
data class Coverage(val read: Int, val total: Int)

object Effort {
    /**
     * Picks which of [alerts] (newest first) to read. [effort] is the percentage of each site's alerts to read in
     * total, counting those already read; null means no priority. Sites with more effort come first.
     */
    fun <T> pick(alerts: List<T>, source: (T) -> Source, isSeen: (T) -> Boolean, effort: Map<Source, Int>?): List<T> {
        if (effort == null) return alerts.filterNot(isSeen)
        fun percent(site: Source) = (effort[site] ?: 100).coerceIn(0, 100)
        return alerts.groupBy(source).entries.sortedByDescending { percent(it.key) }.flatMap { (site, all) ->
            val target = (all.size * percent(site) + 99) / 100
            val (seen, unseen) = all.partition(isSeen)
            unseen.take((target - seen.size).coerceAtLeast(0))
        }
    }
}
