package com.jobpilot

import java.util.concurrent.TimeUnit

/** Reads experience, salary and age out of the short free text found in alert emails. */
object JobText {
    private const val YEARS = """(?:years?|yrs?)\b"""
    private val range = Regex("""(\d{1,2})\s*\+?\s*(?:-|–|—|to)\s*(\d{1,2})\s*\+?\s*$YEARS""", RegexOption.IGNORE_CASE)
    private val atLeast = Regex("""(\d{1,2})\s*\+?\s*$YEARS""", RegexOption.IGNORE_CASE)
    private val shortPay = Regex("""\b(hour|hr|day|week|class)\b""", RegexOption.IGNORE_CASE)
    private val age = Regex("""^(\d+)\+?\s*(h|d|hours?|days?)(?:\s+ago)?$""", RegexOption.IGNORE_CASE)
    private val amount = Regex("""₹\s*([\d,]+(?:\.\d+)?)\s*(L|K|Cr)?""", RegexOption.IGNORE_CASE)

    /** "4.5-7 yrs" asks for no more than "4-7 yrs" does, as far as JobPilot is concerned. */
    private val halfYears = Regex("""\b(\d{1,2})\.\d(?=\s*(?:\+|-|–|—|to\b|years?\b|yrs?\b))""", RegexOption.IGNORE_CASE)

    fun experience(raw: String): Experience? {
        val text = halfYears.replace(raw, "$1")
        range.find(text)?.let { m ->
            val (a, b) = m.destructured
            if (a.toInt() <= b.toInt()) return Experience(a.toInt(), b.toInt())
        }
        // Above 20 it is almost always about the company ("25 years in business").
        return atLeast.find(text)?.groupValues?.get(1)?.toInt()?.takeIf { it in 1..20 }?.let { Experience(it, null) }
    }

    /** Every amount of experience that [text] asks for. */
    fun experiences(raw: String): List<Experience> {
        val text = halfYears.replace(raw, "$1")
        val ranges = range.findAll(text).map { it.groupValues }.filter { it[1].toInt() <= it[2].toInt() }.map { Experience(it[1].toInt(), it[2].toInt()) }
        val rest = atLeast.findAll(range.replace(text, " ")).map { it.groupValues[1].toInt() }.filter { it in 1..20 }.map { Experience(it, null) }
        return (ranges + rest).toList()
    }

    /** "Just posted", "2 days ago", "4d" → epoch millis; null when [line] is not an age. */
    fun postedAt(line: String, receivedAt: Long): Long? {
        val s = line.trim()
        if (s.equals("just posted", true) || s.equals("today", true)) return receivedAt
        val (n, unit) = age.find(s)?.destructured ?: return null
        val step = if (unit.startsWith("h", true)) TimeUnit.HOURS else TimeUnit.DAYS
        return receivedAt - step.toMillis(n.toLong())
    }

    /** Highest yearly salary in lakhs, or null when absent or only a site's own estimate. */
    fun maxSalaryLpa(salary: String): Double? {
        if (salary.contains("Glassdoor Est", true)) return null
        // Pay by the hour, day or week says little about a year.
        if (shortPay.containsMatchIn(salary)) return null
        val amounts = amount.findAll(salary).toList()
        val top = amounts.mapNotNull { m ->
            m.groupValues[1].replace(",", "").toDoubleOrNull()?.times(
                when (m.groupValues[2].uppercase()) {
                    "L" -> 100_000
                    "K" -> 1_000
                    "CR" -> 10_000_000
                    else -> 1
                },
            )
        }.maxOrNull() ?: return null
        // Glassdoor leaves the period out for monthly pay ("₹30K - ₹60K").
        val monthly = salary.contains("month", true) || amounts.all { it.groupValues[2].equals("K", true) }
        return (if (monthly) top * 12 else top) / 100_000
    }
}
