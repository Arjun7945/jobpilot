package com.jobpilot

/** The sender, name and subject of an email. JobPilot does not open the email for this. */
data class Envelope(val address: String, val name: String, val subject: String)

/** Which portals send job alerts to this mailbox: how many emails each of [known] sent, and who else does that JobPilot cannot read yet. */
data class FoundAlerts(val known: Map<Source, Int>, val others: List<Pair<String, Int>>)

object AlertFinder {
    const val DAYS = 45L

    /** Words to look for in subjects on the mail server. */
    val SUBJECTS = listOf("job", "hiring", "opening", "vacanc")

    private val alert = Regex("""\b(new|latest|top|recommended|matching|fresh|your)\b.*\b(jobs?|openings?|vacanc(y|ies)|roles?|opportunities)\b|\bjobs?\b.*\b(for you|alert|posted|matching)\b|\bhiring\b""", RegexOption.IGNORE_CASE)

    /** Answers to applications, courses and reminders also speak of jobs. */
    private val other = Regex("""\b(your application|applying|applied|interview|bootcamp|course|program|profile|re:|confirm)\b""", RegexOption.IGNORE_CASE)

    fun sort(emails: List<Envelope>, senders: Map<Source, List<String>>): FoundAlerts {
        val bySource = emails.groupBy { mail -> senders.entries.firstOrNull { (_, rules) -> rules.any { GmailClient.senderMatches(mail.address, it) } }?.key }
        // A site JobPilot reads also sends other emails. Those are no portal of their own.
        val hosts = Source.entries.flatMap { it.linkHosts + it.defaultSenders.map { rule -> rule.substringAfter('@') } }
        val others = bySource[null].orEmpty()
            .filter { mail -> alert.containsMatchIn(mail.subject) && !other.containsMatchIn(mail.subject) && hosts.none { GmailClient.senderMatches(mail.address, it) } }
            .groupingBy { it.name.ifBlank { it.address.substringAfter('@') }.trim() }.eachCount()
        return FoundAlerts(
            bySource.filterKeys { it != null }.map { (source, mails) -> source!! to mails.size }.toMap(),
            others.entries.sortedByDescending { it.value }.take(8).map { it.key to it.value },
        )
    }
}
