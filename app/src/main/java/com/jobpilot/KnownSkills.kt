package com.jobpilot

/** Well-known skills, to show what else a job asks for. It never decides about a job. */
object KnownSkills {
    /** Names that mean the same thing in any job. Words such as "Training" count only for someone in that line of work. */
    private val tools = Profession.SOFTWARE.skills + listOf(
        "Kotlin", "Swift", "iOS", "Go", "Golang", "Rust", "Ruby", "Rails", "C++", ".NET", "ASP.NET", "Scala", "Laravel", "Django", "Flask", "FastAPI",
        "Vue.js", "Next.js", "Express.js", "HTML", "CSS", "Tailwind", "Redux", "GraphQL", "REST API", "Microservices", "Hibernate", "Kafka", "RabbitMQ",
        "Redis", "MongoDB", "MySQL", "PostgreSQL", "Oracle", "Firebase", "Kubernetes", "Terraform", "Jenkins", "CI/CD", "Git", "Linux", "Azure", "GCP",
        "Selenium", "JUnit", "Machine learning", "Power BI", "Tableau", "Figma", "Photoshop", "WordPress", "Shopify", "Salesforce", "SAP", "Dart", "React Native", "Graphic design",
        "Excel", "Tally", "Digital marketing", "SEO", "AutoCAD", "QuickBooks", "Google Ads",
    )

    /** Skills that [text] names besides the user's [own]. [work] is the user's line of work. */
    fun others(text: String, own: List<String>, work: Profession? = null): List<String> {
        val words = TextMatch.words(text).toSet()
        val mine = own.map { TextMatch.words(it) }
        return (tools + work?.skills.orEmpty()).filter { skill ->
            val parts = TextMatch.words(skill)
            parts.isNotEmpty() && words.containsAll(parts) && parts !in mine && TextMatch.contains(text, skill)
        }.distinctBy { TextMatch.words(it) }
    }
}
