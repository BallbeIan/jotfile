package app.jotfile.notes.editor

import android.content.Context
import android.graphics.Typeface
import android.text.Editable
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.CharacterStyle
import android.text.style.MetricAffectingSpan
import android.text.style.UpdateAppearance
import android.util.TypedValue
import android.view.Choreographer
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.OverScroller
import androidx.core.graphics.ColorUtils
import app.jotfile.core.edit.EditState
import app.jotfile.core.markdown.MarkdownScanner
import app.jotfile.core.markdown.MdSpan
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

/** Common type of all styling spans, so they can be found together. */
interface MdTag { val kind: SpanKind }

private val METRIC_KINDS = setOf(
    SpanKind.Heading1, SpanKind.Heading2, SpanKind.Heading3, SpanKind.Heading4,
    SpanKind.Bold, SpanKind.Italic, SpanKind.Code, SpanKind.CodeBlock,
)

fun newMdSpan(kind: SpanKind, theme: MdTheme): Any = if (kind in METRIC_KINDS) MdMetricSpan(kind, theme) else MdPaintSpan(kind, theme)

/**
 * Styles that change glyph size or font (headings, bold, italic, code). These make the text layout reflow whenever
 * they are added, removed or shifted by typing, so they must be kept few: only the visible part of the note has spans.
 */
class MdMetricSpan(override val kind: SpanKind, private val theme: MdTheme) : MetricAffectingSpan(), MdTag {
    override fun updateMeasureState(tp: TextPaint) = apply(tp)
    override fun updateDrawState(tp: TextPaint) = apply(tp)

    private fun apply(tp: TextPaint) {
        when (kind) {
            SpanKind.Heading1 -> { tp.textSize *= 1.6f; style(tp, Typeface.BOLD) }
            SpanKind.Heading2 -> { tp.textSize *= 1.3f; style(tp, Typeface.BOLD) }
            SpanKind.Heading3 -> { tp.textSize *= 1.12f; style(tp, Typeface.BOLD) }
            SpanKind.Heading4, SpanKind.Bold -> style(tp, Typeface.BOLD)
            SpanKind.Italic -> style(tp, Typeface.ITALIC)
            SpanKind.Code, SpanKind.CodeBlock -> { tp.typeface = Typeface.MONOSPACE; tp.textSize *= 0.9f; tp.bgColor = theme.codeBg }
            else -> {}
        }
    }

    private fun style(tp: TextPaint, flag: Int) {
        val base = tp.typeface ?: Typeface.DEFAULT
        tp.typeface = Typeface.create(base, base.style or flag)
    }
}

/** Colour-only styles (dimmed syntax, links, strikethrough, quotes, front matter). Cheap: they never cause a reflow. */
class MdPaintSpan(override val kind: SpanKind, private val theme: MdTheme) : CharacterStyle(), UpdateAppearance, MdTag {
    override fun updateDrawState(tp: TextPaint) {
        when (kind) {
            SpanKind.Marker -> tp.color = theme.marker
            SpanKind.FrontMatter -> tp.color = theme.frontMatter
            SpanKind.Quote -> tp.color = theme.quote
            SpanKind.Strike -> tp.isStrikeThruText = true
            SpanKind.Link -> { tp.color = theme.accent; tp.isUnderlineText = true }
            SpanKind.Image -> tp.color = theme.accent
            else -> {}
        }
    }
}

