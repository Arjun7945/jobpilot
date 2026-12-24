package com.jobpilot

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import java.io.FileNotFoundException

/**
 * Shows the user's resumes and cover letters in Android's own file picker, as "JobPilot" and among the recent files. Only that picker may ask
 * here (the manifest demands a permission that apps cannot get), and a job site receives just the file the user taps.
 * Nothing can be changed from outside.
 */
class ResumeProvider : DocumentsProvider() {
    // Android creates this object before the app itself is ready, so the app is asked for only when needed.
    private val app get() = requireNotNull(context).applicationContext as JobPilotApp

    override fun onCreate() = true

    /** Without a file JobPilot is not listed at all. */
    override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(projection ?: ROOT_COLUMNS).apply {
        if (app.resumes.all().isEmpty()) return@apply
        newRow().add(Root.COLUMN_ROOT_ID, ROOT).add(Root.COLUMN_DOCUMENT_ID, ROOT).add(Root.COLUMN_TITLE, app.applicationInfo.loadLabel(app.packageManager))
            .add(Root.COLUMN_SUMMARY, "Resumes and cover letters").add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
            .add(Root.COLUMN_FLAGS, Root.FLAG_LOCAL_ONLY or Root.FLAG_SUPPORTS_RECENTS).add(Root.COLUMN_MIME_TYPES, ResumeRules.TYPES.joinToString("\n"))
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor = MatrixCursor(projection ?: COLUMNS).apply {
        if (documentId == ROOT) {
            newRow().add(Document.COLUMN_DOCUMENT_ID, ROOT).add(Document.COLUMN_DISPLAY_NAME, "My files")
                .add(Document.COLUMN_MIME_TYPE, Document.MIME_TYPE_DIR).add(Document.COLUMN_FLAGS, 0)
        } else addResume(app.resumes.all().firstOrNull { it.id == documentId } ?: throw FileNotFoundException("No such resume"))
    }

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor {
        if (parentDocumentId != ROOT) throw FileNotFoundException("No such folder")
        return newestFirst(projection)
    }

    override fun queryRecentDocuments(rootId: String, projection: Array<out String>?): Cursor = newestFirst(projection)

    override fun getDocumentType(documentId: String): String =
        if (documentId == ROOT) Document.MIME_TYPE_DIR else app.resumes.all().firstOrNull { it.id == documentId }?.type ?: throw FileNotFoundException("No such resume")

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Resumes can only be read")
        return ParcelFileDescriptor.open(app.resumes.file(documentId) ?: throw FileNotFoundException("No such resume"), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun newestFirst(projection: Array<out String>?) = MatrixCursor(projection ?: COLUMNS).apply {
        app.resumes.all().sortedByDescending { it.usedAt }.forEach { addResume(it) }
    }

    private fun MatrixCursor.addResume(resume: Resume) {
        newRow().add(Document.COLUMN_DOCUMENT_ID, resume.id).add(Document.COLUMN_DISPLAY_NAME, resume.name).add(Document.COLUMN_MIME_TYPE, resume.type)
            .add(Document.COLUMN_SIZE, resume.size).add(Document.COLUMN_LAST_MODIFIED, resume.usedAt).add(Document.COLUMN_FLAGS, 0)
    }

    companion object {
        const val ROOT = "resumes"
        private val ROOT_COLUMNS = arrayOf(
            Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_SUMMARY, Root.COLUMN_ICON, Root.COLUMN_FLAGS, Root.COLUMN_MIME_TYPES,
        )
        private val COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
        )
    }
}
