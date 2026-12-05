package app.jotfile.notes.editor

import android.content.Context
import android.graphics.Typeface
import android.text.Editable
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.MetricAffectingSpan
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.core.graphics.ColorUtils
import app.jotfile.core.edit.EditState
import app.jotfile.core.markdown.MarkdownScanner
import app.jotfile.core.markdown.SpanKind
import app.jotfile.notes.R

/** Colours used by the styling spans. Spans read them at draw time, so a theme change only needs an invalidate. */
class MdTheme {
    var text = 0xFF000000.toInt(); private set
    var accent = 0xFFB45309.toInt(); private set
    var marker = 0; private set
    var quote = 0; private set
    var codeBg = 0; private set
    var frontMatter = 0; private set

    fun set(textColor: Int, accentColor: Int) {
        text = textColor; accent = accentColor
        marker = ColorUtils.setAlphaComponent(textColor, 82)
        quote = ColorUtils.setAlphaComponent(textColor, 166)
        codeBg = ColorUtils.setAlphaComponent(textColor, 20)
        frontMatter = ColorUtils.setAlphaComponent(textColor, 115)
    }
}

/** One styled range. Syntax characters ([SpanKind.Marker]) are dimmed; everything else is applied by kind. */
class MdStyleSpan(val kind: SpanKind, private val theme: MdTheme) : MetricAffectingSpan() {
    override fun updateMeasureState(tp: TextPaint) = apply(tp)
    override fun updateDrawState(tp: TextPaint) = apply(tp)

    private fun apply(tp: TextPaint) {
        when (kind) {
            SpanKind.Marker -> tp.color = theme.marker
            SpanKind.FrontMatter -> { tp.typeface = Typeface.MONOSPACE; tp.textSize *= 0.85f; tp.color = theme.frontMatter }
            SpanKind.Heading1 -> { tp.textSize *= 1.6f; style(tp, Typeface.BOLD) }
            SpanKind.Heading2 -> { tp.textSize *= 1.3f; style(tp, Typeface.BOLD) }
            SpanKind.Heading3 -> { tp.textSize *= 1.12f; style(tp, Typeface.BOLD) }
            SpanKind.Heading4, SpanKind.Bold -> style(tp, Typeface.BOLD)
            SpanKind.Italic -> style(tp, Typeface.ITALIC)
            SpanKind.Strike -> tp.isStrikeThruText = true
            SpanKind.Code, SpanKind.CodeBlock -> { tp.typeface = Typeface.MONOSPACE; tp.textSize *= 0.9f; tp.bgColor = theme.codeBg }
            SpanKind.Quote -> { tp.color = theme.quote; style(tp, Typeface.ITALIC) }
            SpanKind.Link -> { tp.color = theme.accent; tp.isUnderlineText = true }
            SpanKind.Image -> { tp.color = theme.accent; style(tp, Typeface.ITALIC) }
        }
    }

    private fun style(tp: TextPaint, flag: Int) {
        val base = tp.typeface ?: Typeface.DEFAULT
        tp.typeface = Typeface.create(base, base.style or flag)
    }
}

/**
 * A plain EditText whose Markdown styling is kept up to date incrementally: after an edit only the changed lines
 * are compared with the freshly scanned spans, so typing in a very long note stays cheap. (A Compose text field
 * relays out and restyles the whole note on every keystroke.) Edits that touch a code fence or front matter
 * delimiter can restyle lines further down, so those compare the whole note.
 */
class MarkdownEditText(context: Context, private val theme: MdTheme) : EditText(context) {
    interface Host {
        fun onUserEdit(text: String, selStart: Int, selEnd: Int)
        fun onSelection(selStart: Int, selEnd: Int)
        fun onTiming(styleMs: Double, editToFrameMs: Double)
    }

    var host: Host? = null
    private var quiet = false      // programmatic change: don't report to history
    private var loading = false    // bulk load: spans are set up front
    private var changeStart = 0
    private var changeEnd = 0
    private var structuralBefore = false
    private var editStartNanos = 0L
    private var styleMs = 0.0
    private var framePending = false

