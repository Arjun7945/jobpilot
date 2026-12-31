package com.jobpilot

import com.sun.mail.imap.IMAPFolder
import java.util.Date
import java.util.Properties
import java.util.concurrent.TimeUnit
import javax.mail.FetchProfile
import javax.mail.Folder
import javax.mail.Message
import javax.mail.MessagingException
import javax.mail.Multipart
import javax.mail.Part
import javax.mail.Session
import javax.mail.Store
import javax.mail.UIDFolder
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import javax.mail.search.AndTerm
import javax.mail.search.ComparisonTerm
import javax.mail.search.FromStringTerm
import javax.mail.search.OrTerm
import javax.mail.search.ReceivedDateTerm
import javax.mail.search.SearchTerm
import javax.mail.search.SubjectTerm

class AlertEmail(val messageId: String, val source: Source, val receivedAt: Long, val body: String)

class FolderMissing(name: String) : Exception(
    if (MailFolder.of(name) == MailFolder.ALL) "Gmail does not show All Mail to other apps. On a computer, open Gmail Settings > Labels and tick Show in IMAP for All Mail."
    else "Gmail has no folder or label named \"$name\"",
)

/** Where to look for alerts. [folder] is the name kept in the settings; null means a label the user types. */
enum class MailFolder(val label: String, val folder: String?) {
    INBOX("Inbox", "INBOX"), ALL("All Mail", "[Gmail]/All Mail"), OTHER("Other label", null);

    companion object {
        fun of(name: String): MailFolder = entries.firstOrNull { it.folder.equals(name.trim(), ignoreCase = true) } ?: OTHER
    }
}

/** Reads job-alert emails over IMAP. The folder is opened read-only, so nothing in Gmail changes. */
class GmailClient(private val address: String, private val password: String) {

    /** Signs in and returns the user's own name, as it stands on the emails they sent. Null when there is none to see. */
    fun signIn(): String? = connect { store ->
        try {
            ownName(store)
        } catch (_: MessagingException) {
            null // The sign-in worked, and that is what counts. The name is only for show.
        }
    }

    /** Reads who the latest sent emails are from: that line only, not their text or to whom they went. */
    private fun ownName(store: Store): String? {
        val sent = marked(store, "\\Sent") ?: return null
        sent.open(Folder.READ_ONLY)
        try {
            val count = sent.messageCount
            if (count == 0) return null
            val latest = sent.getMessages((count - NAME_FROM + 1).coerceAtLeast(1), count)
            sent.fetch(latest, FetchProfile().apply { add(FetchProfile.Item.ENVELOPE) })
            return nameOf(address, latest.reversed().mapNotNull { it.from?.firstOrNull() as? InternetAddress })
        } finally {
            if (sent.isOpen) sent.close(false)
        }
    }

    /**
     * Calls [onConnected] after signing in, [onChosen] with the number of emails to read, and [onEmail] for each unseen alert since [since], newest first within a site. [effort] limits how much
     * of each site is read; null reads everything. Returns how much of each site has been read, earlier checks included.
     */
    fun readAlerts(
        folderName: String,
        since: Date,
        senders: Map<Source, List<String>>,
        isSeen: (String) -> Boolean,
        effort: Map<Source, Int>?,
        onConnected: () -> Unit,
        onChosen: (Int) -> Unit,
        onEmail: (AlertEmail) -> Unit,
    ): Map<Source, Coverage> = connect { store ->
        onConnected()
        val folder = openFolder(store, folderName)
        try {
            val from = senders.values.flatten().map<String, SearchTerm> { FromStringTerm(it) }.toTypedArray()
            // Gmail searches by whole days, and its day may start at another hour than the phone's. So ask for one more and check the time here.
            val found = folder.search(AndTerm(ReceivedDateTerm(ComparisonTerm.GE, Date(since.time - TimeUnit.DAYS.toMillis(1))), OrTerm(from)))
            folder.fetch(found, FetchProfile().apply { add(FetchProfile.Item.ENVELOPE) })
            val alerts = found.reversed().filter { !(it.receivedDate ?: it.sentDate ?: since).before(since) }.mapNotNull { message ->
                sourceOf(message, senders)?.let { Alert(idOf(message), it, message) }
            }
            val chosen = Effort.pick(alerts, { it.source }, { isSeen(it.id) }, effort)
            onChosen(chosen.size)
            folder.fetch(
                chosen.map { it.message }.toTypedArray(),
                FetchProfile().apply { add(FetchProfile.Item.CONTENT_INFO) },
            )
            for ((id, source, message) in chosen) {
                val type = if (AlertParser.usesPlainText(source)) "text/plain" else "text/html"
                val received = message.receivedDate ?: message.sentDate ?: Date()
                onEmail(AlertEmail(id, source, received.time, textOf(message, type).orEmpty()))
            }
            val readNow = chosen.map { it.id }.toSet()
            alerts.groupBy { it.source }.mapValues { (_, all) ->
                Coverage(read = all.count { isSeen(it.id) || it.id in readNow }, total = all.size)
            }
        } finally {
            if (folder.isOpen) folder.close(false)
        }
    }

