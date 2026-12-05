package app.jotfile.notes.storage

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import app.jotfile.core.storage.NoteStorage
import app.jotfile.core.storage.NotUtf8Exception
import app.jotfile.core.storage.StoredEntry
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/**
 * Notes in a folder the user picked with the system folder picker (Storage Access Framework). Talks to the document
 * provider directly instead of through DocumentFile: one query lists a whole folder, which is what makes a thousand
 * notes quick.
 *
 * Paths map to document ids through a cache that every folder listing refreshes; a stale entry (the file was removed
 * or replaced by another app) is dropped and looked up again.
 */
class SafNoteStorage(context: Context, private val tree: Uri) : NoteStorage {
    private val resolver: ContentResolver = context.contentResolver
    private val rootId: String = DocumentsContract.getTreeDocumentId(tree)
    private val ids = HashMap<String, String>()

    private class Child(val id: String, val name: String, val dir: Boolean, val modified: Long, val size: Long)

    private fun uri(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    private fun check(path: String) {
        if (path.isEmpty()) return
        require(path.split('/').none { it.isEmpty() || it == "." || it == ".." }) { "Invalid note path: $path" }
    }

    /** Raw listing of a folder, hidden names included. Null if the folder can't be read. */
    private fun query(dirId: String): List<Child>? {
        val out = ArrayList<Child>()
        val cols = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE)
        try {
            resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, dirId), cols, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    out += Child(
                        c.getString(0), c.getString(1) ?: continue, c.getString(2) == Document.MIME_TYPE_DIR,
                        if (c.isNull(3)) 0L else c.getLong(3), if (c.isNull(4)) 0L else c.getLong(4),
                    )
                }
            } ?: return null
        } catch (e: FileNotFoundException) {
            return null
        } catch (e: IllegalArgumentException) {
            return null
        }
        return out
    }

    /** Lists a folder and brings the id cache for it up to date. */
    private fun refresh(dirPath: String, dirId: String): List<Child> {
        val kids = query(dirId) ?: emptyList()
        val prefix = if (dirPath.isEmpty()) "" else "$dirPath/"
        val names = kids.mapTo(HashSet()) { it.name }
        ids.keys.removeAll { it.startsWith(prefix) && it.substring(prefix.length).substringBefore('/') !in names }
        for (k in kids) ids[prefix + k.name] = k.id
        return kids
    }

    private fun idOf(path: String): String? {
        if (path.isEmpty()) return rootId
        ids[path]?.let { return it }
        val parentPath = path.substringBeforeLast('/', "")
        val parent = idOf(parentPath) ?: return null
        refresh(parentPath, parent)
        return ids[path]
    }

    private fun forget(path: String) { ids.keys.removeAll { it == path || it.startsWith("$path/") } }

    /** Runs [block] on the document at [path], retrying once with a fresh lookup if the cached id has gone stale. */
    private fun <T> onDoc(path: String, block: (Uri) -> T): T? {
        repeat(2) {
            val id = idOf(path) ?: return null
            try { return block(uri(id)) } catch (e: FileNotFoundException) { forget(path) } catch (e: IllegalArgumentException) { forget(path) }
        }
        return null
    }

    @Synchronized override fun list(dir: String): List<StoredEntry> {
        check(dir)
        val id = idOf(dir) ?: return emptyList()
        return refresh(dir, id).filter { !it.name.startsWith(".") }.map { StoredEntry(it.name, it.dir, it.modified, if (it.dir) 0L else it.size) }
    }

    @Synchronized override fun read(path: String): String? {
        check(path)
        return onDoc(path) { u ->
            val bytes = resolver.openInputStream(u)?.use { it.readBytes() } ?: throw FileNotFoundException(path)
            try {
                Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString()
            } catch (e: CharacterCodingException) {
                throw NotUtf8Exception(path)
            }
        }
    }

    @Synchronized override fun write(path: String, text: String) {
        check(path)
        val existing = onDoc(path) { u -> overwrite(u, text); true }
        if (existing == null && !createExclusive(path, text)) {
            // It appeared in the meantime: write into it.
            onDoc(path) { u -> overwrite(u, text) } ?: throw IOException("Could not write $path")
        }
    }

    private fun overwrite(u: Uri, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val pfd = resolver.openFileDescriptor(u, "wt") ?: throw FileNotFoundException(u.toString())
        pfd.use {
            FileOutputStream(it.fileDescriptor).use { out ->
                out.write(bytes)
                out.flush()
                try { out.fd.sync() } catch (e: Exception) { /* some providers can't sync */ }
            }
        }
    }

    @Synchronized override fun createExclusive(path: String, text: String): Boolean {
        check(path)
        val parentPath = path.substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        val parentId = ensureFolder(parentPath)
        if (refresh(parentPath, parentId).any { it.name == name }) return false
        val created = createDoc(parentId, name, MIME_NOTE)
        try { overwrite(uri(created), text) } catch (e: Exception) { try { DocumentsContract.deleteDocument(resolver, uri(created)) } catch (_: Exception) {}; ids.remove(path); throw e }
        ids[path] = created
        return true
    }

    /** Creates a document and makes sure the provider kept exactly the requested name. */
    private fun createDoc(parentId: String, name: String, mime: String): String {
        val u = DocumentsContract.createDocument(resolver, uri(parentId), mime, name) ?: throw IOException("Could not create $name")
        val id = DocumentsContract.getDocumentId(u)
        val actual = resolver.query(u, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        if (actual != null && actual != name) {
            val renamed = try { DocumentsContract.renameDocument(resolver, u, name) } catch (e: Exception) { null }
            val newName = renamed?.let { r -> resolver.query(r, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }
            if (renamed == null || newName != name) {
                try { DocumentsContract.deleteDocument(resolver, u) } catch (_: Exception) {}
                throw IOException("This storage renamed '$name' to '$actual'")
            }
            return DocumentsContract.getDocumentId(renamed)
        }
        return id
    }

    private fun ensureFolder(path: String): String {
        if (path.isEmpty()) return rootId
        idOf(path)?.let { return it }
        val parentPath = path.substringBeforeLast('/', "")
        val parent = ensureFolder(parentPath)
        val id = createDoc(parent, path.substringAfterLast('/'), Document.MIME_TYPE_DIR)
        ids[path] = id
        return id
    }

    @Synchronized override fun rename(from: String, to: String): Boolean {
        check(from); check(to)
        val srcId = idOf(from) ?: return false
        val toParentPath = to.substringBeforeLast('/', "")
        val toName = to.substringAfterLast('/')
        val dstParentId = ensureFolder(toParentPath)
        if (refresh(toParentPath, dstParentId).any { it.name == toName }) return false
        val fromParentPath = from.substringBeforeLast('/', "")
        val fromParentId = idOf(fromParentPath) ?: return false
        var current = uri(srcId)
        val isDir = refresh(fromParentPath, fromParentId).firstOrNull { it.id == srcId }?.dir ?: return false
        try {
            if (fromParentPath != toParentPath) {
                val moved = try { DocumentsContract.moveDocument(resolver, current, uri(fromParentId), uri(dstParentId)) } catch (e: Exception) { null }
                if (moved == null) {
                    if (isDir) return false   // this storage can't move folders
                    val text = read(from) ?: return false
                    if (!createExclusive(to, text)) return false
                    return delete(from)
                }
                current = moved
            }
            if (from.substringAfterLast('/') != toName) {
                DocumentsContract.renameDocument(resolver, current, toName) ?: return false
            }
            return true
        } finally {
            forget(from); forget(to)
        }
    }

    @Synchronized override fun delete(path: String): Boolean {
        check(path)
        if (path.isEmpty()) return false
        val id = idOf(path) ?: return false
        return try { DocumentsContract.deleteDocument(resolver, uri(id)) } catch (e: FileNotFoundException) { false } finally { forget(path) }
    }

    @Synchronized override fun exists(path: String): Boolean {
        check(path)
        if (path.isEmpty()) return true
        val parentPath = path.substringBeforeLast('/', "")
        val parent = idOf(parentPath) ?: return false
        return refresh(parentPath, parent).any { it.name == path.substringAfterLast('/') }
    }

    @Synchronized override fun lastModified(path: String): Long? {
        check(path)
        return onDoc(path) { u ->
            resolver.query(u, arrayOf(Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
            }
        }
    }

    @Synchronized override fun createFolder(path: String): Boolean {
        check(path)
        if (path.isEmpty() || exists(path)) return false
        ensureFolder(path)
        return true
    }

    private companion object { const val MIME_NOTE = "text/markdown" }
}
