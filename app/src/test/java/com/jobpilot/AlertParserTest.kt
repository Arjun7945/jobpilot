package com.jobpilot

import java.util.concurrent.TimeUnit.DAYS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Made-up jobs in the exact layouts the sites used in December 2026. */
class AlertParserTest {
    private val now = 1_800_000_000_000L

    private fun parse(source: Source, body: String) = AlertParser.parse(source, body, now)

    @Test
    fun `reads Indeed jobs from the text version`() {
        val jobs = parse(
            Source.INDEED,
            """
            Indeed Job Alert
            2 new java vacancies in Pune

            Jobs 1-2 of 2 new jobs
            See matching results on Indeed: https://in.indeed.com/jobs?q=java&from=ja

            Java Full Stack Developer
            Acme - Tech Pvt Ltd - Pune, Maharashtra
            ₹18,00,000 - ₹20,00,000 a year
            Easily apply
            2–5 years of Spring Boot experience.
            1 day ago
            https://in.indeed.com/rc/clk/dl?jk=cad75abad34dfd35&from=ja&tk=SECRET

            Backend Developer
            Beta - Remote
            Build REST APIs.
            Just posted
            https://in.indeed.com/rc/clk/dl?jk=5b44f6da46b3783f&from=ja

            Privacy Policy: https://in.indeed.com/legal
            """.trimIndent().replace("\n", "\r\n"),
        )
        assertEquals(
            ParsedJob(
                Source.INDEED, "cad75abad34dfd35", "Java Full Stack Developer", "Acme - Tech Pvt Ltd", "Pune, Maharashtra",
                "https://in.indeed.com/viewjob?jk=cad75abad34dfd35", ApplyType.EASY, now - DAYS.toMillis(1),
                "₹18,00,000 - ₹20,00,000 a year", "2–5 years of Spring Boot experience.", Experience(2, 5),
            ),
            jobs[0],
        )
        assertEquals(2, jobs.size)
        assertEquals(ApplyType.WEBSITE, jobs[1].applyType)
        assertEquals(now, jobs[1].postedAt)
    }

    @Test
    fun `reads LinkedIn jobs and never marks them easy apply`() {
        val jobs = parse(
            Source.LINKEDIN,
            """
            Hi there,
            Acme is hiring.

            Manage alerts: https://www.linkedin.com/comm/jobs/alerts?otpToken=SECRET
            Software Engineer 1 (Java Developer)
            Acme
            India

            This company is actively hiring
            View job: https://www.linkedin.com/comm/jobs/view/4487346252/?otpToken=SECRET

            ---------------------------------------------------------

            Full Stack Developer
            Beta
            Kochi
            Apply with resume & profile
            View job: https://www.linkedin.com/comm/jobs/view/4499969287/?otpToken=SECRET

            ---------------------------------------------------------

            See all jobs on LinkedIn: https://www.linkedin.com/comm/jobs/search-results/

            New jobs from your other alerts

            jobs in UAE

            Multiple Roles
            Gamma
            Abu Dhabi
            View job: https://www.linkedin.com/comm/jobs/view/4501295540/?otpToken=SECRET
            """.trimIndent(),
        )
        assertEquals(
            listOf("Software Engineer 1 (Java Developer)|Acme|India", "Full Stack Developer|Beta|Kochi", "Multiple Roles|Gamma|Abu Dhabi"),
            jobs.map { "${it.title}|${it.company}|${it.location}" },
        )
        assertTrue(jobs.all { it.applyType == ApplyType.WEBSITE })
        assertTrue("personal tokens must not be stored", jobs.none { "SECRET" in it.url })
    }

    @Test
    fun `reads Naukri cards with nested links, with and without a job id`() {
        fun card(url: String, title: String, rest: String) =
            """<tr><td><a href="$url"><table><tr><td>R</td><td><table><tr><td><a href="$url">$title</a></td></tr>$rest</table></td></tr></table></a></td></tr>"""
        val jobs = parse(
            Source.NAUKRI,
            "<table>" +
                card(
                    "https://www.naukri.com/jd/job-listings-java-developer-acme-new-delhi-3-to-8-years-151226503963?xp=1&amp;xid=1^gm^2",
                    "Java Developer",
                    """<tr><td>Acme</td><td><a href="https://www.ambitionbox.com/r"> 4.1 </a></td></tr><tr><td>New Delhi</td></tr>""",
                ) +
                card("https://www.naukri.com/jd?xp=2&amp;xid=1^gm^2", "SDE (Web)", "<tr><td>Beta</td></tr><tr><td>Kochi</td></tr>") +
                """<tr><td><a href="https://www.naukri.com/mnjuser/recommendedjobs">View All</a></td></tr></table>""",
        )
        assertEquals(listOf("151226503963", "sde (web)|beta"), jobs.map { it.key })
        assertEquals(listOf("Java Developer|Acme|New Delhi", "SDE (Web)|Beta|Kochi"), jobs.map { "${it.title}|${it.company}|${it.location}" })
        assertEquals(Experience(3, 8), jobs[0].experience)
        assertTrue(jobs.all { it.applyType == ApplyType.UNSURE })
    }

