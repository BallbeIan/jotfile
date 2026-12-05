package app.jotfile.core.note

/** A note file split into its optional front matter and its body (everything after the front matter, untouched). */
data class ParsedNote(val frontMatter: FrontMatter?, val body: String, val bom: Boolean)

object NoteFormat {
    private const val BOM = '﻿'

    /** Splits a file's text. Files without front matter simply have `frontMatter == null` and the whole text as body. */
    fun parse(raw: String): ParsedNote {
        val bom = raw.startsWith(BOM)
        val s = if (bom) raw.substring(1) else raw
        val plain = ParsedNote(null, s, bom)
        if (!s.startsWith("---")) return plain
        val firstEnd = s.indexOf('\n')
        if (firstEnd < 0) return plain
        val open = s.substring(0, firstEnd).trimEnd('\r')
        if (open.trimEnd() != "---") return plain
        val newline = if (firstEnd > 0 && s[firstEnd - 1] == '\r') "\r\n" else "\n"

        val lines = ArrayList<String>()
        var pos = firstEnd + 1
        while (pos <= s.length) {
            val nl = s.indexOf('\n', pos)
            val lineEnd = if (nl < 0) s.length else nl
            val line = s.substring(pos, lineEnd).trimEnd('\r')
            if (line.trimEnd() == "---" || line.trimEnd() == "...") {
                // A block with text but no `key:` line is a horizontal rule pair, not front matter.
                if (lines.any { it.isNotBlank() } && lines.none { looksLikeKey(it) }) return plain
                val eol = if (nl < 0) "" else if (s.substring(pos, nl).endsWith("\r")) "\r\n" else "\n"
                val bodyStart = if (nl < 0) s.length else nl + 1
                return ParsedNote(FrontMatter.parse(open, lines, line, eol, newline), s.substring(bodyStart), bom)
            }
            if (nl < 0) return plain
            lines += line
            pos = nl + 1
        }
        return plain
    }

    private fun looksLikeKey(line: String) = !line.startsWith(" ") && !line.startsWith("#") && line.indexOf(':') > 0

    /** The file text for a front matter block and a body. Writes the BOM back if the file had one. */
    fun compose(bom: Boolean, frontMatter: FrontMatter?, body: String): String =
        (if (bom) BOM.toString() else "") + (frontMatter?.render() ?: "") + body

    /** A note's title: its first line with Markdown markers removed. Empty if there is no text. */
    /** True for nothing, whitespace, or just a bare heading marker such as "# " (what a new note starts with). */
    fun isEmptyBody(body: String): Boolean = body.isBlank() || body.trim().all { it == '#' }

    fun titleOf(body: String): String = titleAndPreview(body, 0).first

    /** The title, and a plain-text preview made from the lines after it (at most [previewChars] characters). */
    fun titleAndPreview(body: String, previewChars: Int = 140): Pair<String, String> {
        var title = ""
        val preview = StringBuilder()
        for (line in body.lineSequence()) {
            val clean = cleanLine(line) ?: continue
            if (title.isEmpty()) { title = FileNames.truncate(clean, 80); if (previewChars == 0) break; continue }
            if (preview.isNotEmpty()) preview.append(' ')
            preview.append(clean)
            if (preview.length >= previewChars) break
        }
        return title to FileNames.truncate(preview.toString(), previewChars)
    }

    /** A line without Markdown markers, or null if nothing readable is left (blank, `---`, a code fence...). */
    private fun cleanLine(line: String): String? {
        var s = line.trim()
        if (s.isEmpty()) return null
        s = s.replace(Regex("^(?:>\\s*)+"), "")
            .replace(Regex("^#{1,6}(?:\\s+|$)"), "")
            .replace(Regex("^(?:[-*+]|\\d+[.)])\\s+(?:\\[[ xX]]\\s+)?"), "")
            .replace(Regex("!?\\[([^\\]]*)]\\([^)]*\\)"), "$1")
            .replace(Regex("[*~`]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (s.any { it.isLetterOrDigit() }) s else null
    }
}
