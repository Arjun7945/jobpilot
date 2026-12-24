package com.jobpilot

import java.util.concurrent.TimeUnit.DAYS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Test

class JobMatcherTest {
    private val now = 1_800_000_000_000L
    private val req = Requirements(
        titles = listOf("Java Developer", "Java Full Stack Developer", "Full Stack Developer", "Backend Developer", "Spring Boot Developer", "Software Engineer", "Flutter Developer"),
        skills = listOf("Java", "Spring Boot", "Microservices", "Flutter", "REST API", "PostgreSQL", "MySQL", "Docker", "Kubernetes").map { Skill(it) },
        years = 3, excludedWords = listOf("PHP", ".NET", "Sales", "Intern"),
    )

    private fun job(
        title: String = "Java Developer", company: String = "Acme", location: String = "Pune, Maharashtra",
        snippet: String = "", experience: Experience? = null, salary: String = "", daysOld: Long = 0,
    ) = ParsedJob(
        Source.INDEED, "k", title, company, location, "https://in.indeed.com/viewjob?jk=k", ApplyType.EASY,
        now - DAYS.toMillis(daysOld), salary, snippet, experience,
    )

    private fun check(job: ParsedJob, req: Requirements = this.req) = JobMatcher.check(job, req, now)

    private fun match(job: ParsedJob, req: Requirements = this.req) = check(job, req).match

    /** True when nothing about the job is noted as outside the user's preferences. */
    private fun plain(job: ParsedJob, req: Requirements = this.req) = check(job, req).notes.isEmpty()

    @Test
    fun `one skill is enough, whatever the title`() {
        listOf("Sr. Java Developer", "SpringBoot Expert", "Java Trainer", "Technical Consultant, Java").forEach { assertEquals(it, Match.YES, match(job(it))) }
        val odd = check(job("Technology Associate", snippet = "You will use Docker and Python every day"))
        assertEquals(Match.YES, odd.match)
        assertEquals(listOf("Docker"), odd.skills)
        assertEquals(Match.NO, match(job("Software Engineer", snippet = "Build great products with a friendly team"), req.copy(titles = emptyList())))
        assertEquals("Java is not JavaScript", Match.NO, match(job("Developer", snippet = "JavaScript only")))
        // Without a description nobody can tell yet.
        assertEquals(Match.NOT_SHOWN, match(job("Software Engineer")))
        // No skills set up: nothing matches.
        assertEquals(Match.NO, match(job("Java Developer"), Requirements()))
        assertEquals(Match.NO, match(job("Java Developer", snippet = "Java"), Requirements()))
    }

    @Test
    fun `a wanted title is shown, but is no match by itself`() {
        val nurse = Requirements(titles = listOf("Staff nurse"), skills = listOf(Skill("Patient care")), excludedWords = listOf("Night"))
        val fits = check(job("Senior Staff Nurse (ICU)", snippet = "Join our hospital"), nurse)
        assertEquals(Match.NOT_SHOWN, fits.match)
        assertEquals("Staff nurse", fits.wanted)
        assertEquals(Match.YES, match(job("Staff Nurse", snippet = "Good patient care"), nurse))
        assertEquals(Match.NO, match(job("Nursing Tutor", snippet = "Join our school"), nurse))
        assertEquals("a left-out word still wins", Match.LEFT_OUT, match(job("Staff Nurse, Night shift"), nurse))
    }

    @Test
    fun `supporting skills are listed, but only a main skill makes a match`() {
        val mine = req.copy(skills = listOf(Skill("Git", support = true), Skill("Java"), Skill("Agile", support = true), Skill("Docker")))
        assertEquals(Match.NO, match(job("Project Manager", snippet = "Agile teams, Git"), mine))
        assertEquals(listOf("Git", "Agile"), check(job("Project Manager", snippet = "Agile teams, Git"), mine).skills)
        val dev = check(job("Backend Engineer", snippet = "Git, Docker, Java and Agile"), mine)
        assertEquals(Match.YES, dev.match)
        assertEquals("every skill, the main ones first", listOf("Java", "Docker", "Git", "Agile"), dev.skills)
    }

