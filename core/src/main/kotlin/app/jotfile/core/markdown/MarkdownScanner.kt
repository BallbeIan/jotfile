package app.jotfile.core.markdown

/**
 * What a styled range of the note is. Syntax characters are [Marker] (always shown, dimmed: list bullets, quotes, fences) or
 * [Hidden] (inline syntax like `**`, `#` and link addresses: the editor hides it unless the cursor is in the same construct).
 */
enum class SpanKind {
    Marker, Hidden, FrontMatter,
    Heading1, Heading2, Heading3, Heading4,
    Bold, Italic, Strike, Code, CodeBlock, Quote, Link, Image,
}

/** [scopeStart]..[scopeEnd] is the whole construct a [SpanKind.Hidden] range belongs to; it is shown while the cursor is inside it. */
data class MdSpan(val start: Int, val end: Int, val kind: SpanKind, val scopeStart: Int = start, val scopeEnd: Int = end)

/**
 * Line-based Markdown scanner. Never changes the text, only reports ranges to style. Linear in the text length.
 * Deliberately a small subset: headings, emphasis, strike, inline and fenced code, quotes, lists, checkboxes,
 * rules, links, images and a leading front matter block.
 */
object MarkdownScanner {
    fun scan(text: String): List<MdSpan> {
        val out = ArrayList<MdSpan>()
        val n = text.length
        var pos = 0
        val fmEnd = frontMatterEnd(text)
        if (fmEnd > 0) {
            out += MdSpan(0, fmEnd, SpanKind.FrontMatter)
            pos = fmEnd
        }
        var fence = 0.toChar()
        while (pos < n) {
            val nl = text.indexOf('\n', pos)
            val lineEnd = if (nl < 0) n else nl
            var end = lineEnd
            if (end > pos && text[end - 1] == '\r') end--
            fence = scanLine(text, pos, end, fence, out)
            pos = if (nl < 0) n else nl + 1
        }
        return out
    }

    /** End offset (before the newline) of a leading `---` ... `---` block, or -1 when there is none. */
    private fun frontMatterEnd(text: String): Int {
        if (!text.startsWith("---")) return -1
        var pos = 0
        var first = true
        while (pos <= text.length) {
            val nl = text.indexOf('\n', pos)
            val lineEnd = if (nl < 0) text.length else nl
            val line = text.substring(pos, lineEnd).trimEnd()
            if (first) {
                if (line != "---") return -1
                first = false
            } else if (line == "---" || line == "...") {
                return lineEnd
            }
            if (nl < 0) return -1
            pos = nl + 1
        }
        return -1
    }

    /** Scans one line, returns the fence state (0 = not in a code block, else the fence character). */
    private fun scanLine(t: String, start: Int, end: Int, fence: Char, out: MutableList<MdSpan>): Char {
        var ts = start
        while (ts < end && (t[ts] == ' ' || t[ts] == '\t')) ts++
        val indent = ts - start

        if (fence != 0.toChar()) {
            if (isFence(t, ts, end, fence)) out += MdSpan(start, end, SpanKind.Marker)
            else if (end > start) out += MdSpan(start, end, SpanKind.CodeBlock)
            return if (isFence(t, ts, end, fence)) 0.toChar() else fence
        }
        if (indent < 4 && ts < end && (isFence(t, ts, end, '`') || isFence(t, ts, end, '~'))) {
            out += MdSpan(start, end, SpanKind.Marker)
            return t[ts]
        }
        if (ts >= end) return fence

        // Heading
        if (indent < 4 && t[ts] == '#') {
            var level = 0
            while (ts + level < end && t[ts + level] == '#') level++
            if (level in 1..6 && (ts + level == end || t[ts + level] == ' ')) {
                val contentStart = if (ts + level < end) ts + level + 1 else end
                val kind = when (level) { 1 -> SpanKind.Heading1; 2 -> SpanKind.Heading2; 3 -> SpanKind.Heading3; else -> SpanKind.Heading4 }
                out += MdSpan(ts, end, kind)
                out += MdSpan(ts, contentStart, SpanKind.Hidden, ts, end)
                inline(t, contentStart, end, out)
                return fence
            }
        }
        // Quote
        if (indent < 4 && t[ts] == '>') {
            val contentStart = if (ts + 1 < end && t[ts + 1] == ' ') ts + 2 else ts + 1
            out += MdSpan(ts, contentStart, SpanKind.Marker)
            if (contentStart < end) out += MdSpan(contentStart, end, SpanKind.Quote)
            inline(t, contentStart, end, out)
            return fence
        }
        // Horizontal rule
        if (isRule(t, ts, end)) {
            out += MdSpan(ts, end, SpanKind.Marker)
            return fence
        }
        // List item, optionally a checkbox
        var p = ts
        val c = t[ts]
        if ((c == '-' || c == '*' || c == '+') && ts + 1 < end && t[ts + 1] == ' ') {
            p = ts + 2
        } else if (c.isAsciiDigit()) {
            var d = ts
            while (d < end && t[d].isAsciiDigit()) d++
            if (d < end && (t[d] == '.' || t[d] == ')') && d + 1 < end && t[d + 1] == ' ') p = d + 2
        }
        if (p > ts) {
            out += MdSpan(ts, p, SpanKind.Marker)
            if (p + 1 < end && t[p] == '[') {
                val len = if (t[p + 1] == ']') 2 else if (p + 2 < end && (t[p + 1] == ' ' || t[p + 1] == 'x' || t[p + 1] == 'X') && t[p + 2] == ']') 3 else 0
                if (len > 0 && (p + len == end || t[p + len] == ' ')) {
                    out += MdSpan(p, p + len, SpanKind.Marker)
                    p += len
                }
            }
            inline(t, p, end, out)
            return fence
        }
        inline(t, start, end, out)
        return fence
    }

