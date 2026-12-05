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
    internal val storage: NoteStorage,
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

    internal fun namesIn(folder: String): List<String> = storage.list(folder).map { it.name }

    internal fun join(folder: String, name: String) = if (folder.isEmpty()) name else "$folder/$name"

    private companion object { const val ATTACHMENTS = "attachments" }
}
