package com.jobpilot

/** Tidies the job descriptions that versions up to 3.4 read from the job pages. They stay until their job is cleaned up. */
object PageText {
    private val cutOff = Regex("""\s*(\.\.\.|…)$""")
    private const val PARTS = 3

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
