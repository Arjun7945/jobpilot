package com.jobpilot

import java.time.ZoneId

/** One line about a job. [ok] is null when the email did not say. */
data class Reason(val ok: Boolean?, val text: String)

/** How a job relates to the user's skills. One skill is enough, whatever the title. */
enum class Match {
    YES,

    /** Nobody can tell yet: the email has no description, or the title is one the user looks for but no skill is named. */
    NOT_SHOWN,
    NO,

    /** The title has an excluded word, or the company is on the hidden list. */
    LEFT_OUT,
}

/** [wanted] is the job title of the user's that fits this job. [skills] are the user's skills that the email names. [reasons] never hide a job; the user reads them and decides. */
data class Verdict(val match: Match, val skills: List<String> = emptyList(), val reasons: List<Reason> = emptyList(), val leftOut: String? = null, val wanted: String? = null) {
    /** What the user should know before choosing this job, such as "Asks for 8+ yrs". */
    val notes: List<String> get() = reasons.filter { it.ok == false }.map { it.text }

    /** For example "Posted 2 days ago". */
    val posted: String get() = reasons.lastOrNull()?.text.orEmpty()
}

object JobMatcher {
    /** Fewer words than this are not a job description. */
    private const val MIN_WORDS = 60
    private val asksForYears = Regex("""exp|\+\s*(years?|yrs?)\b|\b(years?|yrs?)\s+(of|in|as|working|hands)\b""", RegexOption.IGNORE_CASE)
    private val aboutCompany = Regex("""\b(our|combined|founded|since|serving|in business|we have|we bring|company with)\b""", RegexOption.IGNORE_CASE)

    fun check(job: ParsedJob, req: Requirements, now: Long): Verdict {
        val named = named("${job.title}\n${job.text}", req)
        val wanted = req.titles.firstOrNull { TextMatch.titleFits(job.title, it) }
        val leftOut = excluded(job, req) ?: hidden(job, req)
        return Verdict(
            match = when {
                leftOut != null -> Match.LEFT_OUT
                named.any { !it.support } -> Match.YES
                job.text.isBlank() && req.skills.isNotEmpty() || wanted != null -> Match.NOT_SHOWN
                else -> Match.NO
            },
            skills = named.map { it.name },
            reasons = listOfNotNull(experience(job, req), salary(job, req), age(job, now)),
            leftOut = leftOut, wanted = wanted,
        )
    }

    /** The experience a job asks for: from its full page once that was read, otherwise from the email. */
    private fun asked(job: ParsedJob): Experience? =
        if (job.description.isBlank()) job.experience else asked(job.description.lines()).maxByOrNull { it.min } ?: job.experience

    private fun asked(lines: Collection<String>) =
        lines.filter { asksForYears.containsMatchIn(it) && !aboutCompany.containsMatchIn(it) }.flatMap(JobText::experiences)

    /** Whether [lines] are long enough to be a job description. */
    fun readable(lines: Collection<String>) = TextMatch.words(lines.joinToString(" ")).size >= MIN_WORDS

    /** Every skill of the user that [text] names, the main ones first. */
    private fun named(text: String, req: Requirements) = req.skills.filter { TextMatch.contains(text, it.name) }.sortedBy { it.support }

    private fun excluded(job: ParsedJob, req: Requirements): String? = req.excludedWords.firstOrNull { TextMatch.contains(job.title, it) }

    private fun hidden(job: ParsedJob, req: Requirements): String? = req.hiddenCompanies.firstOrNull { TextMatch.contains(job.company, it) }

    private fun experience(job: ParsedJob, req: Requirements): Reason {
        val asked = asked(job) ?: return Reason(null, "Experience not mentioned")
        val fits = asked.min <= req.years + req.stretchYears && (asked.max == null || asked.max >= req.years)
        return Reason(fits, "Asks for $asked")
    }

    private fun salary(job: ParsedJob, req: Requirements): Reason? {
        if (req.minSalaryLpa <= 0) return null
        val top = JobText.maxSalaryLpa(job.salary) ?: return Reason(null, "Salary not listed")
        return Reason(top >= req.minSalaryLpa, "Pays up to ₹%.1f LPA".format(top))
    }

    private fun age(job: ParsedJob, now: Long): Reason {
        val what = if (job.source.tellsAge) "Posted" else "Alert came"
        val text = when (val days = JobFilter.daysAgo(job.postedAt, now, ZoneId.systemDefault())) {
            0L -> "$what today"
            1L -> "$what 1 day ago"
            else -> "$what $days days ago"
        }
        return Reason(null, text)
    }
}
