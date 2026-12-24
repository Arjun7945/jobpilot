package com.jobpilot

import java.net.URI
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

/** Turns one job-alert email into jobs. Each site has its own fixed layout. */
object AlertParser {
    /** These send a clean text version; the others only have HTML. */
    fun usesPlainText(source: Source) = source == Source.INDEED || source == Source.LINKEDIN || source == Source.CUTSHORT

    fun parse(source: Source, body: String, receivedAt: Long): List<ParsedJob> = when (source) {
        Source.INDEED -> indeed(body, receivedAt)
        Source.LINKEDIN -> linkedIn(body, receivedAt)
        Source.NAUKRI -> naukri(body, receivedAt)
        Source.GLASSDOOR -> glassdoor(body, receivedAt)
        Source.FOUNDIT -> foundit(body, receivedAt)
        Source.CUTSHORT -> cutshort(body, receivedAt)
        Source.INSTAHYRE -> instahyre(body, receivedAt)
        Source.CAREERS -> careers(body, receivedAt)
    }.distinctBy { it.key }

    private val indeedKey = Regex("""[?&]jk=([0-9a-f]{8,32})\b""")
    private val money = Regex("""[₹$€£]\s?\d""")

    private fun indeed(body: String, receivedAt: Long): List<ParsedJob> = blocks(body).mapNotNull { block ->
        if (block.size < 3) return@mapNotNull null
        val link = trusted(Source.INDEED, block.last()) ?: return@mapNotNull null
        val key = indeedKey.find(block.last())?.groupValues?.get(1) ?: return@mapNotNull null
        val (title, employer) = block
        val rest = block.subList(2, block.size - 1)
        val salary = rest.firstOrNull { it.length < 60 && money.containsMatchIn(it) }.orEmpty()
        val snippet = rest.filter {
            it != salary && !it.equals("Easily apply", true) && JobText.postedAt(it, receivedAt) == null
        }.joinToString(" ")
        ParsedJob(
            source = Source.INDEED, key = key, title = title,
            company = employer.substringBeforeLast(" - "),
            location = employer.substringAfterLast(" - ", ""),
            // The emailed link carries personal tokens, so keep only the public job page.
            url = "https://${link.host}/viewjob?jk=$key",
            applyType = if (rest.any { it.equals("Easily apply", true) }) ApplyType.EASY else ApplyType.WEBSITE,
            postedAt = rest.firstNotNullOfOrNull { JobText.postedAt(it, receivedAt) } ?: receivedAt,
            salary = salary, snippet = snippet, experience = JobText.experience("$title $snippet"),
        )
    }

    private val linkedInKey = Regex("""/jobs/view/(\d+)""")

    private fun linkedIn(body: String, receivedAt: Long): List<ParsedJob> {
        val jobs = mutableListOf<ParsedJob>()
        val pending = mutableListOf<String>()
        for (line in body.lines().map(::tidy)) {
            val url = line.indexOf("https://").takeIf { it >= 0 }?.let(line::substring)
            when {
                url != null -> {
                    val key = linkedInKey.find(url)?.groupValues?.get(1)
                    val card = blocks(pending.joinToString("\n")).firstOrNull { it.size >= 3 }
                    if (key != null && card != null && trusted(Source.LINKEDIN, url) != null) {
                        jobs += ParsedJob(
                            source = Source.LINKEDIN, key = key,
                            title = card[0], company = card[1], location = card[2],
                            url = "https://www.linkedin.com/jobs/view/$key/",
                            applyType = ApplyType.WEBSITE, postedAt = receivedAt,
                            experience = JobText.experience(card[0]),
                        )
                    }
                    pending.clear()
                }
                line.startsWith("-----") -> pending.clear()
                else -> pending += line
            }
        }
        return jobs
    }

    private val naukriSlug = Regex("""/job-listings-.*?(?:-(\d{1,2})-to-(\d{1,2})-years)?-(\d{6,})$""")
    private val rating = Regex("""\d(\.\d)?""")

    private fun naukri(body: String, receivedAt: Long): List<ParsedJob> =
        cards(Source.NAUKRI, body) { it.path.orEmpty() == "/jd" || "/job-listings-" in it.path.orEmpty() }
            .mapNotNull { (card, link) ->
                // Text before the title is only the company's logo letter.
                val title = card.select("a[href]").drop(1).map { tidy(it.text()) }.firstOrNull { it.isNotEmpty() }
                    ?: return@mapNotNull null
                val details = textLines(card).dropWhile { it != title }.drop(1).filterNot(rating::matches)
                val company = details.getOrNull(0) ?: return@mapNotNull null
                val slug = naukriSlug.find(link.path.orEmpty())?.groupValues
                val snippet = details.drop(2).joinToString(" · ")
                ParsedJob(
                    source = Source.NAUKRI,
                    key = slug?.get(3) ?: "$title|$company".lowercase(),
                    title = title, company = company, location = details.getOrNull(1).orEmpty(),
                    url = link.toString(),
                    applyType = ApplyType.UNSURE, // Naukri's emails never say how to apply.
                    postedAt = receivedAt, snippet = snippet,
                    experience = slug?.takeIf { it[1].isNotEmpty() }?.let { Experience(it[1].toInt(), it[2].toInt()) }
                        ?: JobText.experience("$title $snippet"),
                )
            }

