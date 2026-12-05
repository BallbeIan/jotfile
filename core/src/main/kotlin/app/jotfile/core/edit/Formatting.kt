package app.jotfile.core.edit

/** Formatting-bar actions as pure functions on [EditState]. */
object Formatting {
    // ---- inline wrap: bold, italic, strike ----

    fun toggleWrap(s: EditState, marker: String): EditState {
        val t = s.text
        var lo = s.lo
        var hi = s.hi
        if (lo == hi) {
            // Cursor only: act on the word under it.
            while (lo > 0 && t[lo - 1].isLetterOrDigit()) lo--
            while (hi < t.length && t[hi].isLetterOrDigit()) hi++
        }
        val m = marker.length
        if (lo == hi) {
            // Empty: between a fresh pair means remove it, otherwise insert a pair.
            if (t.regionMatches(lo - m, marker, 0, m) && t.regionMatches(lo, marker, 0, m) && wrapped(t, lo, hi, marker)) {
                return EditState(t.removeRange(lo, lo + m).removeRange(lo - m, lo), lo - m, lo - m)
            }
            return EditState(t.substring(0, lo) + marker + marker + t.substring(lo), lo + m, lo + m)
        }
        if (wrapped(t, lo, hi, marker)) {
            val nt = t.substring(0, lo - m) + t.substring(lo, hi) + t.substring(hi + m)
            return if (s.lo == s.hi) (s.lo - m).coerceIn(lo - m, hi - m).let { EditState(nt, it, it) }
            else EditState(nt, lo - m, hi - m)
        }
        val sel = t.substring(lo, hi)
        if (sel.length >= 2 * m && sel.startsWith(marker) && sel.endsWith(marker)) {
            val inner = sel.substring(m, sel.length - m)
            return EditState(t.substring(0, lo) + inner + t.substring(hi), lo, lo + inner.length)
        }
        val nt = t.substring(0, lo) + marker + sel + marker + t.substring(hi)
        return if (s.lo == s.hi) EditState(nt, s.lo + m, s.lo + m) else EditState(nt, lo + m, hi + m)
    }

    /** What the last "leave the formatting" tap did, so a quick second tap can undo it. */
    data class Exit(val marker: String, val open: Int, val end: Int, val atMillis: Long)

    /**
     * Bold, italic and strike for a cursor with nothing selected:
     * first tap switches the format on (an empty pair with the cursor inside),
     * a tap while inside the pair moves the cursor past the closing marker,
     * and a second tap right after that switches the format off again, removing the pair.
     * With text selected it wraps or unwraps the selection like [toggleWrap]. Returns the new state and the Exit to remember.
     */
    fun toggleInline(s: EditState, marker: String, nowMillis: Long, last: Exit?, doubleTapMillis: Long = 450): Pair<EditState, Exit?> {
        if (s.lo != s.hi) return toggleWrap(s, marker) to null
        val t = s.text
        val m = marker.length
        val pos = s.lo
        if (last != null && last.marker == marker && pos == last.end && nowMillis - last.atMillis <= doubleTapMillis &&
            last.end - m >= last.open + m && t.regionMatches(last.open, marker, 0, m) && t.regionMatches(last.end - m, marker, 0, m)
        ) {
            val nt = t.removeRange(last.end - m, last.end).removeRange(last.open, last.open + m)
            val at = last.end - 2 * m
            return EditState(nt, at, at) to null
        }
        val open = openMarkerBefore(t, pos, marker)
        if (open >= 0 && t.regionMatches(pos, marker, 0, m) && (m > 1 || pos + 1 >= t.length || t[pos + 1] != marker[0])) {
            return EditState(t, pos + m, pos + m) to Exit(marker, open, pos + m, nowMillis)
        }
        return EditState(t.substring(0, pos) + marker + marker + t.substring(pos), pos + m, pos + m) to null
    }

