package app.jotfile.notes

import android.app.Application
import android.net.Uri
import android.provider.DocumentsContract
import app.jotfile.core.note.NoteRepository
import app.jotfile.core.storage.NoteStorage
import app.jotfile.core.util.Clock
import app.jotfile.core.util.IdGenerator
import app.jotfile.notes.storage.FileNoteStorage
import app.jotfile.notes.storage.SafNoteStorage
import java.io.File
import java.util.UUID

class JotfileApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Long-press the app icon for "New note". Done in code because the debug build has a different package name.
        try {
            val intent = android.content.Intent(MainActivity.ACTION_NEW_NOTE).setClassName(this, MainActivity::class.java.name)
            val shortcut = android.content.pm.ShortcutInfo.Builder(this, "new_note")
                .setShortLabel(getString(R.string.shortcut_new_note))
                .setIcon(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_tile_new))
                .setIntent(intent)
                .build()
            getSystemService(android.content.pm.ShortcutManager::class.java)?.dynamicShortcuts = listOf(shortcut)
        } catch (e: Exception) { /* shortcuts are a nicety */ }
    }

    private val prefs get() = getSharedPreferences("storage", MODE_PRIVATE)

    /** The folder the user chose for their notes, or null for Jotfile's own private storage (`files/notes`). */
    val locationUri: Uri? get() = prefs.getString(KEY_TREE, null)?.let(Uri::parse)

    @Volatile private var repo: NoteRepository? = null

    val notes: NoteRepository
        @Synchronized get() = repo ?: NoteRepository(
            storageFor(locationUri),
            IdGenerator { UUID.randomUUID().toString() },
            Clock { System.currentTimeMillis() },
        ).also { repo = it }

    fun storageFor(uri: Uri?): NoteStorage = if (uri == null) FileNoteStorage(File(filesDir, "notes")) else SafNoteStorage(this, uri)

    /** Switches where notes live. The search index is per location, so nothing from the old place leaks in. */
    @Synchronized fun setLocation(uri: Uri?) {
        prefs.edit().apply { if (uri == null) remove(KEY_TREE) else putString(KEY_TREE, uri.toString()) }.apply()
        repo = null
    }

    /** Name of the search index database for the current location. */
    fun indexName(): String = "note_index_" + (locationUri?.toString()?.hashCode()?.toUInt()?.toString(16) ?: "private") + ".db"

    /** A short, human name for where the notes are. */
    fun locationName(): String {
        val uri = locationUri ?: return "On this phone (private to Jotfile)"
        val docUri = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
        val name = try {
            contentResolver.query(docUri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: Exception) { null }
        return name ?: Uri.decode(uri.lastPathSegment ?: uri.toString())
    }

    /** Why the notes folder can't be used right now, or null if it is fine. Does I/O: call off the main thread. */
    fun locationProblem(): String? {
        val uri = locationUri ?: return null
        val granted = contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission && it.isWritePermission }
        if (!granted) return "Jotfile no longer has permission to use this folder."
        val rootId = DocumentsContract.getTreeDocumentId(uri)
        val docUri = DocumentsContract.buildDocumentUriUsingTree(uri, rootId)
        val gone = "The folder can't be found. It may have been moved, deleted, or its drive is not connected."
        // The folder must still exist, still be a folder, and still be listable.
        val isFolder = try {
            contentResolver.query(docUri, arrayOf(DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use {
                it.moveToFirst() && it.getString(0) == DocumentsContract.Document.MIME_TYPE_DIR
            } ?: false
        } catch (e: Exception) { false }
        if (!isFolder) return gone
        val listable = try {
            contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(uri, rootId), arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { true } ?: false
        } catch (e: Exception) { false }
        return if (listable) null else gone
    }

    private companion object { const val KEY_TREE = "tree_uri" }
}
