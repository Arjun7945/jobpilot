package com.jobpilot

import java.time.LocalDate
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.mail.internet.InternetAddress

class RoundTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private fun alerts(site: Source, count: Int) = List(count) { site to it }

    private fun pick(
        alerts: List<Pair<Source, Int>>, effort: Map<Source, Int>?, seen: Set<Pair<Source, Int>> = emptySet(),
    ) = Effort.pick(alerts, { it.first }, { it in seen }, effort)

    private fun item(
        id: String, source: Source = Source.INDEED, postedAt: Long = 0, type: ApplyType = ApplyType.EASY,
        status: JobStatus = JobStatus.NEW, match: Match = Match.YES, skills: List<String> = listOf("Java"), title: String = "Java Developer $id", company: String = "Acme",
    ) = JobItem(
        JobEntity(
            id, source, title, company, "Pune", "https://example.com/$id", type, postedAt,
            "", "", null, null, fingerprint = id, foundAt = 0, status = status,
        ),
        Verdict(match, skills),
    )

    private fun round(vararg ids: String) = Round.of(ids.map { item(it) }, ids.toSet(), 0)!!

    @Test
    fun `a round goes from job to job until every one has an answer`() {
        var r = round("a", "b", "c")
        assertEquals(listOf("a", 1, false, false), listOf(r.current?.id, r.number, r.isLast, r.over))
        r = r.answer("a", Answer.APPLIED)
        assertEquals(listOf("b", 2, false), listOf(r.current?.id, r.number, r.isLast))
        r = r.answer("b", Answer.SKIPPED)
        assertEquals(listOf("c", 3, true), listOf(r.current?.id, r.number, r.isLast))
        r = r.answer("c", Answer.APPLIED)
        assertTrue(r.over)
        assertNull(r.current)
        assertEquals(2, r.count(Answer.APPLIED))
        assertEquals(1, r.count(Answer.SKIPPED))
    }

    @Test
    fun `a second tap never answers for the next job`() {
        val r = round("a", "b").answer("a", Answer.APPLIED)
        assertEquals(r, r.answer("a", Answer.APPLIED))
        assertEquals("nor changes the last one", r, r.answer("a", Answer.SKIPPED))
        assertEquals("nor one further on", round("a", "b"), round("a", "b").answer("b", Answer.APPLIED))
        assertEquals(r, r.answer("unknown", Answer.APPLIED))
    }

    @Test
    fun `an answer can be put right, one that was not given cannot`() {
        val r = round("a", "b").answer("a", Answer.APPLIED)
        assertEquals(Answer.SKIPPED, r.correct("a", Answer.SKIPPED).answers["a"])
        assertEquals("b", r.correct("a", Answer.SKIPPED).current?.id)
        assertEquals(r, r.correct("b", Answer.APPLIED))
    }

    @Test
    fun `stopping keeps the answers and leaves the rest`() {
        val r = round("a", "b", "c").answer("a", Answer.APPLIED).copy(stopped = true)
        assertTrue(r.over)
        assertEquals(mapOf("a" to Answer.APPLIED), r.answers)
        assertEquals("no answer counts after that", r, r.answer("b", Answer.APPLIED))
    }

    @Test
    fun `a round survives a restart at the same job`() {
        val r = round("a", "b", "c").answer("a", Answer.SKIPPED)
        val back = json.decodeFromString<Round>(json.encodeToString(r))
        assertEquals(r, back)
        assertEquals("b", back.current?.id)
    }

    @Test
    fun `only ticked jobs are in a round, app by app and without any limit`() {
        val items = listOf(item("i1"), item("n1", Source.NAUKRI), item("i2"), item("l1", Source.LINKEDIN), item("n2", Source.NAUKRI), item("no"))
        val r = Round.of(items, setOf("n2", "i1", "l1", "i2", "n1", "gone"), 5)!!
        assertEquals(listOf("i1", "i2", "n1", "n2", "l1"), r.jobs.map { it.id })
        assertNull(Round.of(items, emptySet(), 0))
        assertNull(Round.of(items, setOf("gone"), 0))
        val many = List(300) { item("m$it") }
        assertEquals(300, Round.of(many, many.map { it.job.id }.toSet(), 0)!!.jobs.size)
    }

    @Test
    fun `every open match is offered, from every site, best first`() {
        val items = listOf(
            item("one", postedAt = 9), item("three", postedAt = 1, skills = listOf("Java", "Git", "SQL")), item("site", type = ApplyType.WEBSITE, postedAt = 5),
            item("l", Source.LINKEDIN, postedAt = 4), item("shy", Source.GLASSDOOR, match = Match.NOT_SHOWN, skills = emptyList()),
            item("applied", status = JobStatus.APPLIED), item("hidden", status = JobStatus.HIDDEN), item("skipped", status = JobStatus.SKIPPED), item("check", status = JobStatus.CHECK),
            item("no", match = Match.NO), item("out", match = Match.LEFT_OUT),
        )
        assertEquals(listOf("three", "one", "site", "l", "shy"), Picks.open(items).map { it.job.id })
        val fresh = item("fresh", postedAt = 2 * 86_400_000L)
        assertEquals("a newer day comes before more skills", "fresh", Picks.open(items + fresh).first().job.id)
    }

    @Test
    fun `a job applied to on one site is not offered on another`() {
        fun job(id: String, source: Source, company: String, status: JobStatus = JobStatus.NEW) =
            item(id, source, status = status, title = "Full Stack Engineer", company = company)
        fun offered(vararg items: JobItem) = Picks.firstOfEach(Picks.open(items.toList())).map { it.job.id }
        assertTrue(offered(job("g", Source.GLASSDOOR, "Learn2Code", JobStatus.APPLIED), job("i", Source.INDEED, "Learn2Code.Live")).isEmpty())
        assertTrue(offered(job("i", Source.INDEED, "Arting Digital Private Limited", JobStatus.CHECK), job("g", Source.GLASSDOOR, "Arting Digital")).isEmpty())
        // Found on both and not applied to yet: only once.
        assertEquals(1, offered(job("g", Source.GLASSDOOR, "Acme"), job("i", Source.INDEED, "Acme Ltd")).size)
        // Another company, no company name, or another ad on the same site.
        assertEquals(listOf("i"), offered(job("g", Source.GLASSDOOR, "Acme Labs", JobStatus.APPLIED), job("i", Source.INDEED, "Acme Ltd")))
        assertEquals(listOf("i"), offered(job("g", Source.GLASSDOOR, "", JobStatus.APPLIED), job("i", Source.INDEED, "Acme")))
        assertEquals(listOf("b"), offered(job("a", Source.INDEED, "Acme", JobStatus.APPLIED), job("b", Source.INDEED, "Acme")))
    }

    @Test
    fun `the quick duplicate check keeps the same jobs as comparing all with all`() {
        val random = java.util.Random(7)
        val titles = listOf("Java Developer", "Full Stack Engineer", "Backend Developer")
        val companies = listOf("Acme", "Acme Ltd", "Acme Labs", "Beta", "Beta Private Limited", "")
        val items = List(300) { i ->
            item("j$i", Source.entries[random.nextInt(4)], title = titles[random.nextInt(3)], company = companies[random.nextInt(companies.size)])
        }
        val slow = items.fold(emptyList<JobItem>()) { all, it -> if (all.any { a -> Picks.sameOpening(a.job, it.job) }) all else all + it }
        assertEquals(slow.map { it.job.id }, Picks.firstOfEach(items).map { it.job.id })
    }

    @Test
    fun `Activity tells what happened, also for what older versions did`() {
        fun entry(id: Long, job: String, outcome: Outcome, why: String? = null, mode: ApplyMode = ApplyMode.AUTO) = JobApplication(
            id, job, Source.INDEED, "t", "c", "u", at = id, outcome = outcome, mode = mode, answers = listOfNotNull(why?.let { CustomAnswer(WHY_NOT, it) }),
        )
        assertEquals("You applied.", ActivityStory.sentence(entry(1, "a", Outcome.APPLIED, mode = ApplyMode.MANUAL)))
        assertEquals("Skipped.", ActivityStory.sentence(entry(1, "a", Outcome.SKIPPED, mode = ApplyMode.MANUAL)))
        assertEquals("Sent through Indeed.", ActivityStory.sentence(entry(1, "a", Outcome.APPLIED)))
        assertEquals("Not sent. The job page asks for 10+ yrs.", ActivityStory.sentence(entry(1, "a", Outcome.NOT_A_FIT, "The job page asks for 10+ yrs")))
        Outcome.entries.forEach { o -> assertEquals(o.name, o == Outcome.APPLIED, ActivityStory.sentence(entry(1, "a", o)).startsWith("Sent")) }
        // Newest first. Job b was unsure once, but a later entry settled it. An open question from a form needs nobody any more.
        val history = listOf(entry(5, "d", Outcome.NEEDS_ANSWER), entry(4, "b", Outcome.APPLIED), entry(3, "a", Outcome.CHECK), entry(2, "b", Outcome.CHECK), entry(1, "c", Outcome.GONE))
        assertEquals(listOf(3L), ActivityStory.waiting(history).map { it.id })
        val today = LocalDate.parse("2026-12-22")
        val week = ActivityStory.week(history, today) { today.minusDays(2) }
        assertEquals(7, week.size)
        assertEquals(today to 0, week.last())
        assertEquals(1, week.single { it.first == today.minusDays(2) }.second)
    }

    @Test
    fun `portals that came with an update are offered, not read unasked`() {
        val old = readSettings("""{"ownLists":true,"disabledSources":["LINKEDIN"],"senders":{"NAUKRI":["a@b.c"],"INDEED":["x.com"],"GLASSDOOR":["y.com"],"LINKEDIN":["z.com"]}}""", json)
        assertEquals(listOf(Source.NAUKRI, Source.INDEED, Source.GLASSDOOR), old.connected)
        assertEquals("own senders stay", listOf("a@b.c"), old.senders[Source.NAUKRI])
        val on = old.switch(Source.CUTSHORT, true)
        assertEquals(listOf("notify@cutshort.io"), on.enabledSenders[Source.CUTSHORT])
        assertEquals("and it stays on", on, readSettings(json.encodeToString(on), json))
        assertTrue(needsSaving("""{"ownLists":true}""", json) && !needsSaving(json.encodeToString(on), json))
        assertEquals(listOf(Source.NAUKRI, Source.INDEED, Source.GLASSDOOR, Source.LINKEDIN), firstSettings().connected)
    }

    @Test
    fun `the finder names portals that write, and who JobPilot cannot read`() {
        val senders = Source.entries.associateWith { it.defaultSenders }
        fun mail(address: String, name: String, subject: String) = Envelope(address, name, subject)
        val found = AlertFinder.sort(
            listOf(
                mail("wipro-jobnotification@noreply55.jobs2web.com", "", "New jobs posted from careers.example.com"), mail("notify@cutshort.io", "Cutshort", "10 fresh opportunities"),
                mail("notify@cutshort.io", "Cutshort", "Scan these"), mail("noreply@example-corp.com", "Example Talent", "Your latest Example jobs"),
                mail("noreply@example-corp.com", "Example Talent", "New job opportunities at Example"), mail("hr@small.com", "Small Ltd", "Your application for the job"),
                mail("hello@school.com", "School", "Confirm your seat: new job bootcamp"), mail("updates@alerts.foundit.in", "foundit", "New jobs are waiting, update your profile"),
                mail("x@indeed.com", "Indeed", "New jobs for you"), mail("friend@gmail.com", "A friend", "Dinner on Friday"),
            ), senders,
        )
        assertEquals(mapOf(Source.CAREERS to 1, Source.CUTSHORT to 2), found.known)
        assertEquals(listOf("Example Talent" to 2), found.others)
    }

    @Test
    fun `the user's name comes from their own address`() {
        fun from(address: String, name: String?) = InternetAddress(address, name)
        val mine = "asha@example.com"
        assertEquals("Asha Nair", GmailClient.nameOf(mine, listOf(from("team@example.com", "The team"), from("Asha@Example.com", " Asha Nair "), from(mine, "Older"))))
        assertEquals("a name that is only the address is none", "Asha", GmailClient.nameOf(mine, listOf(from(mine, mine), from(mine, null), from(mine, "Asha"))))
        assertNull(GmailClient.nameOf(mine, listOf(from("team@example.com", "The team"))))
    }

    @Test
    fun `cover letters are kept apart from resumes`() {
        val (cv, letter) = Resume("a", "cv.pdf", ResumeRules.PDF, 5, 7) to Resume("b", "letter.pdf", ResumeRules.PDF, 5, 7, letter = true)
        val both = readSettings(json.encodeToString(firstSettings().copy(resumes = listOf(cv, letter))), json)
        assertEquals(listOf(cv) to listOf(letter), both.files(letters = false) to both.files(letters = true))
        val before = """{"sites":2,"resumes":[{"id":"a","name":"cv.pdf","type":"application/pdf","size":5,"usedAt":7}]}"""
        assertEquals("a file added in 3.2 is a resume", listOf(cv), readSettings(before, json).files(letters = false))
    }

    @Test
    fun `the only address of 3_4 becomes the first account`() {
        val text = """{"sites":2,"gmailAddress":"a@gmail.com","gmailName":"Asha Nair","gmailFolder":"[Gmail]/All Mail"}"""
        val s = readSettings(text, json)
        assertEquals(listOf(MailAccount(FIRST_ACCOUNT, "a@gmail.com", "Asha Nair")), s.accounts)
        assertEquals(listOf("a@gmail.com", "Asha Nair", "[Gmail]/All Mail"), listOf(s.gmailAddress, s.fullName, s.gmailFolder))
        assertTrue(needsSaving(text, json))
        val saved = json.encodeToString(s)
        assertFalse("converted once only", needsSaving(saved, json))
        assertEquals(s, readSettings(saved, json))
        assertTrue("nobody is made up", readSettings("""{"sites":2,"gmailAddress":""}""", json).accounts.isEmpty())
        val none = json.encodeToString(s.withoutAccount(FIRST_ACCOUNT))
        assertTrue("a removed account does not come back", readSettings(none, json).accounts.isEmpty())
    }

    @Test
    fun `accounts are added, switched and removed, and share the setup`() {
        val setup = Settings(requirements = Requirements(skills = listOf(Skill("Java"))), huntPick = setOf(Source.INDEED))
        val two = setup.withAccount("a@gmail.com", "Asha").withAccount("b@gmail.com", "")
        assertEquals("a new one is used at once", listOf(1, 2, "b@gmail.com"), two.accounts.map { it.id } + two.gmailAddress)
        assertEquals("a@gmail.com", two.activate(1).gmailAddress)
        assertEquals("an account that is not there changes nothing", two, two.activate(9))
        assertEquals(listOf(setup.requirements, setup.huntPick), two.activate(1).run { listOf(requirements, huntPick) })
        val again = two.withAccount("A@Gmail.com", "")
        assertEquals("the same address keeps its id and name", listOf(two.accounts, 1), listOf(again.accounts, again.activeId))
        assertEquals("removing the active one goes on with another", "a@gmail.com", two.withoutAccount(2).gmailAddress)
        assertEquals("removing another keeps the active one", "b@gmail.com", two.withoutAccount(1).gmailAddress)
        assertEquals("ids are never used twice", 3, two.withoutAccount(2).withAccount("c@gmail.com", "").activeId)
        val none = two.withoutAccount(1).withoutAccount(2)
        assertEquals(listOf(null, "", 0), listOf(none.account, none.gmailAddress, none.activeId))
    }

    @Test
    fun `a list typed into the box for one skill gives each of them`() {
        assertEquals(listOf("Spring Boot", "React"), splitWords("Java,Spring Boot, React;\n react , ", taken = listOf("java")))
        assertEquals(listOf("CI/CD"), splitWords(" CI/CD ", emptyList()))
        assertTrue(splitWords(" , ;", emptyList()).isEmpty())
    }

    @Test
    fun `only real PDF and Word files are resumes`() {
        fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }
        val (pdf, zip, old) = Triple("%PDF-1.7".toByteArray(), bytes(0x50, 0x4B, 3, 4), bytes(0xD0, 0xCF, 0x11, 0xE0))
        assertEquals(ResumeRules.PDF, ResumeRules.typeOf(pdf, "cv.PDF"))
        assertEquals("a PDF without an ending is still one", ResumeRules.PDF, ResumeRules.typeOf(pdf, "cv"))
        assertEquals(ResumeRules.DOCX, ResumeRules.typeOf(zip, "cv.docx"))
        assertEquals(ResumeRules.DOC, ResumeRules.typeOf(old, "cv.doc"))
        assertNull("another zip", ResumeRules.typeOf(zip, "app.apk"))
        assertNull("a program named like a PDF", ResumeRules.typeOf("MZ90".toByteArray(), "cv.pdf"))
        assertNull(ResumeRules.typeOf(ByteArray(0), "cv.pdf"))
    }

    @Test
    fun `a resume keeps its name, with the right ending and no path`() {
        assertEquals("My CV (2).pdf", ResumeRules.cleanName("My CV (2).pdf", ResumeRules.PDF))
        assertEquals("cv.pdf", ResumeRules.cleanName("cv", ResumeRules.PDF))
        assertEquals("passwd.pdf", ResumeRules.cleanName("../../etc/passwd", ResumeRules.PDF))
        assertEquals("b.docx", ResumeRules.cleanName("C:\\a\\b.docx", ResumeRules.DOCX))
        assertEquals("Resume.pdf", ResumeRules.cleanName(" \n.pdf", ResumeRules.PDF))
        assertEquals("Cover letter.pdf", ResumeRules.cleanName("", ResumeRules.PDF, letter = true))
        assertEquals(84, ResumeRules.cleanName("x".repeat(300), ResumeRules.PDF).length)
        assertEquals(listOf("1 KB", "378 KB", "2.5 MB"), listOf(10L, 387306L, 2621440L).map(ResumeRules::size))
    }

    @Test
    fun `the profile survives an update and reads as one line`() {
        val old = readSettings("""{"ownLists":true,"sites":2,"name":"Asha","field":"HEALTH"}""", json)
        assertTrue(old.resumes.isEmpty())
        assertEquals("the typed name stays until Gmail gives one", "Asha", old.fullName)
        assertEquals("Healthcare", old.inShort())
        val full = old.withAccount("a@b.c", "Asha Mary Nair").copy(requirements = old.requirements.copy(years = 1), resumes = listOf(Resume("id", "cv.pdf", ResumeRules.PDF, 5, 7)))
        assertEquals("Healthcare, 1 year", full.inShort())
        assertEquals("Asha Mary Nair", full.fullName)
        assertEquals(listOf("AN", "A", "A", ""), listOf("Asha Mary Nair", "asha", " asha@example.com ", " ").map(::initials))
        assertEquals(full, readSettings(json.encodeToString(full), json))
        assertEquals("", Settings().inShort())
    }

    @Test
    fun `the floating pilot stays on the screen and rests at a side`() {
        assertEquals(listOf(0, 300, 40), listOf(FloatRules.inside(-50, 100, 400), FloatRules.inside(999, 100, 400), FloatRules.inside(40, 100, 400)))
        assertEquals("wider than the screen", 0, FloatRules.inside(30, 500, 400))
        assertEquals(listOf(0, 300), listOf(FloatRules.side(120, 100, 400), FloatRules.side(180, 100, 400)))
    }

    @Test
    fun `every line of work has something to suggest`() {
        (Profession.entries - Profession.OTHER).forEach {
            assertTrue(it.name, it.titles.size >= 3 && it.skills.size >= 7 && it.skills.distinct() == it.skills)
            it.skills.forEach { skill -> assertTrue(skill, TextMatch.contains("We need $skill here", skill)) }
        }
        assertNull(Profession.of("gone"))
    }

    @Test
    fun `settings of 2_2 are kept, whatever 3_0 no longer knows`() {
        val s = readSettings(
            """{"running":true,"intervalMinutes":30,"applyLimit":5,"practice":true,"byHand":true,"startWith":"ONE_APP","applyOne":"NAUKRI","ownLists":true,"jobsSite":"INDEED",
                "gmailAddress":"a@b.c","filter":{"days":1,"places":["Kerala"]},"requirements":{"skills":[{"name":"Java"},{"name":"Git","support":true}],"years":3}}""", json,
        )
        assertEquals(listOf(Skill("Java"), Skill("Git", support = true)), s.requirements.skills)
        assertEquals(listOf(3, "a@b.c", Source.INDEED, JobFilter(1, setOf("Kerala")), false), listOf(s.requirements.years, s.gmailAddress, s.jobsSite, s.filter, s.guiding))
        assertTrue(firstSettings().guiding)
    }

    @Test
    fun `only a new install sees the guide, until it is finished`() {
        assertTrue(readSettings(json.encodeToString(firstSettings().copy(guideStep = 3)), json).let { it.guiding && it.guideStep == 3 })
        assertFalse(readSettings(json.encodeToString(firstSettings().copy(guiding = false)), json).guiding)
        assertFalse(readSettings("""{"ownLists":true,"practice":true}""", json).guiding)
        // An update drops the minimum number of skills and keeps the rest.
        val kept = readSettings("""{"ownLists":true,"requirements":{"skills":[{"name":"Java","mustHave":true}],"minSkills":3,"years":4}}""", json).requirements
        assertEquals(listOf(Skill("Java")), kept.skills)
        assertEquals(4, kept.years)
    }

    @Test
    fun `a hunt reads only the ticked portals`() {
        val s = Settings(disabledSources = Source.entries.toSet() - setOf(Source.NAUKRI, Source.INDEED, Source.GLASSDOOR))
        val three = setOf(Source.NAUKRI, Source.INDEED, Source.GLASSDOOR)
        assertEquals("nothing ticked means all", three, s.hunted)
        val two = s.tick(Source.GLASSDOOR, on = false)
        assertEquals(setOf(Source.NAUKRI, Source.INDEED), two.hunted)
        assertEquals("the choice is kept", two, json.decodeFromString<Settings>(json.encodeToString(two)))
        assertEquals(three, two.tick(Source.GLASSDOOR, on = true).hunted)
        assertTrue("all again needs no list", two.tick(Source.GLASSDOOR, on = true).huntPick.isEmpty())
        assertEquals("the last one unticked means all", three, two.tick(Source.NAUKRI, false).tick(Source.INDEED, false).hunted)
        assertEquals("a portal switched off is not hunted", setOf(Source.INDEED), two.switch(Source.NAUKRI, false).hunted)
        assertEquals("Naukri and Indeed", HuntProgress.names(two.huntPick))
        assertEquals("Naukri, Indeed and Glassdoor", HuntProgress.names(three))
        val v = listOf(
            Source.INDEED to Verdict(Match.YES), Source.INDEED to Verdict(Match.NOT_SHOWN),
            Source.INDEED to Verdict(Match.NO), Source.NAUKRI to Verdict(Match.YES),
        )
        assertEquals(mapOf(Source.INDEED to Found(3, 1, 1), Source.NAUKRI to Found(1, 1, 0)), Found.of(v))
    }

    @Test
    fun `effort reads the newest share of each site, highest first`() {
        val all = alerts(Source.INDEED, 50) + alerts(Source.NAUKRI, 50) + alerts(Source.GLASSDOOR, 3) + alerts(Source.LINKEDIN, 5)
        val effort = mapOf(Source.NAUKRI to 78, Source.INDEED to 58, Source.GLASSDOOR to 100, Source.LINKEDIN to 0)
        assertEquals(
            alerts(Source.GLASSDOOR, 3) + alerts(Source.NAUKRI, 39) + alerts(Source.INDEED, 29),
            pick(all, effort),
        )
    }

    @Test
    fun `no priority reads everything unread, in order`() {
        val all = alerts(Source.INDEED, 2) + alerts(Source.NAUKRI, 2)
        assertEquals(all.drop(1), pick(all, null, seen = setOf(all[0])))
    }

    @Test
    fun `raising the effort picks up the emails left out before`() {
        val all = alerts(Source.INDEED, 10)
        val first = pick(all, mapOf(Source.INDEED to 50)).toSet()
        assertEquals(5, first.size)
        assertTrue(pick(all, mapOf(Source.INDEED to 50), first).isEmpty())
        assertTrue(pick(all, mapOf(Source.INDEED to 20), first).isEmpty())
        assertEquals(all.drop(5), pick(all, mapOf(Source.INDEED to 100), first))
    }

    @Test
    fun `a saved Gmail folder is shown as the right choice`() {
        assertEquals(MailFolder.INBOX, MailFolder.of(Settings().gmailFolder))
        assertEquals(MailFolder.INBOX, MailFolder.of("inbox"))
        assertEquals("typed by hand in 3.3", MailFolder.ALL, MailFolder.of(" [Gmail]/All Mail"))
        assertEquals(MailFolder.OTHER, MailFolder.of("Jobs/Naukri"))
        assertEquals("a label may be called like the choice", MailFolder.OTHER, MailFolder.of("All Mail"))
        assertTrue("Show in IMAP" in FolderMissing("[Gmail]/All Mail").message.orEmpty())
        assertTrue("Jobs" in FolderMissing("Jobs").message.orEmpty())
    }
}
