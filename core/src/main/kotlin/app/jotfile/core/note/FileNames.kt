package app.jotfile.core.note

/** File names that are valid on Windows as well as Android, derived from note titles. */
object FileNames {
    const val EXT = ".md"
    private const val FORBIDDEN = "\\/:*?\"<>|"
    private val RESERVED = setOf("con", "prn", "aux", "nul") +
        (1..9).map { "com$it" } + (1..9).map { "lpt$it" }

    /** A safe base name (no extension) for [title]. Never empty. */
    fun sanitize(title: String, maxBytes: Int = 120): String {
        var s = buildString {
            for (c in title) when {
                c == '\n' || c == '\r' || c == '\t' -> append(' ')
                c.code < 0x20 || c.code == 0x7F || c in FORBIDDEN -> {}
                else -> append(c)
            }
        }
        s = s.replace(Regex(" {2,}"), " ").trim()
        s = s.trimStart('.', ' ').trimEnd('.', ' ')
        s = truncateBytes(s, maxBytes).trimEnd('.', ' ')
        if (s.isEmpty()) return "Untitled"
        // Windows treats "CON", "con.txt", "Aux.md" ... as devices.
        val stem = s.substringBefore('.').trimEnd().lowercase()
        if (stem in RESERVED) s = s.substring(0, stem.length) + "_" + s.substring(stem.length)
        return s
    }

    /** `base + ext`, or `base 2 + ext`, `base 3 + ext`... avoiding every name in [taken], ignoring case. */
    fun uniqueName(base: String, taken: Collection<String>, ext: String = EXT): String {
        val used = taken.mapTo(HashSet()) { it.lowercase() }
        var name = base + ext
        var n = 2
        while (name.lowercase() in used) name = "$base ${n++}$ext"
        return name
    }

    fun isNoteFile(name: String) = !name.startsWith(".") && name.lowercase().endsWith(EXT)

    fun baseOf(fileName: String) = if (fileName.lowercase().endsWith(EXT)) fileName.dropLast(EXT.length) else fileName

    /** `Meeting 2` -> `Meeting` (what [uniqueName] appends). */
    fun withoutDuplicateSuffix(base: String) = base.replace(Regex(" \\d+$"), "")

    /** Cuts [s] to at most [maxChars] characters without splitting a surrogate pair. */
    fun truncate(s: String, maxChars: Int): String {
        if (s.length <= maxChars) return s
        var end = maxChars
        if (s[end - 1].isHighSurrogate()) end--
        return s.substring(0, end).trimEnd()
    }

    private fun truncateBytes(s: String, maxBytes: Int): String {
        var bytes = 0
        var i = 0
        while (i < s.length) {
            val c = s[i]
            val (size, chars) = when {
                c.code < 0x80 -> 1 to 1
                c.code < 0x800 -> 2 to 1
                c.isHighSurrogate() && i + 1 < s.length -> 4 to 2
                else -> 3 to 1
            }
            if (bytes + size > maxBytes) break
            bytes += size
            i += chars
        }
        return s.substring(0, i)
    }
}