    @Test
    fun `the full job page replaces the few lines of the email`() {
        val short = job("Software Engineer", snippet = "Great team", experience = Experience(2, null))
        assertEquals(Match.NO, match(short, req.copy(titles = emptyList())))
        val read = short.copy(description = "We use Java, Spring Boot and Kubernetes.\nYou bring 8+ years of experience.\nWorked with Docker for 2+ years")
        assertEquals(listOf("Java", "Spring Boot", "Docker", "Kubernetes"), check(read).skills)
        assertEquals(listOf("Asks for 8+ yrs"), check(read).notes)
    }

    @Test
    fun `different spellings of a skill count as one`() {
        mapOf(
            "Kubernetes" to "K8s", "PostgreSQL" to "Postgres", "REST API" to "RESTful APIs", "OAuth" to "OAuth2 and OAuth 2.0", "JUnit" to "JUnit 5", "RabbitMQ" to "Rabbit MQ",
            "CI/CD" to "CI/CD pipelines", "OpenAPI" to "Open api", "Streams API" to "Java Stream API", "Next js" to "Next.js", "Event-Driven Architecture" to "event driven architecture",
        ).forEach { (skill, text) -> assertTrue("$skill in $text", TextMatch.contains(text, skill)) }
        assertFalse(TextMatch.contains("GitHub only", "Git"))
    }

    @Test
    fun `skills are packed into lines in order`() {
        assertEquals(listOf(listOf(0, 1), listOf(2, 3), listOf(4)), packLines(listOf(40, 50, 60, 20, 20), width = 100, gap = 10))
        assertEquals("one that is too wide stands alone", listOf(listOf(0), listOf(1), listOf(2)), packLines(listOf(30, 500, 30), 100, 10))
        assertEquals("exactly full", listOf(listOf(0, 1)), packLines(listOf(45, 45), 100, 10))
        assertTrue(packLines(emptyList(), 100, 10).isEmpty())
    }

    @Test
    fun `a list from a resume is split into skills`() {
        val text = """
            Languages: Java 21 (Lambdas, Streams API, Concurrency), SQL
            Frameworks: Spring Boot 3.x, Spring MVC, Hibernate/JPA, kafka, rabbit mq, etc
            Cloud & DevOps: AWS (EC2, S3), Maven/Gradle, CI/CD Pipelines
            Security: JWT, OAuth 2.0, HMAC-SHA256 Signature Validation
            Testing: JUnit 5, Java
        """.trimIndent()
        val found = SkillList.parse(text)
        assertEquals(
            listOf("Java", "SQL", "Lambdas", "Streams API", "Concurrency", "Spring Boot", "Spring MVC", "Hibernate", "JPA", "kafka", "rabbit mq", "AWS", "Maven", "Gradle",
                "CI/CD Pipelines", "EC2", "S3", "JWT", "OAuth", "HMAC-SHA256 Signature Validation", "JUnit").sorted(),
            found.sorted(),
        )
        assertTrue(SkillList.parse(" , ;\n etc").isEmpty())
        val had = listOf(Skill("RabbitMQ"), Skill("Java"))
        assertEquals(listOf(Skill("RabbitMQ", true), Skill("Java"), Skill("Git", true)), had.plusAll(listOf("rabbit mq", "Git"), support = true))
    }

