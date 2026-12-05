package app.jotfile.notes.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Typeface
import android.text.Editable
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.TextWatcher
import android.graphics.Paint
import android.text.TextUtils
import android.text.style.CharacterStyle
import android.text.style.ReplacementSpan
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.text.style.MetricAffectingSpan
import android.text.style.UpdateAppearance
import android.util.TypedValue
import android.view.Choreographer
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.inputmethod.InputMethodManager
import android.widget.EdgeEffect
import android.widget.EditText
import android.widget.OverScroller
import androidx.core.graphics.ColorUtils
import androidx.core.widget.EdgeEffectCompat
import kotlin.math.abs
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

    /** Ranges of hidden syntax that are showing right now, because the cursor is in the same construct. */
    var active: List<IntRange> = emptyList()
    fun isShown(start: Int, end: Int) = active.any { start >= it.first && end <= it.last + 1 }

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

fun newMdSpan(kind: SpanKind, theme: MdTheme): Any = when {
    kind == SpanKind.Hidden -> MdHideSpan(theme)
    kind in METRIC_KINDS -> MdMetricSpan(kind, theme)
    else -> MdPaintSpan(kind, theme)
}

/**
 * Inline syntax (`**`, `#`, link addresses). Takes no room and draws nothing, except while the cursor is in the same
 * construct, when it shows dimmed. Whether it shows is looked up from [MdTheme.active] each time it is measured.
 */
class MdHideSpan(private val theme: MdTheme) : ReplacementSpan(), MdTag {
    override val kind = SpanKind.Hidden

    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int =
        if (theme.isShown(start, end)) Math.round(paint.measureText(text, start, end)) else 0

    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        if (!theme.isShown(start, end)) return
        val was = paint.color
        paint.color = theme.marker
        canvas.drawText(text, start, end, x, y.toFloat(), paint)
        paint.color = was
    }
}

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

    @android.annotation.SuppressLint("WrongConstant")   // flag is always Typeface.BOLD or ITALIC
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
            SpanKind.Image -> { tp.color = theme.accent; tp.isUnderlineText = true }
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
@android.annotation.SuppressLint("WrongConstant")   // Layout.BREAK_STRATEGY_SIMPLE is the same value as the LineBreaker one lint wants
class MarkdownEditText(context: Context, private val theme: MdTheme) : EditText(context) {
    interface Host {
        fun onUserEdit(text: String, selStart: Int, selEnd: Int)
        fun onSelection(selStart: Int, selEnd: Int)
        fun onTiming(styleMs: Double, editToFrameMs: Double)
        /** The user tapped a link: [address] is what is inside the parentheses, [text] what they saw. */
        fun onOpenLink(address: String, text: String)
    }

