package com.jobpilot

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** A resume, or a cover [letter], that the user added. The file itself is in JobPilot's private folder, under [id]. [usedAt] puts it first in the file picker. */
@Serializable
data class Resume(val id: String, val name: String, val type: String, val size: Long, val usedAt: Long, val letter: Boolean = false)

/** What JobPilot accepts as a resume or cover letter: rules only, so they can be tested. */
object ResumeRules {
    const val PDF = "application/pdf"
    const val DOC = "application/msword"
    const val DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    val TYPES = listOf(PDF, DOC, DOCX)
    const val MAX_BYTES = 10L * 1024 * 1024
    /** For resumes, and again for cover letters. */
    const val MAX_COUNT = 5
    private const val MAX_NAME = 80

    /** The type of a file by its first bytes, because its name alone proves nothing. Null when it is no resume format. */
    fun typeOf(head: ByteArray, name: String): String? = when {
        head.startsWith(0x25, 0x50, 0x44, 0x46) -> PDF
        head.startsWith(0x50, 0x4B, 0x03, 0x04) && name.endsWith(".docx", ignoreCase = true) -> DOCX
        head.startsWith(0xD0, 0xCF, 0x11, 0xE0) && name.endsWith(".doc", ignoreCase = true) -> DOC
        else -> null
    }

    /** A name that is safe to show and that ends as its [type] should, because job sites look at the ending. */
    fun cleanName(name: String, type: String, letter: Boolean = false): String {
        val ending = when (type) { PDF -> ".pdf"; DOC -> ".doc"; else -> ".docx" }
        val base = name.substringAfterLast('/').substringAfterLast('\\').filterNot { it.isISOControl() }.trim()
            .let { if (it.endsWith(ending, ignoreCase = true)) it.dropLast(ending.length) else it }.trim().take(MAX_NAME)
        return base.ifEmpty { if (letter) "Cover letter" else "Resume" } + ending
    }

    fun size(bytes: Long): String = if (bytes < 1024 * 1024) "${(bytes / 1024).coerceAtLeast(1)} KB" else "${bytes * 10 / (1024 * 1024) / 10.0} MB"

    private fun ByteArray.startsWith(vararg bytes: Int) = size >= bytes.size && bytes.indices.all { this[it] == bytes[it].toByte() }
}

/** Keeps the user's resumes and cover letters. Other apps get one only when the user picks it in Android's file picker, see [ResumeProvider]. */
class ResumeStore(private val context: Context, private val store: SettingsStore) {
    private val folder get() = File(context.filesDir, "resumes")
    private val authority = "${context.packageName}.resumes"

    fun all(): List<Resume> = store.settings.value.resumes

    /** The file of a resume the user still has. An unknown [id] leads nowhere, so no other file can be asked for. */
    fun file(id: String): File? = all().firstOrNull { it.id == id }?.let { File(folder, it.id) }?.takeIf { it.isFile }

    fun uri(id: String): Uri = DocumentsContract.buildDocumentUri(authority, id)

    /** Copies the file behind [from]. Returns what went wrong, in words for the user, or null when it worked. */
    suspend fun add(from: Uri, letter: Boolean): String? = withContext(Dispatchers.IO) {
        if (store.settings.value.files(letter).size >= ResumeRules.MAX_COUNT) return@withContext "You can keep ${ResumeRules.MAX_COUNT}. Remove one first."
        val id = UUID.randomUUID().toString()
        val target = File(folder, id)
        var kept = false
        try {
            folder.mkdirs()
            val given = context.contentResolver.query(from, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
            val input = context.contentResolver.openInputStream(from) ?: return@withContext UNREADABLE
            val size = input.use { source -> target.outputStream().use { copy(source, it) } } ?: return@withContext "This file is larger than 10 MB. Job sites want a smaller one."
            val head = target.inputStream().use { file -> ByteArray(4).let { it.copyOf(file.read(it).coerceAtLeast(0)) } }
            val type = ResumeRules.typeOf(head, given) ?: return@withContext "This is not a PDF or Word file."
            store.update { it.copy(resumes = it.resumes + Resume(id, ResumeRules.cleanName(given, type, letter), type, size, System.currentTimeMillis(), letter)) }
            kept = true
            changed()
            null
        } catch (_: IOException) {
            UNREADABLE
        } catch (_: SecurityException) {
            UNREADABLE
        } finally {
            if (!kept) target.delete()
        }
    }

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        val file = file(id)
        store.update { s -> s.copy(resumes = s.resumes.filterNot { it.id == id }) }
        file?.delete()
        changed()
    }

    /** Makes [id] the newest file, so it is at the top of the file picker's recent files. */
    fun bringUp(id: String) {
        val now = System.currentTimeMillis()
        store.update { s -> s.copy(resumes = s.resumes.map { if (it.id == id) it.copy(usedAt = now) else it }) }
        changed()
    }

    private fun changed() {
        context.contentResolver.notifyChange(DocumentsContract.buildRootsUri(authority), null)
        context.contentResolver.notifyChange(DocumentsContract.buildRecentDocumentsUri(authority, ResumeProvider.ROOT), null)
        context.contentResolver.notifyChange(DocumentsContract.buildChildDocumentsUri(authority, ResumeProvider.ROOT), null)
    }

    /** The number of bytes copied, or null when there are too many. */
    private fun copy(from: java.io.InputStream, to: java.io.OutputStream): Long? {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = from.read(buffer)
            if (n < 0) return total
            total += n
            if (total > ResumeRules.MAX_BYTES) return null
            to.write(buffer, 0, n)
        }
    }

    private companion object {
        const val UNREADABLE = "JobPilot could not read this file. Download it to the phone first, then try again."
    }
}