    @Test
    fun `reads Glassdoor cards`() {
        val jobs = parse(
            Source.GLASSDOOR,
            """<a href="https://www.glassdoor.co.in/partner/jobListing.htm?pos=101&amp;jobListingId=1010351776847">
               <span><span>Acme</span><span>&nbsp;<!-- -->3.7 ★</span></span><p>Java Backend Engineer</p><p>Mumbai</p>
               <p>₹11L - ₹15L (Employer Est.)</p><p>Easy Apply</p><p>4d</p></a>""",
        )
        val job = jobs.single()
        assertEquals("Java Backend Engineer|Acme|Mumbai", "${job.title}|${job.company}|${job.location}")
        assertEquals(ApplyType.EASY, job.applyType)
        assertEquals(now - DAYS.toMillis(4), job.postedAt)
        assertEquals("₹11L - ₹15L (Employer Est.)", job.salary)
    }

    /** foundit's links sign the user in and then go on to the job. */
    private fun founditLink(id: Int) = "https://www.foundit.in/rio/autoLogin/seeker/PRIVATE=?return_url=https%3A%2F%2Fwww.foundit.in%2Fjob%2F$id%3Futm_source%3Dmail%26autoApply%3Dtrue"

    @Test
    fun `reads foundit lists, without the login in their links`() {
        fun card(id: Int, title: String, company: String) =
            """<table><tr><td><table><tr><td><a href="${founditLink(id)}"> $title</a></td></tr><tr><td>$company</td></tr><tr><td>Bengaluru</td></tr></table></td></tr><tr><td><a href="${founditLink(id)}">Apply now</a></td></tr></table>"""
        val jobs = parse(Source.FOUNDIT, "<body><p>Hi</p><a href='https://www.foundit.in/rio/autoLogin/seeker/PRIVATE=?return_url=https%3A%2F%2Fwww.foundit.in%2Fseeker%2Fdashboard'>View all Jobs</a>" +
            card(701, "Software Engineer", "Acme") + card(702, "Accountant", "Beta & Sons") + "</body>")
        assertEquals(listOf("701", "702"), jobs.map { it.key })
        assertEquals(listOf("Software Engineer", "Acme", "Bengaluru"), jobs[0].let { listOf(it.title, it.company, it.location) })
        assertEquals("Beta & Sons", jobs[1].company)
        assertEquals("https://www.foundit.in/job/701", jobs[0].url)
        assertTrue(jobs.none { "PRIVATE" in it.toString() })
    }

    @Test
    fun `reads a foundit invitation`() {
        val job = parse(
            Source.FOUNDIT,
            """<body><p>We came across your profile and believe it's a strong match for our <span>SAP Consultant</span> at
            <span>Artex Systems Private Limited</span>.</p><p>Here's the role at a glance</p><p><span>Job Title:</span>
            SAP Consultant </p><p><span>Skills Required:</span> <span>SAP CPI, Xslt</span></p><p><span>Experience:</span> <span>3-6 Years</span></p>
            <p><span>Location:</span> <span>Bengaluru / Bangalore, Bengaluru / Bangalore</span></p><a href="${founditLink(99)}"> Apply Now </a></body>""",
        ).single()
        assertEquals(listOf("99", "SAP Consultant", "Artex Systems Private Limited", "Bengaluru / Bangalore", "SAP CPI, Xslt"), listOf(job.key, job.title, job.company, job.location, job.snippet))
        assertEquals(Experience(3, 6), job.experience)
    }

    @Test
    fun `reads the Cutshort digest`() {
        val jobs = parse(
            Source.CUTSHORT,
            """
            Hi,

            TOP PICKS FOR YOU
            -----------------
            1. Data engineer at ACME SYSTEMS PRIVATE LIMITED | Hyderabad &nbsp;•&nbsp; Up to ₹14 LPA &nbsp;•&nbsp; 4.5-7 yrs
               A senior data engineer who uses Python and PySpark...
               Apply: https://cutshort.io/job/Data-engineer-Hyderabad-ACME-nlapZdYc?utm_source=weekly

            2. Engineer (on site at Pune) at Beta | Bengaluru (Bangalore) &nbsp;•&nbsp; ₹5-25 LPA &nbsp;•&nbsp; 3-6 yrs
               Works with React.js
               Apply: https://cutshort.io/job/Engineer-Pune-Beta-hJ0an3dD?utm_source=weekly

            3. Broken at Gamma | Pune
               Apply: https://evil.example/job/Broken-hJ0an3dX

            View all matching jobs: https://cutshort.io
            """.trimIndent(),
        )
        assertEquals(listOf("nlapZdYc", "hJ0an3dD"), jobs.map { it.key })
        assertEquals(listOf("Data engineer", "ACME SYSTEMS PRIVATE LIMITED", "Hyderabad"), jobs[0].let { listOf(it.title, it.company, it.location) })
        assertEquals("https://cutshort.io/job/Data-engineer-Hyderabad-ACME-nlapZdYc", jobs[0].url)
        assertEquals(listOf(Experience(4, 7), Experience(3, 6)), jobs.map { it.experience })
        assertEquals(listOf(14.0, 25.0), jobs.map { JobText.maxSalaryLpa(it.salary)!! })
        assertEquals("Engineer (on site at Pune)" to "Beta", jobs[1].title to jobs[1].company)
        assertEquals("Works with React.js", jobs[1].snippet)
    }