    @Test
    fun `the page text keeps the description and drops the site's buttons`() {
        val lines = listOf("Java Developer", "Acme", "Easy Apply", "Save", "Full job description", "We build things.", "Show more", "Java and Docker", "Report job")
        assertEquals("We build things.\nJava and Docker", PageText.clean(lines, "Java Developer"))
        val glassdoor = listOf("Java Developer", "Acme Logo", "Acme Rate", "Is your resume a good match?", "Get insights", "Your qualifications for this job", "You have a qualification in Spring Boot.", "You don't have a qualification in Tomcat.", "We build things.")
        assertEquals("Spring Boot\nTomcat\nWe build things.", PageText.clean(glassdoor, "Java Developer"))
        // As Indeed gives it: shortened, in one piece, and line by line.
        val real = listOf(
            "Java Full Stack / eCommerce", "Post - Java Full Stack Experience Required - 5+ years Job Location - UAE 5: Java 21, Spring Boot 4.x (MVC, Security), Git...",
            "Post - Java Full Stack", "Experience Required - 5+ years", "Job Location - UAE", "5: Java 21, Spring Boot 4.x (MVC, Security),", "Git...", "Is there a problem with this job?",
            "Get email updates about Java jobs in Remote", "Post - Java Full Stack Experience Required - 5+ years Job Location - UAE 5: Java 21, Spring Boot 4.x (MVC, Security), GitLab CI/CD and SonarQube.",
            "GitLab CI/CD and SonarQube.", "Matching qualification, JUnit, Matching qualification, Maven",
        )
        assertEquals(
            "Post - Java Full Stack\nExperience Required - 5+ years\nJob Location - UAE\n5: Java 21, Spring Boot 4.x (MVC, Security),\nGitLab CI/CD and SonarQube.",
            PageText.clean(real, "Java Full Stack / eCommerce"),
        )
        assertEquals("a second time changes nothing", PageText.clean(real, "x").lines().drop(1), PageText.tidy(PageText.clean(real, "x").lines()).lines().drop(1))
        assertEquals("Acme\nWe build things.", PageText.clean(listOf("Java Developer", "Acme", "Apply now", "We build things."), "Java Developer"))
    }

    @Test
    fun `excluded words and hidden companies win over a matching skill`() {
        listOf("Java Developer (.NET / Full Stack)", "PHP and Java Developer", "Java Intern", "Java Training Sales")
            .forEach { assertEquals(it, Match.LEFT_OUT, match(job(it))) }
        assertEquals("Intern must not hide Internal", Match.YES, match(job("Java Developer, Internal Tools")))
        val acme = check(job(company = "Acme Pvt Ltd"), req.copy(hiddenCompanies = listOf("acme")))
        assertEquals(Match.LEFT_OUT, acme.match)
        assertEquals("acme", acme.leftOut)
    }

    @Test
    fun `experience outside the user's own is noted, and never hides a job`() {
        assertTrue(plain(job(experience = Experience(2, 5))))
        assertTrue(plain(job(experience = Experience(4, null))))
        assertTrue(plain(job(experience = Experience(0, 3))))
        assertEquals(listOf("Asks for 5–8 yrs"), check(job(experience = Experience(5, 8))).notes)
        assertFalse(plain(job(experience = Experience(0, 2))))
        assertEquals(Match.YES, match(job(experience = Experience(10, null))))
    }

    @Test
    fun `other skills a job names are listed apart from the user's own`() {
        val others = KnownSkills.others("Java and Kafka, React.js, some AWS. Good communication.", listOf("Java", "React"))
        assertTrue(others.containsAll(listOf("Kafka", "AWS")))
        assertFalse("Java" in others)
        assertTrue(KnownSkills.others("A friendly team", emptyList()).isEmpty())
        val ad = "Training on production support, good communication, Tally"
        assertEquals("everyday words are no skills", listOf("Tally"), KnownSkills.others(ad, emptyList()))
        assertEquals("unless it is one's own work", listOf("Tally", "Training"), KnownSkills.others(ad, emptyList(), Profession.TEACHING))
    }