    private val glassdoorKey = Regex("""[?&]jobListingId=(\d+)""")

    private fun glassdoor(body: String, receivedAt: Long): List<ParsedJob> =
        cards(Source.GLASSDOOR, body) { it.path.orEmpty().endsWith("/jobListing.htm") }.mapNotNull { (card, link) ->
            val key = glassdoorKey.find(link.toString())?.groupValues?.get(1) ?: return@mapNotNull null
            val lines = textLines(card).filterNot { "★" in it }
            if (lines.size < 3) return@mapNotNull null
            val rest = lines.drop(3)
            ParsedJob(
                source = Source.GLASSDOOR, key = key,
                company = lines[0], title = lines[1], location = lines[2], url = link.toString(),
                applyType = if (rest.any { it.equals("Easy Apply", true) }) ApplyType.EASY else ApplyType.WEBSITE,
                postedAt = rest.firstNotNullOfOrNull { JobText.postedAt(it, receivedAt) } ?: receivedAt,
                salary = rest.firstOrNull(money::containsMatchIn).orEmpty(),
                experience = JobText.experience(lines[1]),
            )
        }

    private val founditKey = Regex("""(?:^|return_url=https://(?:www\.)?foundit\.in)/job/(\d+)""")
    private val founditOffer = Regex("""match for our .+? at (.+?)\.\s""")

    /** Either a list of jobs or an invitation to a single one. */
    private fun foundit(html: String, receivedAt: Long): List<ParsedJob> {
        val page = Jsoup.parse(html)
        val links = page.select("a[href]").mapNotNull { a ->
            val link = trusted(Source.FOUNDIT, a.attr("href")) ?: return@mapNotNull null
            // The link signs the user in and then goes on to the job. Only the job's number is taken from it.
            val key = founditKey.find(link.path.orEmpty()) ?: founditKey.find(link.query.orEmpty())
            key?.let { a to it.groupValues[1] }
        }
        fun job(key: String, title: String, company: String, location: String, snippet: String = "", experience: String = "") = ParsedJob(
            source = Source.FOUNDIT, key = key, title = title, company = company, location = location, url = "https://www.foundit.in/job/$key",
            applyType = ApplyType.UNSURE, postedAt = receivedAt, snippet = snippet, experience = JobText.experience("$title $experience"),
        )
        val lines = textLines(page.body())
        fun labelled(label: String) = lines.indexOf(label).takeIf { it >= 0 }?.let { lines.getOrNull(it + 1) }.orEmpty()
        val offered = labelled("Job Title:")
        if (offered.isNotEmpty()) return links.take(1).map { (_, key) ->
            job(
                key, offered, founditOffer.find(tidy(page.text()))?.groupValues?.get(1).orEmpty(),
                labelled("Location:").split(", ").distinct().joinToString(), labelled("Skills Required:"), labelled("Experience:"),
            )
        }
        return links.mapNotNull { (a, key) ->
            val title = tidy(a.text()).ifEmpty { return@mapNotNull null }
            // The smallest part of the page that holds more than the title is this job's card.
            val card = a.parents().firstNotNullOfOrNull { part -> textLines(part).dropWhile { it != title }.takeIf { it.size >= 3 } } ?: return@mapNotNull null
            job(key, title, card[1], card[2])
        }
    }

    private val cutshortHead = Regex("""^\d+\. (.+) at (.+?) \| (.+)$""")
    private val cutshortKey = Regex("""^/job/.+-([A-Za-z0-9]{6,12})$""")
    private val lakhs = Regex("""₹\s*([\d.]+)\s*-\s*([\d.]+)\s*LPA""")

    private fun cutshort(body: String, receivedAt: Long): List<ParsedJob> = blocks(body).mapNotNull { all ->
        // The first job follows its heading without a blank line.
        val block = all.dropWhile { !cutshortHead.matches(it) }
        val (title, company, facts) = cutshortHead.find(block.firstOrNull().orEmpty())?.destructured ?: return@mapNotNull null
        val link = block.firstOrNull { it.startsWith("Apply: ") }?.let { trusted(Source.CUTSHORT, it.removePrefix("Apply: ")) } ?: return@mapNotNull null
        val key = cutshortKey.find(link.path.orEmpty())?.groupValues?.get(1) ?: return@mapNotNull null
        val parts = facts.replace("&nbsp;", " ").split("•").map(::tidy)
        ParsedJob(
            source = Source.CUTSHORT, key = key, title = title, company = company, location = parts.first(), url = "https://${link.host}${link.rawPath}",
            applyType = ApplyType.UNSURE, postedAt = receivedAt,
            salary = parts.firstOrNull { "₹" in it }.orEmpty().replace(lakhs, "₹$1L - ₹$2L"),
            snippet = block.drop(1).filterNot { it.startsWith("Apply: ") }.joinToString(" "),
            experience = parts.firstNotNullOfOrNull(JobText::experience),
        )
    }