    var host: Host? = null
    private var constructed = false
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
    private var holdScroll = false   // true while styling-driven layout changes settle; see bringPointIntoView
    private var holdToken = 0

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
        hint = context.getString(R.string.note_hint)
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
                inEdit = true
                val delta = count - before
                fun map(p: Int) = when { p <= start -> p; p >= start + before -> p + delta; else -> start + count }
                styledFrom = map(styledFrom)
                styledTo = map(styledTo)
            }

            override fun afterTextChanged(e: Editable) {
                inEdit = false
                if (loading) return
                if (!quiet) holdScroll = false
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
                refreshActive(force = true)
                styleMs = (System.nanoTime() - t0) / 1e6
                if (!quiet) host?.onUserEdit(text, selectionStart, selectionEnd)
                scheduleTiming()
            }
        })
        constructed = true
    }

    private var sizeSp = 17f

    /** Changes the base text size (headings and code scale from it). */
    fun applyTextSize(sp: Float) {
        if (sp == sizeSp) return
        sizeSp = sp
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    }

    fun applyColors(textColor: Int, accentColor: Int) {
        if (theme.text == textColor && theme.accent == accentColor) return
        theme.set(textColor, accentColor)
        setTextColor(textColor)
        highlightColor = ColorUtils.setAlphaComponent(accentColor, 90)
        edgeTop.color = accentColor
        edgeBottom.color = accentColor
        invalidate()
    }

    /**
     * Replaces the whole note (new note, or the first load). The text goes in plain; the visible part is styled right
     * after the first layout through the same path as scrolling, which keeps the layout consistent with the spans.
     */
    fun loadText(text: String, selStart: Int = 0, selEnd: Int = selStart) {
        styledFrom = 0
        styledTo = 0
        scanned = if (stylingEnabled) MarkdownScanner.scan(text) else null
        quiet = true; loading = true
        setText(text, BufferType.EDITABLE)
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
        if (!quiet && !loading) { holdScroll = false; host?.onSelection(selStart, selEnd) }
        if (!loading) refreshActive()
    }

    override fun onFocusChanged(focused: Boolean, direction: Int, previouslyFocusedRect: android.graphics.Rect?) {
        super.onFocusChanged(focused, direction, previouslyFocusedRect)
        refreshActive()
    }

    /**
     * Inline syntax stays hidden unless you are typing in it: while the field has focus, the syntax of the construct
     * under the cursor (and only that) shows. Spans whose state changed are set again so the line is laid out afresh.
     */
    private var inEdit = false   // between a text change and its re-scan, the scan is stale: don't decide what to hide from it

    private fun refreshActive(force: Boolean = false) {
        if (!constructed || inEdit) return   // the EditText constructor already calls onSelectionChanged/onFocusChanged, before our fields exist
        val e = text ?: return
        val old = theme.active
        val lo = minOf(selectionStart, selectionEnd)
        val hi = maxOf(selectionStart, selectionEnd)
        val now = if (!isFocused || !stylingEnabled || lo < 0) emptyList() else
            scanned.orEmpty().filter { it.kind == SpanKind.Hidden && it.scopeStart <= lo && hi <= it.scopeEnd }.map { it.start until it.end }
        if (now == old && !force) return
        theme.active = now
        val changed = if (force) (old + now).distinct() else (old - now.toSet()) + (now - old.toSet())
        for (r in changed) {
            for (sp in e.getSpans(r.first, r.last + 1, MdHideSpan::class.java)) {
                val s = e.getSpanStart(sp)
                val en = e.getSpanEnd(sp)
                if (s >= r.first && en <= r.last + 1) e.setSpan(sp, s, en, e.getSpanFlags(sp))
            }
        }
    }

    /** Lets the keyboard capitalise the first letter after a heading, bullet or quote marker, as it does at the start of a sentence. */
    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val ic = super.onCreateInputConnection(outAttrs) ?: return null
        return object : InputConnectionWrapper(ic, true) {
            override fun getCursorCapsMode(reqModes: Int): Int {
                val base = super.getCursorCapsMode(reqModes)
                if (reqModes and TextUtils.CAP_MODE_SENTENCES == 0 || selectionStart < 0) return base
                val e = text ?: return base
                val from = lineStart(e, selectionStart)
                return if (BLOCK_START.matches(e.subSequence(from, selectionStart))) base or TextUtils.CAP_MODE_SENTENCES else base
            }
        }
    }

    /** The link under a tap, if any: (address, visible text). */
    private fun linkAt(offset: Int): Pair<String, String>? {
        val e = text ?: return null
        val link = scanned?.firstOrNull { it.kind == SpanKind.Link && offset >= it.start && offset <= it.end } ?: return null
        val sel = selectionStart
        if (sel in link.start..link.end && isFocused) return null   // already editing this link: a tap just moves the cursor
        val open = link.end + 2
        val close = if (open <= e.length) e.indexOf(')', open) else -1
        if (close < 0 || e.length < link.end + 2 || e[link.end] != ']' || e[link.end + 1] != '(') return null
        return e.substring(open, close) to e.substring(link.start, link.end)
    }

    /**
     * TextView scrolls the caret into view after any layout change. Scroll-time styling changes the layout, so while
     * it settles that would yank the view back to wherever the caret was left. Typing or moving the caret clears it.
     */
    override fun bringPointIntoView(offset: Int): Boolean = if (holdScroll) false else super.bringPointIntoView(offset)

    private fun holdScrollWhileSettling() {
        holdScroll = true
        val token = ++holdToken
        val c = Choreographer.getInstance()
        c.postFrameCallback { c.postFrameCallback { if (token == holdToken) holdScroll = false } }
    }

    // ---- styling ----

    private companion object {
        const val MIN_MARGIN_CHARS = 1500
        val BLOCK_START = Regex("""^\s*(#{1,6}|[-*+]|\d+[.)]|>)\s+(\[[ xX]]\s+)?""")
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

    // An EditText drags but does not fling or show overscroll, so add both. The gesture detector and the edge
    // effects watch the same touches that the EditText's own drag-scrolling handles.
    private val flinger = OverScroller(context)
    private val edgeTop = EdgeEffect(context)
    private val edgeBottom = EdgeEffect(context)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var dragged = false
    private var flingDirection = 0   // +1 towards the end of the note, -1 towards the start

    private fun scrollRange(): Int {
        val l = layout ?: return 0
        return (l.height + compoundPaddingTop + compoundPaddingBottom - height).coerceAtLeast(0)
    }

    private val flingDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            val max = scrollRange()
            if (max == 0) return false
            flingDirection = if (velocityY < 0) 1 else -1
            flinger.fling(0, scrollY, 0, -velocityY.toInt(), 0, 0, 0, max)
            postInvalidateOnAnimation()
            return false
        }
    })

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                flinger.forceFinished(true)
                downX = event.x; downY = event.y; lastY = event.y
                dragged = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragged && (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop)) dragged = true
                pullEdges(event.y - lastY, event.x)
                lastY = event.y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                edgeTop.onRelease()
                edgeBottom.onRelease()
                invalidate()
            }
        }
        flingDetector.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP && !dragged && !hasSelection() &&
            event.eventTime - event.downTime < ViewConfiguration.getLongPressTimeout()
        ) {
            val link = linkAt(getOffsetForPosition(event.x, event.y))
            if (link != null) {
                val cancel = MotionEvent.obtain(event)
                cancel.action = MotionEvent.ACTION_CANCEL
                super.onTouchEvent(cancel)
                cancel.recycle()
                host?.onOpenLink(link.first, link.second)
                return true
            }
        }
        // A touch that ends a drag must not count as a tap: TextView shows the keyboard when a touch ends on a
        // focused field, which is what happened when dragging past the top. (Not while a selection is being made.)
        if (event.actionMasked == MotionEvent.ACTION_UP && dragged && !hasSelection()) {
            val cancel = MotionEvent.obtain(event)
            cancel.action = MotionEvent.ACTION_CANCEL
            val handled = super.onTouchEvent(cancel)
            cancel.recycle()
            return handled
        }
        return super.onTouchEvent(event)
    }

    /** Feeds a finger drag that goes past either end of the note into the overscroll effect. */
    private fun pullEdges(dy: Float, x: Float) {
        if (height == 0 || width == 0) return
        val d = dy / height
        val at = x / width
        val range = scrollRange()
        if ((scrollY <= 0 && dy > 0) || (!edgeTop.isFinished && dy < 0)) EdgeEffectCompat.onPullDistance(edgeTop, d, at)
        if ((scrollY >= range && dy < 0) || (!edgeBottom.isFinished && dy > 0)) EdgeEffectCompat.onPullDistance(edgeBottom, -d, 1 - at)
        if (!edgeTop.isFinished || !edgeBottom.isFinished) postInvalidateOnAnimation()
    }

    override fun computeScroll() {
        super.computeScroll()
        if (flinger.computeScrollOffset()) {
            val y = flinger.currY
            scrollTo(0, y)
            if (flingDirection < 0 && y <= 0) {
                edgeTop.onAbsorb(flinger.currVelocity.toInt())
                flinger.abortAnimation()
            } else if (flingDirection > 0 && y >= scrollRange()) {
                edgeBottom.onAbsorb(flinger.currVelocity.toInt())
                flinger.abortAnimation()
            }
            postInvalidateOnAnimation()
        }
    }

    override fun draw(canvas: Canvas) {
        super.draw(canvas)
        // The canvas is already translated by the scroll position, as in ScrollView.draw.
        var more = false
        if (!edgeTop.isFinished) {
            val save = canvas.save()
            edgeTop.setSize(width, height)
            canvas.translate(scrollX.toFloat(), 0f)
            more = edgeTop.draw(canvas) || more
            canvas.restoreToCount(save)
        }
        if (!edgeBottom.isFinished) {
            val save = canvas.save()
            edgeBottom.setSize(width, height)
            canvas.translate(-width + scrollX.toFloat(), (scrollRange() + height).toFloat())
            canvas.rotate(180f, width.toFloat(), 0f)
            more = edgeBottom.draw(canvas) || more
            canvas.restoreToCount(save)
        }
        if (more) postInvalidateOnAnimation()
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

        // Remember which line is at the top of the screen, so a change in line heights above it can be compensated.
        val anchorLine = l.getLineForVertical(top)
        val anchorOffset = l.getLineStart(anchorLine)
        val anchorOnScreen = l.getLineTop(anchorLine) - (scrollY - compoundPaddingTop)
        holdScrollWhileSettling()

        restyle(e, fresh, from, to)
        for (sp in e.getSpans(0, e.length, MdTag::class.java)) {
            if (e.getSpanEnd(sp) <= from || e.getSpanStart(sp) >= to) e.removeSpan(sp)
        }
        styledFrom = from
        styledTo = to

        val after = layout ?: return
        val wanted = (after.getLineTop(after.getLineForOffset(anchorOffset)) - anchorOnScreen + compoundPaddingTop)
            .coerceIn(0, scrollRange())
        if (wanted != scrollY) {
            scrollTo(0, wanted)
            if (!flinger.isFinished) {
                // The running fling works in absolute positions: restart it from here with the same speed.
                val speed = flinger.currVelocity.toInt() * flingDirection
                flinger.forceFinished(true)
                flinger.fling(0, wanted, 0, speed, 0, 0, 0, scrollRange())
            }
        }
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
