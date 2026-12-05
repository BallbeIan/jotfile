package app.jotfile.core.note

enum class ConflictKind { Syncthing, Copy }

/** A file name recognised as a sync conflict copy, and the name of the note it is a copy of. */
data class ConflictName(val originalName: String, val kind: ConflictKind)

/** A note with one or more conflict copies next to it. [originalPath] may no longer exist. */
data class ConflictGroup(val originalPath: String, val copies: List<String>)

object SyncConflicts {
    // Syncthing: "Note.sync-conflict-20231205-101530-ABCDEFG.md"
    private val syncthing = Regex("""^(.+)\.sync-conflict-\d{8}-\d{6}(?:-[A-Za-z0-9]{7})?(\.[^./\\]+)?$""")
    // Dropbox, Nextcloud, and our own copies: "Note (conflicted copy 2023-12-05).md", "Note (Ian's conflicted copy ...).md"
    private val copy = Regex("""^(.+?) \((?:.* )?conflicted copy[^)]*\)(\.[^./\\]+)?$""")

    fun parse(fileName: String): ConflictName? {
        if (!FileNames.isNoteFile(fileName)) return null
        syncthing.matchEntire(fileName)?.let { return ConflictName(it.groupValues[1] + it.groupValues[2], ConflictKind.Syncthing) }
        copy.matchEntire(fileName)?.let { return ConflictName(it.groupValues[1] + it.groupValues[2], ConflictKind.Copy) }
        return null
    }

    fun isConflict(fileName: String) = parse(fileName) != null

    /** Groups conflict copies by the note they belong to (same folder, name compared ignoring case). */
    fun group(paths: Collection<String>): List<ConflictGroup> {
        val groups = LinkedHashMap<String, Pair<String, MutableList<String>>>()
        for (p in paths) {
            val dir = p.substringBeforeLast('/', "")
            val info = parse(p.substringAfterLast('/')) ?: continue
            val original = if (dir.isEmpty()) info.originalName else "$dir/${info.originalName}"
            groups.getOrPut(original.lowercase()) { original to mutableListOf() }.second += p
        }
        return groups.values.map { (orig, copies) -> ConflictGroup(orig, copies.sorted()) }
    }
}

enum class DiffOp { Same, Added, Removed }
data class DiffLine(val op: DiffOp, val text: String)

/** Line-by-line comparison for the "compare two versions" screen. */
object LineDiff {
    private const val MAX_CELLS = 4_000_000

    fun diff(old: String, new: String): List<DiffLine> {
        val a = lines(old)
        val b = lines(new)
        var start = 0
        while (start < a.size && start < b.size && a[start] == b[start]) start++
        var endA = a.size
        var endB = b.size
        while (endA > start && endB > start && a[endA - 1] == b[endB - 1]) { endA--; endB-- }

        val out = ArrayList<DiffLine>()
        for (i in 0 until start) out += DiffLine(DiffOp.Same, a[i])
        val n = endA - start
        val m = endB - start
        if (n.toLong() * m > MAX_CELLS) {
            // Too big to align: show the middle as one removed block and one added block.
            for (i in start until endA) out += DiffLine(DiffOp.Removed, a[i])
            for (j in start until endB) out += DiffLine(DiffOp.Added, b[j])
        } else {
            // Longest common subsequence of the differing middle.
            val t = Array(n + 1) { IntArray(m + 1) }
            for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
                t[i][j] = if (a[start + i] == b[start + j]) t[i + 1][j + 1] + 1 else maxOf(t[i + 1][j], t[i][j + 1])
            }
            var i = 0
            var j = 0
            while (i < n && j < m) {
                when {
                    a[start + i] == b[start + j] -> { out += DiffLine(DiffOp.Same, a[start + i]); i++; j++ }
                    t[i + 1][j] >= t[i][j + 1] -> { out += DiffLine(DiffOp.Removed, a[start + i]); i++ }
                    else -> { out += DiffLine(DiffOp.Added, b[start + j]); j++ }
                }
            }
            while (i < n) { out += DiffLine(DiffOp.Removed, a[start + i]); i++ }
            while (j < m) { out += DiffLine(DiffOp.Added, b[start + j]); j++ }
        }
        for (i in endA until a.size) out += DiffLine(DiffOp.Same, a[i])
        return out
    }

    private fun lines(s: String) = if (s.isEmpty()) emptyList() else s.split('\n').map { it.trimEnd('\r') }
}