    private val instahyreJob = Regex("""instahyre\.com(?:%2F|/)job-(\d+)-([a-z0-9-]+)""", RegexOption.IGNORE_CASE)

    /** Title, company and place stand only in a picture and in the link: "android-developer-at-some-company-mumbai-thane". */
    private fun instahyre(html: String, receivedAt: Long): List<ParsedJob> = Jsoup.parse(html).select("a[href]")
        .filter { trusted(Source.INSTAHYRE, it.attr("href")) != null }
        .mapNotNull { a -> instahyreJob.find(a.attr("href"))?.let { Triple(it.groupValues[1], it.groupValues[2].trim('-'), tidy(a.text().replace("Apply here", " "))) } }
        .groupBy { it.first }.mapNotNull { (key, found) ->
            val slug = found.first().second
            val employer = slug.substringAfter("-at-", "").split('-').filter { it.isNotEmpty() }
            if (employer.isEmpty()) return@mapNotNull null
            val (company, place) = Places.splitEnd(employer)
            val title = named(slug.substringBefore("-at-").split('-'))
            val snippet = found.map { it.third }.maxBy { it.length }
            ParsedJob(
                source = Source.INSTAHYRE, key = key, title = title, company = named(company), location = place, url = "https://www.instahyre.com/job-$key-$slug/",
                applyType = ApplyType.UNSURE, postedAt = receivedAt, snippet = snippet, experience = JobText.experience(snippet),
            )
        }

    private fun named(words: List<String>) = words.filter { it.isNotEmpty() }.joinToString(" ") { it.replaceFirstChar(Char::uppercase) }

    private val careersKey = Regex("""^/job/.+/([\w-]*\d[\w-]*)/?$""")
    private val careersPlace = Regex("""^(.+) - ([^-]+, [A-Z]{2}(?:, .*)?)$""")
    private val careersName = Regex("""joined the (.+?) Talent Community""")
    private val website = Regex("""^(?:[a-z0-9-]+\.)+[a-z]{2,}$""")

    /** "Java Developer - Chennai (ex Madras), IN". Some companies leave the place out. */
    private fun careers(html: String, receivedAt: Long): List<ParsedJob> {
        val page = Jsoup.parse(html)
        val name = careersName.find(tidy(page.text()))?.groupValues?.get(1)
        return page.select("a.agentjoblink[href]").mapNotNull { a ->
            val link = address(a.attr("href")) ?: return@mapNotNull null
            val host = link.host.lowercase()
            val key = careersKey.find(link.path.orEmpty())?.groupValues?.get(1)
            val text = tidy(a.text())
            if (key == null || text.isEmpty() || !website.matches(host)) return@mapNotNull null
            val (title, place) = careersPlace.find(text)?.destructured?.let { (t, p) -> t to p } ?: (text to "")
            ParsedJob(
                source = Source.CAREERS, key = "$host/$key", title = title, company = name ?: named(listOf(host.split('.').let { it[it.size - 2] })), location = place,
                url = "https://$host${link.rawPath}", applyType = ApplyType.WEBSITE, postedAt = receivedAt, experience = JobText.experience(title),
            )
        }
    }

    /** Outermost links that point at a job; each one wraps that job's whole card. */
    private fun cards(source: Source, html: String, isJob: (URI) -> Boolean): List<Pair<Element, URI>> {
        fun jobLink(a: Element) = trusted(source, a.attr("href"))?.takeIf(isJob)
        return Jsoup.parse(html).select("a[href]").mapNotNull { a ->
            val link = jobLink(a) ?: return@mapNotNull null
            if (a.parents().any { it.tagName() == "a" && jobLink(it) != null }) null else a to link
        }
    }

    private fun textLines(card: Element): List<String> {
        val lines = mutableListOf<String>()
        card.forEachNode { node -> if (node is TextNode) tidy(node.text()).takeIf(String::isNotEmpty)?.let(lines::add) }
        return lines
    }

    private fun blocks(text: String): List<List<String>> {
        val blocks = mutableListOf(mutableListOf<String>())
        for (line in text.lines().map(::tidy)) {
            if (line.isNotEmpty()) blocks.last() += line else blocks += mutableListOf<String>()
        }
        return blocks.filter { it.isNotEmpty() }
    }

    private fun tidy(s: String) = s.replace(Regex("""[\u00A0\u200B-\u200F\u034F\uFEFF\s]+"""), " ").trim()

    /** The link, only if it is https and really belongs to [source]. Email content is untrusted. */
    private fun trusted(source: Source, url: String): URI? =
        address(url)?.takeIf { uri -> source.linkHosts.any { uri.host.equals(it, true) || uri.host.endsWith(".$it", true) } }

    private fun address(url: String): URI? {
        val escaped = url.trim().replace("^", "%5E").replace(" ", "%20").replace("|", "%7C")
        return runCatching { URI(escaped) }.getOrNull()?.takeIf { it.host != null && it.scheme.equals("https", true) && it.userInfo == null }
    }
}