/**
 * A plain EditText whose Markdown styling is kept up to date incrementally, and only for the visible part of the
 * note (plus a screen of margin each side). Spans exist only there because every layout-affecting span that
 * shifts while typing makes Android reflow, which freezes the app on a long note. After an edit only the changed
 * lines are compared with a fresh scan; scrolling styles newly visible text. Edits that touch a code fence or
 * front matter delimiter compare the whole styled range, since they can restyle lines further down.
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
    private var styledFrom = 0   // the range that currently carries spans
    private var styledTo = 0
    private var viewportPending = false

    /** Turning styling off removes every span, which separates styling problems from plain EditText behaviour. */
    var stylingEnabled = true
        set(on) {
            field = on
            val e = text ?: return
            if (!on) {
                for (sp in e.getSpans(0, e.length, MdTag::class.java)) e.removeSpan(sp)
                scanned = null
            } else {
                styledFrom = 0; styledTo = 0
                requestViewportCheck()
            }
        }
    private var scanned: List<MdSpan>? = null   // scan of the current text, reused when scrolling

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
        isVerticalScrollBarEnabled = true
        val pad = (16 * resources.displayMetrics.density).toInt()
        setPadding(pad, pad, pad, pad)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
                if (loading) return
                editStartNanos = System.nanoTime()
                structuralBefore = touchesStructure(s, start, start + count)
            }

            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                changeStart = start
                changeEnd = start + count
                if (loading) return
                val delta = count - before
                fun map(p: Int) = when { p <= start -> p; p >= start + before -> p + delta; else -> start + count }
                styledFrom = map(styledFrom)
                styledTo = map(styledTo)
            }

            override fun afterTextChanged(e: Editable) {
                if (loading) return
                val text = e.toString()
                val t0 = System.nanoTime()
                if (!stylingEnabled) {
                    if (!quiet) host?.onUserEdit(text, selectionStart, selectionEnd)
                    scheduleTiming()
                    return
                }
                val spans = MarkdownScanner.scan(text)
                val ls = lineStart(e, changeStart)
                val le = lineEnd(e, changeEnd)
                if (structuralBefore || touchesStructure(e, changeStart, changeEnd)) {
                    restyle(e, spans, minOf(ls, styledFrom), maxOf(le, styledTo))
                } else {
                    restyle(e, spans, ls, le)
                }
                scanned = spans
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

    /** Replaces the whole note (new note, or the first load). Styles the part around the caret before the first layout. */
    fun loadText(text: String, selStart: Int = 0, selEnd: Int = selStart) {
        val all = if (stylingEnabled) MarkdownScanner.scan(text) else emptyList()
        val from = (selStart - INITIAL_CHARS).coerceAtLeast(0)
        val to = (selStart + INITIAL_CHARS).coerceAtMost(text.length)
        val sb = SpannableStringBuilder(text)
        for (f in all) if (f.end > f.start && f.start < to && f.end > from) sb.setSpan(newMdSpan(f.kind, theme), f.start, f.end, flagsFor(f.kind))
        styledFrom = from
        styledTo = to
        scanned = all
        quiet = true; loading = true
        setText(sb, BufferType.EDITABLE)
        loading = false
        setSelection(selStart.coerceIn(0, text.length), selEnd.coerceIn(0, text.length))
        quiet = false
        requestViewportCheck()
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

    private companion object {
        const val INITIAL_CHARS = 2000
        const val MIN_MARGIN_CHARS = 1500
    }

    private fun flagsFor(kind: SpanKind): Int =
        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE or if (kind == SpanKind.Marker) (1 shl Spanned.SPAN_PRIORITY_SHIFT) else 0

    private data class Key(val start: Int, val end: Int, val kind: SpanKind)

    /** Makes the spans overlapping [from, to) match [fresh]: removes stale ones, adds missing ones, leaves the rest. */
    private fun restyle(e: Editable, fresh: List<MdSpan>, from0: Int, to0: Int) {
        val from = lineStart(e, from0)   // whole lines only: the scan lists a line's spans together
        val to = lineEnd(e, to0)
        fun inWindow(s: Int, en: Int) = if (from == to) s <= from && en >= from else s < to && en > from
        val have = HashMap<Key, Any>()
        for (sp in e.getSpans(from, to, MdTag::class.java)) {
            val s = e.getSpanStart(sp)
            val en = e.getSpanEnd(sp)
            if (!inWindow(s, en)) continue
            val k = Key(s, en, sp.kind)
            if (have.containsKey(k)) e.removeSpan(sp) else have[k] = sp
        }
        for (f in fresh) {
            if (f.start >= to && from != to) break            // the scan is in text order
            if (f.end <= f.start || !inWindow(f.start, f.end)) continue
            if (have.remove(Key(f.start, f.end, f.kind)) == null) e.setSpan(newMdSpan(f.kind, theme), f.start, f.end, flagsFor(f.kind))
        }
        for (sp in have.values) e.removeSpan(sp)
    }

    override fun onScrollChanged(horiz: Int, vert: Int, oldHoriz: Int, oldVert: Int) {
        super.onScrollChanged(horiz, vert, oldHoriz, oldVert)
        requestViewportCheck()
    }

    // An EditText drags but does not fling, so add it: the gesture detector watches the same touches.
    private val flinger = OverScroller(context)
    private val flingDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            val l = layout ?: return false
            val max = (l.height + compoundPaddingTop + compoundPaddingBottom - height).coerceAtLeast(0)
            if (max == 0) return false
            flinger.fling(0, scrollY, 0, -velocityY.toInt(), 0, 0, 0, max)
            postInvalidateOnAnimation()
            return false
        }
    })

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) flinger.forceFinished(true)
        flingDetector.onTouchEvent(event)
        return super.onTouchEvent(event)
    }

    override fun computeScroll() {
        super.computeScroll()
        if (flinger.computeScrollOffset()) {
            scrollTo(0, flinger.currY)
            postInvalidateOnAnimation()
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        requestViewportCheck()
    }

    // Posted, because changing spans while the view is drawing or scrolling would request a layout mid-frame.
    private fun requestViewportCheck() {
        if (viewportPending) return
        viewportPending = true
        post { viewportPending = false; styleViewport() }
    }

    /** Gives the visible text (plus a screen of margin) its spans and removes the spans far away from it. */
    private fun styleViewport() {
        val l = layout ?: return
        val e = text ?: return
        if (loading || e.isEmpty() || !stylingEnabled) return
        val top = (scrollY - compoundPaddingTop).coerceAtLeast(0)
        val v0 = l.getLineStart(l.getLineForVertical(top))
        val v1 = l.getLineEnd(l.getLineForVertical(top + height))
        if (v0 >= styledFrom && v1 <= styledTo) return
        val margin = maxOf(v1 - v0, MIN_MARGIN_CHARS)
        val from = lineStart(e, (v0 - margin).coerceAtLeast(0))
        val to = lineEnd(e, (v1 + margin).coerceAtMost(e.length))
        val fresh = scanned ?: MarkdownScanner.scan(e.toString()).also { scanned = it }
        restyle(e, fresh, from, to)
        for (sp in e.getSpans(0, e.length, MdTag::class.java)) {
            if (e.getSpanEnd(sp) <= from || e.getSpanStart(sp) >= to) e.removeSpan(sp)
        }
        styledFrom = from
        styledTo = to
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