    @Test
    fun `the experience comes from what the job asks, not from what the company says of itself`() {
        fun notes(vararg lines: String) = check(job(snippet = "Java").copy(description = lines.joinToString("\n"))).notes
        assertEquals(listOf("Asks for 8+ yrs"), notes("Java", "8+ years of experience in backend development"))
        assertEquals(listOf("Asks for 6–9 yrs"), notes("Java", "Experience: 6 - 9 years"))
        assertTrue(notes("Java", "3-5 years of experience").isEmpty())
        assertTrue(notes("Java", "Our company has 25 years of experience", "We have served clients for 15 years").isEmpty())
        assertTrue(JobMatcher.readable(List(12) { "Part $it: design, build and test reliable services." }))
        assertFalse(JobMatcher.readable(listOf("Apply now")))
    }

    @Test
    fun `older settings keep what the user chose, and nothing is built in`() {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        val old = readSettings("""{"requirements":{"locations":["Kochi","Thrissur"],"minSalaryLpa":4},"practice":true}""", json)
        assertEquals(Requirements(minSalaryLpa = 4), old.requirements)
        assertEquals(JobFilter(places = setOf("Kochi, Kerala", "Thrissur, Kerala")), old.filter)
        val changed = readSettings("""{"requirements":{"titles":["Android Developer"],"years":5}}""", json).requirements
        assertEquals(listOf("Android Developer"), changed.titles)
        assertEquals(5, changed.years)
        assertTrue(changed.skills.isEmpty())
        assertEquals(old, readSettings(json.encodeToString(old), json))
        assertEquals("a new user starts with no lists, no name and no address", Requirements(), firstSettings().requirements)
        assertEquals(listOf("", "", "", ""), firstSettings().run { listOf(gmailAddress, gmailName, name, field) })
    }

    @Test
    fun `skills written with js are found however they are spelt`() {
        listOf("Laravel, Node.js & React.js", "ReactJS", "React JS").forEach { assertTrue(it, TextMatch.contains(it, "React")) }
        listOf("Next.js and AWS", "NextJS", "next js").forEach { assertTrue(it, TextMatch.contains(it, "Next js")) }
        assertFalse(TextMatch.contains("JavaScript and TypeScript", "Java"))
        assertFalse(TextMatch.contains("Preact.js", "React"))
        assertTrue(TextMatch.contains(".NET Developer", ".NET"))
        assertTrue(TextMatch.contains("Node.js backend", "Node js"))
    }

    @Test
    fun `the salary limit is a note`() {
        val paid = req.copy(minSalaryLpa = 6)
        assertTrue(plain(job(), paid))
        assertFalse(plain(job(salary = "₹25,000 - ₹30,000 a month"), paid))
        assertTrue(plain(job(salary = "₹18,00,000 - ₹20,00,000 a year"), paid))
        assertEquals("Posted 8 days ago", check(job(daysOld = 8)).posted)
        assertEquals(Match.YES, match(job(daysOld = 80)))
    }

    @Test
    fun `reads salaries and experience from text`() {
        assertEquals(3.6, JobText.maxSalaryLpa("₹25,000 - ₹30,000 a month")!!, 0.001)
        assertEquals(7.2, JobText.maxSalaryLpa("₹30K - ₹60K (Employer Est.)")!!, 0.001)
        assertEquals(15.0, JobText.maxSalaryLpa("₹11L - ₹15L (Employer Est.)")!!, 0.001)
        assertNull(JobText.maxSalaryLpa("₹3L - ₹4L (Glassdoor Est.)"))
        assertNull(JobText.maxSalaryLpa("₹300 - ₹500 an hour"))
        assertEquals(Experience(3, 7), JobText.experience("Java Developer- 3 To 7 years"))
        assertEquals(Experience(9, null), JobText.experience("9+ years of back-end experience"))
        assertNull(JobText.experience("For 25 years we have built software"))
        assertNull(JobText.experience("Java 17"))
        assertEquals("half years", Experience(4, 7), JobText.experience("4.5-7 yrs"))
        assertEquals(Experience(3, null), JobText.experience("3.5+ years"))
    }
}
