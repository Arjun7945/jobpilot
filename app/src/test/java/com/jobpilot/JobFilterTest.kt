package com.jobpilot

import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JobFilterTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.parse("2026-12-22")
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private fun job(location: String = "Pune", daysAgo: Long = 0, hour: Int = 9) = JobItem(
        JobEntity(
            "$location$daysAgo$hour", Source.INDEED, "Java Developer", "Acme", location, "u", ApplyType.EASY,
            today.minusDays(daysAgo).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli(), "", "", null, null, "f", 0,
        ),
        Verdict(Match.YES),
    )

    private fun JobFilter.passes(item: JobItem) = apply(listOf(item), today, zone).items.isNotEmpty()

    @Test
    fun `posted within counts calendar days`() {
        val day = JobFilter(days = 1)
        assertTrue(day.passes(job(daysAgo = 0, hour = 0)))
        assertTrue("yesterday early", day.passes(job(daysAgo = 1, hour = 0)))
        assertFalse(day.passes(job(daysAgo = 2, hour = 23)))
        assertFalse("the reported ones", day.passes(job(daysAgo = 10)) || day.passes(job(daysAgo = 12)))
        JobFilter.PERIODS.forEach { (n, name) ->
            assertTrue(name, JobFilter(days = n).passes(job(daysAgo = n.toLong())))
            assertFalse(name, JobFilter(days = n).passes(job(daysAgo = n + 1L)))
        }
        assertTrue(JobFilter().passes(job(daysAgo = 300)))
    }

    @Test
    fun `today starts at midnight`() {
        val now = JobFilter(days = 0)
        assertTrue(now.passes(job(daysAgo = 0, hour = 0)))
        assertFalse("late yesterday, though less than 24 hours ago", now.passes(job(daysAgo = 1, hour = 23)))
        assertEquals("Today", now.describe())
        assertTrue(now.on)
        fun at(days: Long, hour: Int) = today.minusDays(days).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(at(0, 0), JobFilter.startOf(0, today, zone))
        assertEquals(at(2, 0), JobFilter.startOf(2, today, zone))
        assertEquals(listOf(0L, 1L, 0L), listOf(at(0, 1), at(1, 23), at(0, 9)).map { JobFilter.daysAgo(it, at(0, 8), zone) })
    }

    @Test
    fun `the days chosen in Settings count for the hunt and the lists`() {
        val s = Settings(filter = JobFilter(places = setOf("Kerala"))).withDays(0)
        assertEquals(listOf(0, JobFilter(0, setOf("Kerala"))), listOf(s.lookBackDays, s.filter))
        assertEquals("kept", s, json.decodeFromString<Settings>(json.encodeToString(s)))
        assertEquals("an update changes nothing by itself", listOf(3, null), Settings().run { listOf(lookBackDays, filter.days) })
    }

    @Test
    fun `a hunt without jobs says why`() {
        val none = LastCheck(0, sites = setOf(Source.INDEED))
        assertEquals("a first hunt has no hunt before it", "This email has no alerts from Indeed in the days you chose.", none.nothingNew)
        assertEquals("This email has no alerts in the days you chose.", LastCheck(0).nothingNew)
        assertEquals("No new alert emails since the hunt before.", none.copy(coverage = mapOf(Source.INDEED to Coverage(4, 4))).nothingNew)
        assertEquals("No new jobs in 2 new emails.", none.copy(emailsRead = 2, coverage = mapOf(Source.INDEED to Coverage(2, 2))).nothingNew)
    }

    @Test
    fun `a state finds its cities and older spellings`() {
        val kerala = JobFilter(places = setOf("Kerala"), remote = false)
        listOf("Kochi, Kerala", "Kochi", "Cochin", "Palakkad", "Palakkad District, Kerala", "Trivandrum", "Technopark, Thiruvananthapuram", "KERALA", "Hybrid work in Kochi")
            .forEach { assertTrue(it, kerala.passes(job(it))) }
        listOf("Bengaluru, Karnataka", "Bangalore", "Pune", "Remote", "India", "").forEach { assertFalse(it, kerala.passes(job(it))) }
        assertTrue(JobFilter(places = setOf("Telangana")).passes(job("Hyderābād")))
        assertTrue(JobFilter(places = setOf("Karnataka")).passes(job("Bangalore City, Bengaluru, Karnataka")))
        assertTrue(JobFilter(places = setOf("Tamil Nadu")).passes(job("Sholinganallur, Chennai, Tamil Nadu")))
        assertTrue(JobFilter(places = setOf("Haryana")).passes(job("Gurgaon")))
    }

    @Test
    fun `cities of the same name are told apart when the job names the state`() {
        val cg = JobFilter(places = setOf("Bilaspur, Chhattisgarh"))
        val hp = JobFilter(places = setOf("Bilaspur, Himachal Pradesh"))
        assertTrue(cg.passes(job("Bilaspur, Chhattisgarh")))
        assertFalse(hp.passes(job("Bilaspur, Chhattisgarh")))
        assertTrue("without a state it may be either", cg.passes(job("Bilaspur")) && hp.passes(job("Bilaspur")))
        val kochi = JobFilter(places = setOf("Kochi, Kerala"))
        assertTrue(kochi.passes(job("Cochin")))
        assertFalse(kochi.passes(job("Thrissur, Kerala")))
    }

    @Test
    fun `remote and unclear places`() {
        val kerala = JobFilter(places = setOf("Kerala"))
        assertTrue(kerala.passes(job("Remote")))
        assertTrue(kerala.passes(job("Remote in Bengaluru, Karnataka")))
        assertFalse(kerala.copy(remote = false).passes(job("Remote")))
        val mixed = listOf(job("India"), job(""), job("Kochi"), job("Pune"), job("India", daysAgo = 9))
        val some = kerala.copy(days = 7).apply(mixed, today, zone)
        assertEquals(listOf("Kochi"), some.items.map { it.job.location })
        assertEquals("only those recent enough", 2, some.noPlace)
        assertEquals(listOf("India", "", "Kochi"), kerala.copy(days = 7, unclear = true).apply(mixed, today, zone).items.map { it.job.location })
    }

    @Test
    fun `the places are complete and the filter describes itself`() {
        assertEquals(36, Places.states.size)
        assertTrue(Places.states.values.flatten().size > 300)
        Places.states.forEach { (state, cities) ->
            assertEquals(state, cities.size, cities.distinct().size)
            assertTrue(state, Places.matches(state, setOf(state)))
            cities.forEach { assertTrue("$it in $state", Places.matches("$it, $state", setOf(state)) && Places.matches("$it, $state", setOf("$it, $state"))) }
        }
        assertEquals("1 day, Kerala, remote too", JobFilter(days = 1, places = setOf("Kerala")).describe())
        assertFalse(JobFilter().on)
    }

    @Test
    fun `places at the end of a company's name are split off`() {
        fun split(s: String) = Places.splitEnd(s.split('-')).let { (company, place) -> company.joinToString(" ") to place }
        assertEquals("zentech info" to "Mumbai, Navi Mumbai, Thane", split("zentech-info-mumbai-navi-mumbai-thane"))
        assertEquals("pivot advisors" to "Remote", split("pivot-advisors-work-from-home"))
        assertEquals("acme" to "Bengaluru", split("acme-bangalore"))
        assertEquals("no place" to "", split("no-place"))
        assertEquals("a company named after a city keeps its name", "mumbai" to "Pune", split("mumbai-pune"))
    }

    @Test
    fun `the 2_1 settings become the filter once, and clearing it lasts`() {
        val old = """{"ownLists":true,"requirements":{"locations":["Kochi","Kerala","Cochin","Some village"],"postedWithinDays":1,"years":3}}"""
        val moved = readSettings(old, json)
        assertEquals(JobFilter(1, setOf("Kochi, Kerala", "Kerala", "Some village")), moved.filter)
        assertEquals(3, moved.requirements.years)
        assertTrue(needsSaving(old, json))
        val saved = json.encodeToString(moved)
        assertFalse(needsSaving(saved, json))
        assertEquals(moved.filter, readSettings(saved, json).filter)
        assertFalse(readSettings(json.encodeToString(moved.copy(filter = JobFilter())), json).filter.on)
        assertFalse(firstSettings().filter.on)
    }

    @Test
    fun `the hunt's progress adds up`() {
        fun jobs(prefix: String, n: Int) = List(n) { Catch("$prefix$it", "t", "c", if (it % 2 == 0) Match.YES else Match.LEFT_OUT) }
        val start = HuntProgress()
        assertEquals(HuntStage.CONNECTING, start.stage)
        assertEquals(HuntStage.LOOKING, start.connected().stage)
        val done = start.connected().reading(2).email(Source.INDEED, jobs("a", 3)).email(Source.NAUKRI, jobs("b", 2))
        assertEquals(listOf(2, 2, 5, 3), listOf(done.read, done.total, done.found, done.matches))
        assertEquals(Source.NAUKRI, done.reading)
        assertEquals("latest first", listOf("b1", "b0", "a2", "a1", "a0"), done.latest.map { it.id })
        assertEquals(30, start.reading(1).email(Source.INDEED, jobs("x", 80)).latest.size)
        assertEquals(1, start.reading(3).email(Source.INDEED, emptyList()).read)
    }
}