    private fun Char.isAsciiDigit() = this in '0'..'9'

    private fun isFence(t: String, ts: Int, end: Int, ch: Char): Boolean {
        if (ts + 3 > end) return false
        if (t[ts] != ch || t[ts + 1] != ch || t[ts + 2] != ch) return false
        // A closing fence may only be the fence characters (an opening one may carry a language).
        return true
    }

    private fun isRule(t: String, ts: Int, end: Int): Boolean {
        val c = t[ts]
        if (c != '-' && c != '*' && c != '_') return false
        var count = 0
        for (i in ts until end) {
            if (t[i] == c) count++ else if (t[i] != ' ') return false
        }
        return count >= 3
    }

    private fun inline(t: String, from: Int, to: Int, out: MutableList<MdSpan>) {
        var i = from
        while (i < to) {
            val c = t[i]
            when {
                c == '\\' -> i += 2
                c == '`' -> i = code(t, i, to, out)
                c == '!' && i + 1 < to && t[i + 1] == '[' -> i = link(t, i, to, out, image = true)
                c == '[' -> i = link(t, i, to, out, image = false)
                c == '*' || c == '_' -> i = emphasis(t, i, to, out)
                c == '~' && i + 1 < to && t[i + 1] == '~' -> i = strike(t, i, to, out)
                else -> i++
            }
        }
    }

    private fun code(t: String, i: Int, to: Int, out: MutableList<MdSpan>): Int {
        var k = 0
        while (i + k < to && t[i + k] == '`') k++
        var j = i + k
        while (j < to) {
            if (t[j] == '`') {
                var r = 0
                while (j + r < to && t[j + r] == '`') r++
                if (r == k) {
                    if (j > i + k) out += MdSpan(i + k, j, SpanKind.Code)
                    out += MdSpan(i, i + k, SpanKind.Hidden, i, j + k)
                    out += MdSpan(j, j + k, SpanKind.Hidden, i, j + k)
                    return j + k
                }
                j += r
            } else j++
        }
        return i + k
    }

    private fun emphasis(t: String, i: Int, to: Int, out: MutableList<MdSpan>): Int {
        val c = t[i]
        var run = 0
        while (i + run < to && t[i + run] == c) run++
        val k = minOf(run, 3)
        val after = i + run
        val canOpen = after < to && !t[after].isWhitespace() &&
            !(c == '_' && i > 0 && t[i - 1].isLetterOrDigit())
        if (canOpen) {
            val open = i + (run - k) // for runs longer than 3 the extra characters stay plain
            var j = after
            while (j < to) {
                if (t[j] == '\\') { j += 2; continue }
                if (t[j] == c) {
                    var r = 0
                    while (j + r < to && t[j + r] == c) r++
                    val closes = r == k && j > after && !t[j - 1].isWhitespace() &&
                        !(c == '_' && j + r < to && t[j + r].isLetterOrDigit())
                    if (closes) {
                        val cs = open + k
                        if (k != 2) out += MdSpan(cs, j, SpanKind.Italic)
                        if (k >= 2) out += MdSpan(cs, j, SpanKind.Bold)
                        out += MdSpan(open, cs, SpanKind.Hidden, open, j + k)
                        out += MdSpan(j, j + k, SpanKind.Hidden, open, j + k)
                        inline(t, cs, j, out)
                        return j + k
                    }
                    j += r
                } else if (t[j] == '`') {
                    j = skipCode(t, j, to)
                } else j++
            }
        }
        return after
    }

    private fun skipCode(t: String, i: Int, to: Int): Int {
        var k = 0
        while (i + k < to && t[i + k] == '`') k++
        var j = i + k
        while (j < to) {
            if (t[j] == '`') {
                var r = 0
                while (j + r < to && t[j + r] == '`') r++
                if (r == k) return j + r
                j += r
            } else j++
        }
        return i + k
    }

    private fun strike(t: String, i: Int, to: Int, out: MutableList<MdSpan>): Int {
        val close = t.indexOf("~~", i + 2)
        if (close < 0 || close + 2 > to || close == i + 2) return i + 2
        out += MdSpan(i + 2, close, SpanKind.Strike)
        out += MdSpan(i, i + 2, SpanKind.Hidden, i, close + 2)
        out += MdSpan(close, close + 2, SpanKind.Hidden, i, close + 2)
        return close + 2
    }

    private fun link(t: String, i: Int, to: Int, out: MutableList<MdSpan>, image: Boolean): Int {
        val open = if (image) i + 1 else i
        var close = open + 1
        while (close < to && t[close] != ']') close++
        if (close >= to || close + 1 >= to || t[close + 1] != '(') return open + 1
        val paren = t.indexOf(')', close + 2)
        if (paren < 0 || paren >= to) return open + 1
        out += MdSpan(open + 1, close, if (image) SpanKind.Image else SpanKind.Link)
        // With no text there would be nothing left to see, so the syntax stays visible.
        val syntax = if (close > open + 1) SpanKind.Hidden else SpanKind.Marker
        out += MdSpan(i, open + 1, syntax, i, paren + 1)
        out += MdSpan(close, paren + 1, syntax, i, paren + 1)
        return paren + 1
    }
}