    @Test
    fun `reads Instahyre from its links, without the login in them`() {
        fun link(path: String) = "https://click4.instahyre.com/CL0/https:%2F%2Fwww.instahyre.com%2F$path%2F%3Furl_auth_token=PRIVATE/1/0109-000/abc=258"
        val jobs = parse(
            Source.INSTAHYRE,
            """<a href="${link("candidate%2Fopportunities")}">View all</a>
            <a href="${link("job-439419-android-developer-at-zentech-info-solutions-mumbai-navi-mumbai-thane")}"><table><tr><td><a href="${link("job-439419-android-developer-at-zentech-info-solutions-mumbai-navi-mumbai-thane")}">Apply here</a></td></tr>
            <tr><td>Zentech is a technology firm.</td></tr><tr><td>Android Kotlin REST</td></tr></table></a>""",
        )
        val job = jobs.single()
        assertEquals(listOf("439419", "Android Developer", "Zentech Info Solutions", "Mumbai, Navi Mumbai, Thane"), listOf(job.key, job.title, job.company, job.location))
        assertEquals("https://www.instahyre.com/job-439419-android-developer-at-zentech-info-solutions-mumbai-navi-mumbai-thane/", job.url)
        assertTrue(job.toString(), "Kotlin" in job.snippet && "PRIVATE" !in job.toString() && "Apply here" !in job.snippet)
    }

    @Test
    fun `reads company career sites, with and without a place`() {
        val body = """joined the Example Limited Talent Community on 9/1/25. <a class="agentsitelink" href="https://careers.example.com/?from=email">careers.example.com</a>
            <a class="agentjoblink" href="https://careers.example.com/job/Chennai-%28ex-Madras%29-Java-Developer-%28Java-%2B-ReactJS%29/1467210233/?from=email&refid=1&eid=PRIVATE">Java Developer (Java + ReactJS) - Chennai (ex Madras), IN</a>
            <a class="agentjoblink" href="https://careers.example.com/job/CAD-ENGINEER-L4/227520-en_US/?from=email&eid=PRIVATE">CAD ENGINEER L4</a>
            <a class="agentjoblink" href="http://careers.example.com/job/Insecure/1/">Insecure</a><a class="agentjoblink" href="https://user@careers.example.com/job/Trick/2/">Trick</a>
            <a class="agentjoblink" href="https://10.0.0.1/job/Local/3/">Local</a><a class="agentmodifylink" href="https://careers.example.com/job/Manage/4/">Manage</a>"""
        val jobs = parse(Source.CAREERS, body)
        assertEquals(listOf("careers.example.com/1467210233", "careers.example.com/227520-en_US"), jobs.map { it.key })
        assertEquals(listOf("Java Developer (Java + ReactJS)", "Example Limited", "Chennai (ex Madras), IN"), jobs[0].let { listOf(it.title, it.company, it.location) })
        assertEquals("CAD ENGINEER L4" to "", jobs[1].title to jobs[1].location)
        assertEquals("https://careers.example.com/job/Chennai-%28ex-Madras%29-Java-Developer-%28Java-%2B-ReactJS%29/1467210233/", jobs[0].url)
        assertTrue(jobs.none { "PRIVATE" in it.toString() })
        assertEquals("the site names the company", "Example", parse(Source.CAREERS, body.replace("joined the", "")).first().company)
        assertTrue(JobFilter(places = setOf("Tamil Nadu")).let { Places.matches(jobs[0].location, it.places) })
    }

    @Test
    fun `ignores links to lookalike or insecure sites`() {
        fun block(url: String) = "Java Developer\nAcme - Pune\n$url?jk=cad75abad34dfd35"
        listOf("https://indeed.com.evil.test/x", "https://evilindeed.com/x", "http://in.indeed.com/x", "https://in.indeed.com@evil.test/x")
            .forEach { assertEquals(it, emptyList<ParsedJob>(), parse(Source.INDEED, block(it))) }
    }

    @Test
    fun `empty or unexpected bodies give no jobs`() {
        Source.entries.forEach { source ->
            listOf("", "Hello", "<html><a href='::bad::'>x</a></html>").forEach { assertTrue(parse(source, it).isEmpty()) }
        }
    }

    @Test
    fun `sender rules match exact addresses and real subdomains only`() {
        assertTrue(GmailClient.senderMatches("donotreply@jobalert.indeed.com", "jobalert.indeed.com"))
        assertTrue(GmailClient.senderMatches("a@x.naukri.com", "naukri.com"))
        assertTrue(!GmailClient.senderMatches("a@evilnaukri.com", "naukri.com"))
        assertTrue(!GmailClient.senderMatches("noreply@glassdoor.com.evil.test", "noreply@glassdoor.com"))
        assertTrue(!GmailClient.senderMatches("a@b.com", " "))
    }
}