    init {
        background = null
        gravity = Gravity.TOP or Gravity.START
        typeface = resources.getFont(R.font.inter)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        setLineSpacing(0f, 1.25f)
        breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
        hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        val pad = (16 * resources.displayMetrics.density).toInt()
        setPadding(pad, pad, pad, pad)
        isVerticalScrollBarEnabled = true
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
                if (loading) return
                editStartNanos = System.nanoTime()
                structuralBefore = touchesStructure(s, start, start + count)
            }

            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                changeStart = start
                changeEnd = start + count
            }

            override fun afterTextChanged(e: Editable) {
                if (loading) return
                val text = e.toString()
                val t0 = System.nanoTime()
                if (structuralBefore || touchesStructure(e, changeStart, changeEnd)) {
                    restyle(e, text, 0, e.length)
                } else {
                    restyle(e, text, lineStart(e, changeStart), lineEnd(e, changeEnd))
                }
                styleMs = (System.nanoTime() - t0) / 1e6
                if (!quiet) host?.onUserEdit(text, selectionStart, selectionEnd)
                scheduleTiming()
            }
        })
    }

    fun applyColors(textColor: Int, accentColor: Int) {
        if (theme.text == textColor && theme.accent == accentColor) return
        theme.set(textColor, accentColor)
        setTextColor(textColor)
        highlightColor = ColorUtils.setAlphaComponent(accentColor, 90)
        invalidate()
    }

    /** Replaces the whole note (new note, or the first load). Styles everything once, before the first layout. */
    fun loadText(text: String, selStart: Int = 0, selEnd: Int = selStart) {
        val sb = SpannableStringBuilder(text)
        for (f in MarkdownScanner.scan(text)) if (f.end > f.start) sb.setSpan(MdStyleSpan(f.kind, theme), f.start, f.end, flagsFor(f.kind))
        quiet = true; loading = true
        setText(sb, BufferType.EDITABLE)
        loading = false
        setSelection(selStart.coerceIn(0, text.length), selEnd.coerceIn(0, text.length))
        quiet = false
    }

    /** Moves the text to [s] by replacing only the part that differs, so spans and layout elsewhere are kept. */
    fun setEditState(s: EditState) {
        quiet = true
        val e = text
        val old = e.toString()
        var p = 0
        val max = minOf(old.length, s.text.length)
        while (p < max && old[p] == s.text[p]) p++
        var q = 0
        while (q < max - p && old[old.length - 1 - q] == s.text[s.text.length - 1 - q]) q++
        if (old != s.text) {
            e.replace(p, old.length - q, s.text, p, s.text.length - q)
            if (isFocused) context.getSystemService(InputMethodManager::class.java)?.restartInput(this)
        }
        setSelection(s.selStart.coerceIn(0, s.text.length), s.selEnd.coerceIn(0, s.text.length))
        quiet = false
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        if (!quiet && !loading) host?.onSelection(selStart, selEnd)
    }

    // ---- styling ----

    private fun flagsFor(kind: SpanKind): Int =
        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE or if (kind == SpanKind.Marker) (1 shl Spanned.SPAN_PRIORITY_SHIFT) else 0

    private data class Key(val start: Int, val end: Int, val kind: SpanKind)

    /** Makes the spans overlapping [from, to) match a fresh scan: removes stale ones, adds missing ones, leaves the rest. */
    private fun restyle(e: Editable, text: String, from: Int, to: Int) {
        fun inWindow(s: Int, en: Int) = if (from == to) s <= from && en >= from else s < to && en > from
        val have = HashMap<Key, MdStyleSpan>()
        for (sp in e.getSpans(from, to, MdStyleSpan::class.java)) {
            val s = e.getSpanStart(sp)
            val en = e.getSpanEnd(sp)
            if (!inWindow(s, en)) continue
            val k = Key(s, en, sp.kind)
            if (have.containsKey(k)) e.removeSpan(sp) else have[k] = sp
        }
        for (f in MarkdownScanner.scan(text)) {
            if (f.end <= f.start || !inWindow(f.start, f.end)) continue
            if (have.remove(Key(f.start, f.end, f.kind)) == null) e.setSpan(MdStyleSpan(f.kind, theme), f.start, f.end, flagsFor(f.kind))
        }
        for (sp in have.values) e.removeSpan(sp)
    }

    /** True when the lines around [a, b) hold a code fence or a `---` line, which can change styling further down. */
    private fun touchesStructure(cs: CharSequence, a: Int, b: Int): Boolean {
        val from = lineStart(cs, a)
        val to = lineEnd(cs, b)
        var i = from
        var run = 0
        var runChar = ' '
        var atLineStart = true
        var dashes = 0
        while (i < to) {
            val c = cs[i]
            if (c == '\n') { atLineStart = true; dashes = 0; run = 0 }
            else {
                if (atLineStart) {
                    if (c == '-') { if (++dashes >= 3) return true } else if (c != ' ') atLineStart = false
                }
                if (c == '`' || c == '~') {
                    run = if (c == runChar) run + 1 else 1
                    runChar = c
                    if (run >= 3) return true
                } else run = 0
            }
            i++
        }
        return false
    }

    private fun lineStart(cs: CharSequence, pos: Int): Int {
        var i = pos.coerceIn(0, cs.length)
        while (i > 0 && cs[i - 1] != '\n') i--
        return i
    }

    private fun lineEnd(cs: CharSequence, pos: Int): Int {
        var i = pos.coerceIn(0, cs.length)
        while (i < cs.length && cs[i] != '\n') i++
        return i
    }

    // ---- timing read-out (prototype) ----

    private fun scheduleTiming() {
        if (framePending) return
        framePending = true
        val c = Choreographer.getInstance()
        c.postFrameCallback { c.postFrameCallback {
            framePending = false
            host?.onTiming(styleMs, (System.nanoTime() - editStartNanos) / 1e6)
        } }
    }
}
