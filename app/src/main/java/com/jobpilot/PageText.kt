package com.jobpilot

/** Turns the texts of a job's page into a description worth reading. */
object PageText {
    private val heading = Regex("""^(full )?job description:?$|^about (the|this) (job|role)$""", RegexOption.IGNORE_CASE)

    /** Buttons and labels of the site that stand between the texts. */
    private val label = Regex(
        """^(easy apply|apply( now)?|apply with indeed|continue applying|save( job)?|saved|share|follow|following|go back|back|close|menu|more|show (more|less)|read (more|less)|""" +
            """see (more|less)|get insights|share job|.{1,60} (logo|rate)|job (un)?saved|edit( your qualifications\.?)?|is your resume a good match\?|use ai to find out .*|your qualifications for this job|not interested|report job|is there a problem with this job\?|\d(\.\d)?|★+)$|^get email updates about |^(matching|missing) qualification,""",
        RegexOption.IGNORE_CASE,
    )
    /** Glassdoor's own list of what a job asks for, set against the user's profile there. */
    private val qualification = Regex("""^you .{0,20}\bqualification in (.+?)\.?$""", RegexOption.IGNORE_CASE)
    private val cutOff = Regex("""\s*(\.\.\.|…)$""")
    private const val PARTS = 3

    fun clean(lines: Collection<String>, title: String): String {
        val all = lines.map { it.trim() }.map { line -> qualification.find(line)?.groupValues?.get(1) ?: line }
        val from = all.indexOfFirst { heading.matches(it) }
        return tidy(all.drop(from + 1).filter { it.isNotEmpty() && !label.containsMatchIn(it) && it != title })
    }

    /**
     * Sites give the same text more than once: shortened, as one long piece, and line by line. The lines are the easiest to
     * read, so the long piece goes when they cover it, and so does whatever stands in another text already.
     */
    fun tidy(lines: List<String>): String {
        val texts = lines.distinct().map { it to TextMatch.words(it).joinToString(" ", " ", " ") }
        val whole = texts.filterNot { (_, words) ->
            texts.count { (_, other) -> other != words && other.trim().contains(' ') && other in words } >= PARTS
        }
        return whole.filterIndexed { i, (text, words) ->
            val short = if (cutOff.containsMatchIn(text)) words.trimEnd() else words
            words.isNotBlank() && whole.withIndex().none { (j, other) -> j != i && short in other.second && (other.second.length > words.length || j < i) }
        }.joinToString("\n") { it.first }
    }
}
