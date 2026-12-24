package com.jobpilot

import java.text.Normalizer

/** Word-level comparison, so "Java" never matches "JavaScript" and "Full-Stack" equals "Fullstack". */
object TextMatch {
    private val accents = Regex("""\p{M}+""")
    private val word = Regex("""\.?[a-z0-9]+(?:[.+#][a-z0-9+#]*)*""")
    private val rewrites = listOf(
        Regex("""\bfull[\s-]?stack\b""") to "full stack",
        Regex("""\bback[\s-]end\b""") to "backend",
        Regex("""\bfront[\s-]end\b""") to "frontend",
        Regex("""\bspringboot\b""") to "spring boot",
        Regex("""\bmicro[\s-]services?\b""") to "microservice",
        Regex("""\bpostgre(s|sql)\b""") to "postgres",
        Regex("""\brestful\b""") to "rest",
        Regex("""\bbangalore\b""") to "bengaluru",
        Regex("""\bcochin\b""") to "kochi",
        Regex("""\bk8s\b""") to "kubernetes",
        Regex("""\bopen api\b""") to "openapi",
        Regex("""\brabbit mq\b""") to "rabbitmq",
        Regex("""\boauth[\s-]?2(?:\.0)?\b""") to "oauth",
        Regex("""\bjunit\s?[45]\b""") to "junit",
        // "React.js", "ReactJS" and "React JS" all name React, and "Next js" names Next.js.
        Regex("""\b([a-z]+)(?:\.js|js)\b""") to "$1 js",
    )

    /**
     * Recent results of [words]. A job is compared with every title, skill and excluded word, so without this
     * the same few texts are split dozens of times, which takes over half a minute for 1,000 jobs on an old phone.
     */
    private val recent = object : LinkedHashMap<String, List<String>>(4096, 0.75f, true) {
        // Big enough for every stored job's title and description, so each is split into words only once.
        override fun removeEldestEntry(eldest: Map.Entry<String, List<String>>) = size > 4000
    }

    fun words(text: String): List<String> {
        synchronized(recent) { recent[text] }?.let { return it }
        return split(text).also { synchronized(recent) { recent[text] = it } }
    }

    private fun split(text: String): List<String> {
        // Glassdoor writes "Hyderābād".
        val plain = if (text.all { it.code < 128 }) text else accents.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "")
        val clean = rewrites.fold(plain.lowercase()) { s, (from, to) -> from.replace(s, to) }
        return word.findAll(clean).map { it.value.trimEnd('.') }.filter { it.isNotEmpty() }
            .map { if (it.length > 3 && it.endsWith("s") && !it.endsWith("ss")) it.dropLast(1) else it }
            .toList()
    }

    /** True when [phrase] appears in [text] as whole consecutive words. */
    fun contains(text: String, phrase: String): Boolean {
        val needle = words(phrase)
        return needle.isNotEmpty() && words(text).windowed(needle.size).any { it == needle }
    }

    /** True when [title] has every word of [wanted], in any order: "Senior Staff Nurse (ICU)" fits "Staff nurse". */
    fun titleFits(title: String, wanted: String): Boolean = words(wanted).let { it.isNotEmpty() && words(title).toSet().containsAll(it) }
}