    /** The envelopes of the emails since [since] that come from one of [senders] or whose subject speaks of jobs, newest first. */
    fun envelopes(folderName: String, since: Date, senders: List<String>): List<Envelope> = connect { store ->
        val folder = openFolder(store, folderName)
        try {
            val either = senders.map<String, SearchTerm> { FromStringTerm(it) } + AlertFinder.SUBJECTS.map { SubjectTerm(it) }
            val found = folder.search(AndTerm(ReceivedDateTerm(ComparisonTerm.GE, since), OrTerm(either.toTypedArray()))).takeLast(MAX_ENVELOPES).toTypedArray()
            folder.fetch(found, FetchProfile().apply { add(FetchProfile.Item.ENVELOPE) })
            found.reversed().mapNotNull { message ->
                val from = message.from?.firstOrNull() as? InternetAddress ?: return@mapNotNull null
                Envelope(from.address.orEmpty(), from.personal.orEmpty(), message.subject.orEmpty())
            }
        } finally {
            if (folder.isOpen) folder.close(false)
        }
    }

    /** Gmail's own folders have other names in other languages, but always the same mark. */
    private fun marked(store: Store, mark: String): Folder? =
        store.defaultFolder.list("*").firstOrNull { folder -> (folder as? IMAPFolder)?.attributes.orEmpty().any { it.equals(mark, ignoreCase = true) } }

    private fun openFolder(store: Store, name: String): Folder {
        val folder = (if (MailFolder.of(name) == MailFolder.ALL) marked(store, "\\All") else null) ?: store.getFolder(name)
        if (!folder.exists()) throw FolderMissing(name)
        folder.open(Folder.READ_ONLY)
        return folder
    }

    private data class Alert(val id: String, val source: Source, val message: Message)

    private fun <T> connect(block: (Store) -> T): T {
        val props = Properties().apply {
            put("mail.imaps.ssl.checkserveridentity", "true")
            put("mail.imaps.partialfetch", "false") // One round trip per body instead of one per 16 KB.
            put("mail.imaps.connectiontimeout", "20000")
            put("mail.imaps.timeout", "30000")
            put("mail.imaps.writetimeout", "30000")
        }
        val store = Session.getInstance(props).getStore("imaps")
        try {
            store.connect("imap.gmail.com", 993, address, password)
            return block(store)
        } finally {
            if (store.isConnected) store.close()
        }
    }

    private fun idOf(message: Message): String = (message as MimeMessage).messageID
        ?: (message.folder as UIDFolder).let { "uid-${it.uidValidity}-${it.getUID(message)}" }

    /** IMAP matches sender text loosely, so check the real address before trusting the email. */
    private fun sourceOf(message: Message, senders: Map<Source, List<String>>): Source? {
        val from = (message.from?.firstOrNull() as? InternetAddress)?.address ?: return null
        return senders.entries.firstOrNull { (_, allowed) -> allowed.any { senderMatches(from, it) } }?.key
    }

    private fun textOf(part: Part, type: String): String? {
        if (part.isMimeType(type)) return part.content as? String
        val parts = part.takeIf { it.isMimeType("multipart/*") }?.content as? Multipart ?: return null
        return (0 until parts.count).firstNotNullOfOrNull { textOf(parts.getBodyPart(it), type) }
    }

    companion object {
        private const val MAX_ENVELOPES = 2000

        /** How many sent emails to look at for the user's name. */
        private const val NAME_FROM = 10

        /** The first real name that [senders] give for [address]. Gmail also lets people send from other addresses, which do not count. */
        fun nameOf(address: String, senders: List<InternetAddress>): String? = senders
            .filter { it.address.equals(address, ignoreCase = true) }.firstNotNullOfOrNull { it.personal?.trim()?.takeIf { name -> name.isNotEmpty() && '@' !in name } }

        /** [rule] is a full address or a domain; a domain also covers its subdomains. */
        fun senderMatches(address: String, rule: String): Boolean {
            val from = address.trim().lowercase()
            val wanted = rule.trim().lowercase().removePrefix("@")
            if (wanted.isEmpty()) return false
            if ('@' in wanted) return from == wanted
            val domain = from.substringAfterLast('@', "")
            return domain == wanted || domain.endsWith(".$wanted")
        }
    }
}
