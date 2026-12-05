package app.jotfile.core.storage

/** One file or folder directly inside a folder. */
data class StoredEntry(val name: String, val isDirectory: Boolean, val lastModified: Long, val size: Long)

/** A file exists but is not valid UTF-8. Opening it as text and saving would damage it, so it is refused. */
class NotUtf8Exception(val path: String) : Exception("Not a UTF-8 text file: $path")

/**
 * Where notes live. Paths are relative to the notes root, separated by `/`, with no `..` segments.
 * Implementations: app-private storage, a user-chosen folder (SAF), later WebDAV. Hidden names (starting with `.`)
 * are never listed.
 */
interface NoteStorage {
    /** Direct children of [dir] (the root is ""). Empty if the folder does not exist. */
    fun list(dir: String): List<StoredEntry>

    /** The file's text, or null if it does not exist. Throws [NotUtf8Exception] for binary or non-UTF-8 files. */
    fun read(path: String): String?

    /** Replaces the file's content atomically: a crash leaves either the old or the new text, never half. */
    fun write(path: String, text: String)

    /** Creates a new file. Returns false, and changes nothing, if [path] already exists. Never overwrites. */
    fun createExclusive(path: String, text: String): Boolean

    /** Renames or moves a file or a folder. Returns false, and changes nothing, if [from] is missing or [to] already exists. */
    fun rename(from: String, to: String): Boolean

    fun delete(path: String): Boolean
    fun exists(path: String): Boolean
    fun lastModified(path: String): Long?
    fun createFolder(path: String): Boolean
}

/** A storage that lives in memory: used by tests, and handy for previews. */
class InMemoryNoteStorage(private val clock: () -> Long = { counter++ }) : NoteStorage {
    private class Item(var text: String, var modified: Long)
    private val files = LinkedHashMap<String, Item>()
    private val folders = LinkedHashSet<String>()

    private fun parent(path: String) = path.substringBeforeLast('/', "")

    override fun list(dir: String): List<StoredEntry> {
        val out = ArrayList<StoredEntry>()
        for ((p, f) in files) if (parent(p) == dir && !p.substringAfterLast('/').startsWith(".")) {
            out += StoredEntry(p.substringAfterLast('/'), false, f.modified, f.text.length.toLong())
        }
        val dirs = HashSet<String>()
        for (p in folders + files.keys.map { parent(it) }) {
            var cur = p
            while (cur.isNotEmpty()) { if (parent(cur) == dir) dirs += cur; cur = parent(cur) }
        }
        for (d in dirs) if (!d.substringAfterLast('/').startsWith(".")) out += StoredEntry(d.substringAfterLast('/'), true, 0, 0)
        return out
    }

    override fun read(path: String) = files[path]?.text
    override fun write(path: String, text: String) { files[path] = Item(text, clock()) }
    override fun createExclusive(path: String, text: String): Boolean {
        if (path in files) return false
        files[path] = Item(text, clock())
        return true
    }
    private fun isDir(path: String) = path in folders || files.keys.any { it.startsWith("$path/") } || folders.any { it.startsWith("$path/") }

    override fun rename(from: String, to: String): Boolean {
        val f = files[from]
        if (f != null) {
            if (to in files || isDir(to)) return false
            files.remove(from)
            files[to] = f
            return true
        }
        if (!isDir(from) || to in files || isDir(to)) return false
        for (k in files.keys.filter { it.startsWith("$from/") }) files[to + k.removePrefix(from)] = files.remove(k)!!
        for (d in folders.filter { it == from || it.startsWith("$from/") }) { folders.remove(d); folders.add(to + d.removePrefix(from)) }
        folders.add(to)
        return true
    }
    override fun delete(path: String): Boolean {
        if (files.remove(path) != null) return true
        // A folder can only be deleted when it is empty, like on a real file system.
        if (path in folders && files.keys.none { it.startsWith("$path/") } && folders.none { it.startsWith("$path/") }) return folders.remove(path)
        return false
    }
    override fun exists(path: String) = path in files || isDir(path)
    override fun lastModified(path: String) = files[path]?.modified
    override fun createFolder(path: String) = folders.add(path)

    private companion object { var counter = 1000L }
}
