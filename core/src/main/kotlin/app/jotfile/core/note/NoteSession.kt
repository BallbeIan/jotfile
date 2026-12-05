package app.jotfile.core.note

import app.jotfile.core.util.IsoTime

sealed interface SaveResult {
    /** Nothing needed writing. */
    data object Unchanged : SaveResult
    data class Saved(val path: String, val renamed: Boolean) : SaveResult
    /** The file changed on disk after it was loaded. It is left exactly as found; this version went to [path]. */
    data class SavedAsConflictCopy(val path: String, val originalPath: String) : SaveResult
    data class Failed(val error: Throwable) : SaveResult
}

/**
 * One note being edited. The editor holds the body text; this holds everything else about the file (front matter,
 * line endings, BOM, what the file looked like when loaded) and writes it back safely.
 *
 * Rules: opening never writes; a file is only created or changed when the body, the tags or the pin change; a file
 * that changed on disk since it was loaded is never overwritten (both versions are kept).
 */
class NoteSession internal constructor(
    private val repo: NoteRepository,
    path: String?,
    val folder: String,
    parsed: ParsedNote?,
    private var lastRaw: String?,
    modifiedAtLoad: Long?,
) {
    /** Where the note is saved. Null until a new note has text. */
    @Volatile
    var path: String? = path
        private set

    /** The body as last loaded or saved. */
    var body: String = parsed?.body ?: ""
        private set

    private var frontMatter: FrontMatter? = parsed?.frontMatter
    private val bom = parsed?.bom ?: false
    private val newline = if (lastRaw?.contains("\r\n") == true) "\r\n" else "\n"
    private val createdMillis = modifiedAtLoad ?: repo.clock.nowMillis()
    private var titleAtLoad = NoteFormat.titleOf(body)
    /** Notes made here follow their title; a note that was already a file only does once its title is edited. */
    private var renameAllowed = path == null
    private var metaDirty = false

    val fileName: String? get() = path?.substringAfterLast('/')
    val tags: List<String> get() = frontMatter?.tags ?: emptyList()
    val pinned: Boolean get() = frontMatter?.pinned ?: false

    fun setTags(tags: List<String>) { frontMatter = fresh().withTags(tags); metaDirty = true }
    fun setPinned(pinned: Boolean) { frontMatter = fresh().withPinned(pinned); metaDirty = true }

    /**
     * Whether the file now differs from what this session loaded or last wrote (another app changed it).
     * Null if the file is gone; false for a note that has no file yet. Reads the file.
     */
    fun changedOnDisk(): Boolean? {
        val p = path ?: return false
        val onDisk = repo.storage.read(p) ?: return null
        return onDisk != lastRaw
    }

    /** Writes the note if [newBody] or the metadata changed. Safe to call as often as you like. */
    fun save(newBody: String): SaveResult {
        if (newBody == body && !metaDirty) return SaveResult.Unchanged
        if (path == null && NoteFormat.isEmptyBody(newBody)) return SaveResult.Unchanged
        return try { write(newBody) } catch (e: Exception) { SaveResult.Failed(e) }
    }

    private fun fresh() = frontMatter ?: FrontMatter.create(repo.ids.newId(), IsoTime.format(createdMillis), newline)

    private fun write(newBody: String): SaveResult {
        val storage = repo.storage
        var fm = fresh()
        if (fm.id == null) fm = fm.withId(repo.ids.newId())
        val raw = NoteFormat.compose(bom, fm, newBody)
        val current = path

        val result: SaveResult
        if (current == null) {
            result = SaveResult.Saved(createNew(raw, newBody), renamed = false)
        } else {
            val onDisk = storage.read(current)
            result = when {
                onDisk == null -> {
                    // Deleted behind our back while being edited: put it back rather than lose the text.
                    val p = if (storage.createExclusive(current, raw)) current else createNew(raw, newBody)
                    path = p
                    SaveResult.Saved(p, renamed = false)
                }
                onDisk == lastRaw -> {
                    storage.write(current, raw)
                    val renamed = renameToTitle(newBody)
                    SaveResult.Saved(path!!, renamed)
                }
                else -> {
                    // Changed elsewhere. Leave that version alone and keep ours next to it, with its own id.
                    fm = fm.withId(repo.ids.newId())
                    val copyRaw = NoteFormat.compose(bom, fm, newBody)
                    val base = FileNames.baseOf(current.substringAfterLast('/'))
                    val copy = createUnique(folder = current.substringBeforeLast('/', ""), copyRaw) { taken ->
                        FileNames.uniqueName("$base (conflicted copy ${IsoTime.stamp(repo.clock.nowMillis())})", taken)
                    }
                    path = copy
                    renameAllowed = false
                    lastRaw = copyRaw
                    frontMatter = fm
                    body = newBody
                    metaDirty = false
                    return SaveResult.SavedAsConflictCopy(copy, current)
                }
            }
        }
        lastRaw = raw
        frontMatter = fm
        body = newBody
        metaDirty = false
        return result
    }

    private fun createNew(raw: String, newBody: String): String {
        val base = FileNames.sanitize(NoteFormat.titleOf(newBody))
        val p = createUnique(folder, raw) { taken -> FileNames.uniqueName(base, taken) }
        path = p
        lastRaw = raw
        titleAtLoad = NoteFormat.titleOf(newBody)
        return p
    }

    /** Creates a file under a name chosen by [pick] that nobody else has taken, never overwriting. */
    private fun createUnique(folder: String, raw: String, pick: (Collection<String>) -> String): String {
        var taken = repo.namesIn(folder)
        repeat(100) {
            val name = pick(taken)
            val p = repo.join(folder, name)
            if (repo.storage.createExclusive(p, raw)) return p
            taken = taken + name
        }
        throw IllegalStateException("Could not find a free file name in '$folder'")
    }

    private fun renameToTitle(newBody: String): Boolean {
        val title = NoteFormat.titleOf(newBody)
        if (!renameAllowed && title == titleAtLoad) return false
        renameAllowed = true
        val cur = path ?: return false
        val curName = cur.substringAfterLast('/')
        val curBase = FileNames.baseOf(curName)
        val wanted = FileNames.sanitize(title)
        if (curBase.equals(wanted, ignoreCase = true) || FileNames.withoutDuplicateSuffix(curBase).equals(wanted, ignoreCase = true)) return false
        val dir = cur.substringBeforeLast('/', "")
        val newName = FileNames.uniqueName(wanted, repo.namesIn(dir).filter { !it.equals(curName, ignoreCase = true) })
        val newPath = repo.join(dir, newName)
        if (!repo.storage.rename(cur, newPath)) return false
        path = newPath
        return true
    }
}
