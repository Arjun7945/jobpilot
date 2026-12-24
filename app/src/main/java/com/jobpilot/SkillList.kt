package com.jobpilot

/** This list with [names] added as main or supporting skills. One that is already there keeps its spelling and changes its kind. */
fun List<Skill>.plusAll(names: List<String>, support: Boolean): List<Skill> {
    val given = names.associateBy { TextMatch.words(it) }
    val here = map { TextMatch.words(it.name) }.toSet()
    return map { if (TextMatch.words(it.name) in given) it.copy(support = support) else it } + given.filterKeys { it !in here }.values.map { Skill(it, support) }
}

/** Reads a list of skills that was copied from a resume. */
object SkillList {
    private const val LONGEST = 40
    private val category = Regex("""^[^:,()]{1,${LONGEST}}:""")
    private val inner = Regex("""\(([^)]*)\)""")
    private val version = Regex("""\s+v?\d+(\.(\d+|x))*\+?$""", RegexOption.IGNORE_CASE)
    private val filler = setOf("etc", "etc.", "and", "others", "more")

    /** "Languages: Java 21 (Streams API), Maven/Gradle" gives Java, Streams API, Maven and Gradle. */
    fun parse(text: String): List<String> = text.lines().flatMap { line ->
        val plain = line.trim().replace(category, " ")
        val inside = inner.findAll(plain).map { it.groupValues[1] }.toList()
        listOf(plain.replace(inner, " ")) + inside
    }.flatMap { it.split(',', ';', '|', '•', '\t') }.flatMap { part ->
        // "Maven/Gradle" is two skills, "CI/CD" is one.
        part.split('/').let { halves -> if (halves.size > 1 && halves.all { it.trim().length > 2 }) halves else listOf(part) }
    }.map { it.trim().trim('-', '*', '.').replace(version, "").trim() }
        .filter { it.isNotEmpty() && it.length <= LONGEST && it.lowercase() !in filler && TextMatch.words(it).isNotEmpty() }
        .distinctBy { TextMatch.words(it) }
}
