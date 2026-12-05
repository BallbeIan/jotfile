package app.jotfile.core.note

import app.jotfile.core.storage.NoteStorage
import app.jotfile.core.util.Clock
import app.jotfile.core.util.IdGenerator

/** A note file as listed, without reading its content. */
data class NoteFile(val path: String, val modifiedMillis: Long, val size: Long) {
    val name: String get() = path.substringAfterLast('/')
    val folder: String get() = path.substringBeforeLast('/', "")
    /** The note this is a sync conflict copy of, if it is one. */
    val conflictOf: String? get() = SyncConflicts.parse(name)?.originalName
}

enum class ConflictChoice { KeepOriginal, UseCopy, KeepBoth }

class NoteRepository(
    val storage: NoteStorage,
    internal val ids: IdGenerator,
    internal val clock: Clock,
) {
    /** Every note file under the root, most recently changed first. */
    fun listNotes(): List<NoteFile> {
        val out = ArrayList<NoteFile>()
        fun walk(dir: String) {
            for (e in storage.list(dir)) {
                val p = if (dir.isEmpty()) e.name else "$dir/${e.name}"
                if (e.isDirectory) { if (!e.name.equals(ATTACHMENTS, ignoreCase = true)) walk(p) }
                else if (FileNames.isNoteFile(e.name)) out += NoteFile(p, e.lastModified, e.size)
            }
        }
        walk("")
        return out.sortedByDescending { it.modifiedMillis }
    }

    /** Opens an existing note. Reads it; writes nothing. */
    fun open(path: String): NoteSession {
        val raw = storage.read(path) ?: throw NoSuchElementException("No such note: $path")
        return NoteSession(this, path, path.substringBeforeLast('/', ""), NoteFormat.parse(raw), raw, storage.lastModified(path))
    }

    /** A new, empty note. Nothing is created on disk until it has some text. */
    fun newNote(folder: String = ""): NoteSession = NoteSession(this, null, folder, null, null, null)

    fun conflicts(): List<ConflictGroup> = SyncConflicts.group(listNotes().map { it.path })

    /**
     * Settles a conflict. [ConflictChoice.UseCopy] and [ConflictChoice.KeepOriginal] are the only ways a note is
     * replaced or a copy dropped, and only on the user's say-so. [ConflictChoice.KeepBoth] keeps both as ordinary notes.
     * Returns the path of the copy if it was kept, else null.
     */
    fun resolveConflict(originalPath: String, copyPath: String, choice: ConflictChoice): String? {
        val copyRaw = storage.read(copyPath) ?: return null
        when (choice) {
            ConflictChoice.KeepOriginal -> { storage.delete(copyPath); return null }
            ConflictChoice.UseCopy -> {
                if (storage.exists(originalPath)) storage.write(originalPath, copyRaw)
                else if (!storage.createExclusive(originalPath, copyRaw)) throw IllegalStateException("Cannot restore $originalPath")
                storage.delete(copyPath)
                return null
            }
            ConflictChoice.KeepBoth -> {
                var parsed = NoteFormat.parse(copyRaw)
                val originalId = storage.read(originalPath)?.let { NoteFormat.parse(it).frontMatter?.id }
                val fm = parsed.frontMatter
                if (fm != null && fm.id != null && fm.id == originalId) parsed = parsed.copy(frontMatter = fm.withId(ids.newId()))
                val raw = NoteFormat.compose(parsed.bom, parsed.frontMatter, parsed.body)
                val folder = copyPath.substringBeforeLast('/', "")
                val base = FileNames.sanitize(NoteFormat.titleOf(parsed.body))
                var taken = namesIn(folder)
                var name = FileNames.uniqueName(base, taken)
                var tries = 0
                while (!storage.createExclusive(join(folder, name), raw)) {
                    check(++tries < 100) { "Cannot find a free name for $base" }
                    taken = taken + name
                    name = FileNames.uniqueName(base, taken)
                }
                storage.delete(copyPath)
                return join(folder, name)
            }
        }
    }

    // ---- folders ----

    /** Every folder under the root (not hidden ones, not `attachments`), as paths, sorted. */
    fun listFolders(): List<String> {
        val out = ArrayList<String>()
        fun walk(dir: String) {
            for (e in storage.list(dir)) if (e.isDirectory && !e.name.equals(ATTACHMENTS, ignoreCase = true)) {
                val p = join(dir, e.name)
                out += p
                walk(p)
            }
        }
        walk("")
        // By path segment, so a folder's children stay right after it.
        return out.sortedWith { a, b ->
            val x = a.lowercase().split('/')
            val y = b.lowercase().split('/')
            var c = 0
            for (i in 0 until minOf(x.size, y.size)) { c = x[i].compareTo(y[i]); if (c != 0) break }
            if (c != 0) c else x.size - y.size
        }
    }

    /** Creates a folder named after [name] inside [parent] (numbered if the name is taken). Returns its path. */
    fun createFolder(parent: String, name: String): String {
        val folder = join(parent, FileNames.uniqueName(FileNames.sanitize(name), namesIn(parent), ext = ""))
        check(storage.createFolder(folder)) { "Could not create folder $folder" }
        return folder
    }

    /** Returns the new path, or null if nothing changed. */
    fun renameFolder(path: String, newName: String): String? {
        val parent = path.substringBeforeLast('/', "")
        val old = path.substringAfterLast('/')
        val wanted = FileNames.sanitize(newName)
        if (wanted.equals(old, ignoreCase = true) && wanted == old) return null
        val others = namesIn(parent).filter { !it.equals(old, ignoreCase = true) }
        val target = join(parent, FileNames.uniqueName(wanted, others, ext = ""))
        return if (target != path && storage.rename(path, target)) target else null
    }

    /**
     * Moves a folder (with everything in it) into [toFolder], renaming it if that folder already has the name.
     * Returns the new path, or null if nothing changed (same place, or into itself).
     */
    fun moveFolder(path: String, toFolder: String): String? {
        if (toFolder == path || toFolder.startsWith("$path/")) return null
        if (path.substringBeforeLast('/', "") == toFolder) return null
        val name = path.substringAfterLast('/')
        val target = join(toFolder, FileNames.uniqueName(name, namesIn(toFolder), ext = ""))
        return if (storage.rename(path, target)) target else null
    }

    /** Deletes a folder only if it has nothing in it. */
    fun deleteFolderIfEmpty(path: String): Boolean = storage.list(path).isEmpty() && storage.delete(path)

    // ---- moving, pinning, tagging ----

    /** Moves a note to [toFolder], renaming it (`Name 2.md`) if that folder already has the name. Returns the new path. */
    fun moveNote(path: String, toFolder: String): String {
        if (path.substringBeforeLast('/', "") == toFolder) return path
        val name = path.substringAfterLast('/')
        val newName = FileNames.uniqueName(FileNames.baseOf(name), namesIn(toFolder))
        val target = join(toFolder, newName)
        check(storage.rename(path, target)) { "Could not move $path" }
        return target
    }

    fun setPinned(path: String, pinned: Boolean) = edit(path) { it.setPinned(pinned) }
    fun setTags(path: String, tags: List<String>) = edit(path) { it.setTags(tags) }

    private fun edit(path: String, change: (NoteSession) -> Unit) {
        val s = open(path)
        change(s)
        val r = s.save(s.body)
        if (r is SaveResult.Failed) throw r.error
        check(r !is SaveResult.SavedAsConflictCopy) { "$path changed while it was being edited" }
    }

    // ---- trash: deleted notes wait in a hidden `.trash` folder, keeping their folder structure ----

    /** Moves a note to the trash. Returns its path there. */
    fun trash(path: String): String {
        val folder = join(TRASH, path.substringBeforeLast('/', ""))
        val name = FileNames.uniqueName(FileNames.baseOf(path.substringAfterLast('/')), namesIn(folder))
        val target = join(folder, name)
        check(storage.rename(path, target)) { "Could not move $path to the trash" }
        return target
    }

    fun listTrash(): List<NoteFile> {
        val out = ArrayList<NoteFile>()
        fun walk(dir: String) {
            for (e in storage.list(dir)) {
                val p = join(dir, e.name)
                if (e.isDirectory) walk(p) else if (FileNames.isNoteFile(e.name)) out += NoteFile(p, e.lastModified, e.size)
            }
        }
        walk(TRASH)
        return out.sortedByDescending { it.modifiedMillis }
    }

    /** Puts a trashed note back where it came from (renamed if that name is taken now). Returns the new path. */
    fun restore(trashPath: String): String {
        val original = trashPath.removePrefix("$TRASH/")
        val folder = original.substringBeforeLast('/', "")
        if (folder.isNotEmpty() && !storage.exists(folder)) storage.createFolder(folder)
        val name = FileNames.uniqueName(FileNames.baseOf(original.substringAfterLast('/')), namesIn(folder))
        val target = join(folder, name)
        check(storage.rename(trashPath, target)) { "Could not restore $trashPath" }
        return target
    }

    fun deleteForever(trashPath: String) = storage.delete(trashPath)

    fun emptyTrash() { for (n in listTrash()) storage.delete(n.path) }

    internal fun namesIn(folder: String): List<String> = storage.list(folder).map { it.name }

    internal fun join(folder: String, name: String) = if (folder.isEmpty()) name else if (name.isEmpty()) folder else "$folder/$name"

    private companion object {
        const val ATTACHMENTS = "attachments"
        const val TRASH = ".trash"
    }
}
