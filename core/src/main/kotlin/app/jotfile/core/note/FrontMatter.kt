package app.jotfile.core.note

/**
 * The YAML block at the top of a note. Only `id`, `created`, `tags` and `pinned` are understood; every other line
 * (other fields, comments, blank lines, odd spacing) is kept exactly as it was, so Obsidian files stay intact.
 * Immutable: the `with...` functions return a changed copy and touch only the field they name.
 */
class FrontMatter internal constructor(
    internal val entries: List<Entry>,
    val newline: String,
    private val open: String = "---",
    private val close: String = "---",
    private val closeEol: String = newline,
) {
    /** One top-level field with its continuation lines, or (key == null) a comment/blank/unrecognised line. */
    class Entry(val key: String?, val lines: List<String>)

    val id: String? get() = scalar("id")
    val created: String? get() = scalar("created")
    val pinned: Boolean get() = scalar("pinned")?.lowercase() in setOf("true", "yes", "on")
    val tags: List<String> get() = parseTags()

    fun withId(id: String) = set("id", "id: $id")
    fun withCreated(iso: String) = set("created", "created: $iso")
    fun withPinned(pinned: Boolean) = set("pinned", "pinned: $pinned")

    fun withTags(tags: List<String>): FrontMatter {
        val clean = tags.map { it.trim().removePrefix("#").trim() }.filter { it.isNotEmpty() }.distinct()
        val existing = find("tags")
        val prefix = existing?.lines?.first()?.substringBefore(':') ?: "tags"
        val wasBlock = existing != null && valueOf(existing).isEmpty() && existing.lines.size > 1
        val lines = when {
            clean.isEmpty() -> listOf("$prefix: []")
            wasBlock -> {
                val indent = existing!!.lines[1].takeWhile { it == ' ' || it == '\t' }.ifEmpty { "  " }
                listOf("$prefix:") + clean.map { "$indent- ${quoteIfNeeded(it)}" }
            }
            else -> listOf("$prefix: [" + clean.joinToString(", ") { quoteIfNeeded(it) } + "]")
        }
        return replace("tags", lines)
    }

    /** The block as it appears in the file, delimiters included. */
    fun render(): String = buildString {
        append(open).append(newline)
        for (e in entries) for (l in e.lines) append(l).append(newline)
        append(close).append(closeEol)
    }

    // ---- reading ----

    private fun find(key: String) = entries.firstOrNull { it.key == key }
    private fun valueOf(e: Entry) = e.lines.first().substringAfter(':').trim()
    private fun scalar(key: String) = find(key)?.let { clean(valueOf(it)) }?.takeIf { it.isNotEmpty() }

    private fun parseTags(): List<String> {
        val e = find("tags") ?: return emptyList()
        val v = valueOf(e)
        val items = when {
            v.startsWith("[") -> v.removePrefix("[").substringBeforeLast(']').split(',').map { unquote(it.trim()) }
            // Be lenient with `tags: #a #b` (strictly a YAML comment): people write it, and Obsidian users expect tags.
            v.isNotEmpty() -> (if (v.startsWith("#")) v else clean(v)).split(Regex("[,\\s]+"))
            else -> e.lines.drop(1).map { it.trim() }.filter { it.startsWith("-") }.map { unquote(it.removePrefix("-").trim()) }
        }
        return items.map { it.trim().removePrefix("#").trim() }.filter { it.isNotEmpty() }.distinct()
    }

    // ---- changing ----

    private fun set(key: String, line: String): FrontMatter {
        val existing = find(key)
        val prefix = existing?.lines?.first()?.substringBefore(':')
        val value = line.substringAfter(':')
        return replace(key, listOf((prefix ?: key) + ":" + value))
    }

    private fun replace(key: String, lines: List<String>): FrontMatter {
        val i = entries.indexOfFirst { it.key == key }
        val entry = Entry(key, lines)
        val list = if (i >= 0) entries.toMutableList().also { it[i] = entry } else entries + entry
        return FrontMatter(list, newline, open, close, closeEol)
    }

    companion object {
        /** A fresh block for a note that has none. */
        fun create(id: String, createdIso: String, newline: String = "\n") = FrontMatter(
            listOf(
                Entry("id", listOf("id: $id")),
                Entry("created", listOf("created: $createdIso")),
                Entry("tags", listOf("tags: []")),
                Entry("pinned", listOf("pinned: false")),
            ),
            newline,
        )

        internal fun parse(open: String, lines: List<String>, close: String, closeEol: String, newline: String) =
            FrontMatter(parseEntries(lines), newline, open, close, closeEol)

        private fun parseEntries(lines: List<String>): List<Entry> {
            val out = ArrayList<Entry>()
            var key: String? = null
            var cur: MutableList<String>? = null
            fun flush() { cur?.let { out += Entry(key, it) }; cur = null; key = null }
            for (line in lines) {
                val t = line.trim()
                val continuation = cur != null && (line.first() == ' ' || line.first() == '\t' || t == "-" || t.startsWith("- "))
                when {
                    t.isEmpty() || t.startsWith("#") -> { flush(); out += Entry(null, listOf(line)) }
                    continuation -> cur!!.add(line)
                    else -> {
                        val colon = line.indexOf(':')
                        flush()
                        if (colon > 0 && !t.startsWith("- ")) {
                            key = unquote(line.substring(0, colon).trim())
                            cur = mutableListOf(line)
                        } else out += Entry(null, listOf(line))
                    }
                }
            }
            flush()
            return out
        }

        private fun unquote(s: String): String {
            if (s.length >= 2 && (s.first() == '"' && s.last() == '"' || s.first() == '\'' && s.last() == '\'')) return s.substring(1, s.length - 1)
            return s
        }

        /** A scalar without surrounding quotes or a trailing ` # comment`. */
        private fun clean(raw: String): String {
            val s = raw.trim()
            if (s.startsWith("\"") || s.startsWith("'")) {
                val q = s.first()
                val end = s.indexOf(q, 1)
                if (end > 0) return s.substring(1, end)
            }
            val hash = s.indexOf(" #")
            return (if (hash >= 0) s.substring(0, hash) else s).trim()
        }

        private fun quoteIfNeeded(tag: String): String {
            val special = tag.any { it.isWhitespace() || it in ",[]{}:#'\"&*!|>%@`" }
            return if (special) "\"" + tag.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" else tag
        }
    }
}
