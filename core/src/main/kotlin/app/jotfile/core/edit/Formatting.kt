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

    private val bulletRe = Regex("""^(\s*)[-*+] (?!\[[ xX]\](?: |$))""")
    private val numberedRe = Regex("""^(\s*)\d+[.)] """)
    private val checkboxRe = Regex("""^(\s*)[-*+] \[[ xX]\] """)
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
                        LineKind.Checkbox -> "- [ ] "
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

    fun insertLink(s: EditState): EditState {
        val sel = s.text.substring(s.lo, s.hi)
        val isUrl = sel.startsWith("http://") || sel.startsWith("https://")
        return when {
            sel.isEmpty() -> splice(s, "[]()", s.lo + 1)
            isUrl -> splice(s, "[]($sel)", s.lo + 1)
            else -> splice(s, "[$sel]()", s.lo + sel.length + 3)
        }
    }

    fun insertImage(s: EditState): EditState {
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