    /** Start of an opening [marker] on this line that has not been closed before [pos], or -1. */
    private fun openMarkerBefore(t: String, pos: Int, marker: String): Int {
        val m = marker.length
        val c = marker[0]
        var i = t.lastIndexOf('\n', pos - 1) + 1
        var open = -1
        while (i < pos) {
            if (t[i] == c) {
                var r = 0
                while (i + r < pos && t[i + r] == c) r++
                if (r == m) open = if (open < 0) i else -1
                i += r
            } else i++
        }
        return open
    }

    private fun wrapped(t: String, lo: Int, hi: Int, marker: String): Boolean {
        val m = marker.length
        if (lo < m || hi + m > t.length) return false
        if (!t.regionMatches(lo - m, marker, 0, m) || !t.regionMatches(hi, marker, 0, m)) return false
        val c = marker[0]
        var a = 0
        while (lo - 1 - a >= 0 && t[lo - 1 - a] == c) a++
        var b = 0
        while (hi + b < t.length && t[hi + b] == c) b++
        val run = minOf(a, b)
        return if (m == 1) run % 2 == 1 else run >= m
    }

    // ---- headings ----

    /** Cycles the current line: plain, #, ##, ###, plain. */
    fun cycleHeading(s: EditState): EditState {
        val t = s.text
        val ls = lineStart(t, s.lo)
        val le = lineEnd(t, s.lo)
        var level = 0
        while (ls + level < le && t[ls + level] == '#') level++
        val hasSpace = level in 1..6 && ls + level < le && t[ls + level] == ' '
        val oldPrefix = if (level in 1..6 && (hasSpace || ls + level == le)) level + (if (hasSpace) 1 else 0) else 0
        val cur = if (oldPrefix > 0) level else 0
        val next = if (cur >= 3) 0 else cur + 1
        val newPrefix = if (next == 0) "" else "#".repeat(next) + " "
        val nt = t.substring(0, ls) + newPrefix + t.substring(ls + oldPrefix)
        val delta = newPrefix.length - oldPrefix
        return shifted(s, nt, ls, delta, delta)
    }

    // ---- line prefixes: lists, checkboxes, quotes ----

    enum class LineKind { Bullet, Numbered, Checkbox, Quote }

    private val bulletRe = Regex("""^(\s*)[-*+] (?!\[[ xX]?\](?: |$))""")
    private val numberedRe = Regex("""^(\s*)\d+[.)] """)
    private val checkboxRe = Regex("""^(\s*)[-*+] \[[ xX]?\] """)
    private val quoteRe = Regex("""^(\s*)> ?""")

    private fun regexFor(k: LineKind) = when (k) {
        LineKind.Bullet -> bulletRe; LineKind.Numbered -> numberedRe; LineKind.Checkbox -> checkboxRe; LineKind.Quote -> quoteRe
    }

    fun toggleLine(s: EditState, kind: LineKind): EditState {
        val t = s.text
        val ls = lineStart(t, s.lo)
        val endProbe = if (s.hi > s.lo && t[s.hi - 1] == '\n') s.hi - 1 else s.hi
        val le = lineEnd(t, endProbe)
        val lines = t.substring(ls, le).split('\n')
        val multi = lines.size > 1
        val active = lines.filter { !multi || it.isNotBlank() }
        val remove = active.isNotEmpty() && active.all { regexFor(kind).containsMatchIn(it) }
        var number = 1
        var firstDelta = 0
        var total = 0
        val rebuilt = lines.mapIndexed { idx, line ->
            val skip = multi && line.isBlank()
            val out = when {
                skip -> line
                remove -> {
                    val m = regexFor(kind).find(line)!!
                    m.groupValues[1] + line.substring(m.value.length)
                }
                else -> {
                    val body = stripAnyPrefix(line)
                    val indent = line.takeWhile { it == ' ' || it == '\t' }
                    val prefix = when (kind) {
                        LineKind.Bullet -> "- "
                        LineKind.Numbered -> "${number++}. "
                        LineKind.Checkbox -> "- [] "
                        LineKind.Quote -> "> "
                    }
                    indent + prefix + body
                }
            }
            if (idx == 0) firstDelta = out.length - line.length
            total += out.length - line.length
            out
        }
        val nt = t.substring(0, ls) + rebuilt.joinToString("\n") + t.substring(le)
        return shifted(s, nt, ls, firstDelta, total)
    }

    private fun stripAnyPrefix(line: String): String {
        for (r in listOf(checkboxRe, bulletRe, numberedRe, quoteRe)) {
            val m = r.find(line)
            if (m != null) return line.substring(m.value.length)
        }
        return line.trimStart(' ', '\t')
    }

    // ---- links and images ----

    /** With the cursor inside a link's text (`[te|xt](...)`), returns the state with the cursor inside its parentheses. */
    private fun intoAddress(s: EditState): EditState? {
        if (s.lo != s.hi) return null
        val t = s.text
        val ls = lineStart(t, s.lo)
        val open = t.lastIndexOf('[', s.lo - 1).takeIf { it >= ls } ?: return null
        if (t.indexOf(']', open).let { it in ls until s.lo }) return null   // already past the closing bracket
        val close = t.indexOf(']', s.lo)
        if (close < 0 || close >= lineEnd(t, s.lo) || close + 1 >= t.length || t[close + 1] != '(') return null
        return EditState(t, close + 2, close + 2)
    }

    /** With the cursor inside a link's parentheses, returns the state with the cursor just after the closing one. */
    private fun outOfAddress(s: EditState): EditState? {
        if (s.lo != s.hi) return null
        val t = s.text
        val ls = lineStart(t, s.lo)
        val mid = if (s.lo >= 2) t.lastIndexOf("](", s.lo - 2) else -1
        if (mid < ls) return null
        val close = t.indexOf(')', mid + 2)
        if (close < s.lo || close >= lineEnd(t, s.lo)) return null
        return EditState(t, close + 1, close + 1)
    }

    fun insertLink(s: EditState): EditState {
        intoAddress(s)?.let { return it }
        outOfAddress(s)?.let { return it }
        val sel = s.text.substring(s.lo, s.hi)
        val isUrl = sel.startsWith("http://") || sel.startsWith("https://")
        return when {
            sel.isEmpty() -> splice(s, "[]()", s.lo + 1)
            isUrl -> splice(s, "[]($sel)", s.lo + 1)
            else -> splice(s, "[$sel]()", s.lo + sel.length + 3)
        }
    }

    /** Inserts a link to another note: `[text](Folder/Note%20name.md)`. The text is the selection, or [title]. */
    fun insertNoteLink(s: EditState, title: String, path: String): EditState {
        val sel = s.text.substring(s.lo, s.hi)
        val text = sel.ifEmpty { title }.replace("[", "(").replace("]", ")")
        val link = "[$text](${NoteLinks.encode(path)})"
        return EditState(s.text.substring(0, s.lo) + link + s.text.substring(s.hi), s.lo + link.length, s.lo + link.length)
    }

    fun insertImage(s: EditState): EditState {
        intoAddress(s)?.let { return it }
        outOfAddress(s)?.let { return it }
        val sel = s.text.substring(s.lo, s.hi)
        return if (sel.isEmpty()) splice(s, "![]()", s.lo + 4) else splice(s, "![$sel]()", s.lo + sel.length + 4)
    }

    // ---- helpers ----

    private fun splice(s: EditState, insert: String, cursor: Int) =
        EditState(s.text.substring(0, s.lo) + insert + s.text.substring(s.hi), cursor, cursor)

    private fun shifted(s: EditState, newText: String, lineStart: Int, firstDelta: Int, totalDelta: Int): EditState {
        val start = maxOf(lineStart, s.lo + firstDelta)
        val end = if (s.lo == s.hi) start else maxOf(start, s.hi + totalDelta)
        return EditState(newText, start.coerceAtMost(newText.length), end.coerceAtMost(newText.length))
    }

    private fun lineStart(t: String, pos: Int): Int = t.lastIndexOf('\n', pos - 1) + 1
    private fun lineEnd(t: String, pos: Int): Int = t.indexOf('\n', pos).let { if (it < 0) t.length else it }
}
