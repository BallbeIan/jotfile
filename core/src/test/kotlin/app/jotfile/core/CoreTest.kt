package app.jotfile.core

import app.jotfile.core.edit.EditState
import app.jotfile.core.edit.Formatting
import app.jotfile.core.edit.UndoHistory
import app.jotfile.core.markdown.MarkdownScanner
import app.jotfile.core.markdown.SpanKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoreTest {
    private fun spans(text: String, kind: SpanKind) =
        MarkdownScanner.scan(text).filter { it.kind == kind }.map { text.substring(it.start, it.end) }

    @Test fun headingKeepsMarkers() {
        assertEquals(listOf("## Title"), spans("## Title", SpanKind.Heading2))
        assertEquals(listOf("## "), spans("## Title", SpanKind.Marker))
        assertTrue(spans("#NoSpace", SpanKind.Heading1).isEmpty())
    }

    @Test fun emphasis() {
        assertEquals(listOf("bold"), spans("a **bold** b", SpanKind.Bold))
        assertEquals(listOf("it"), spans("a *it* b", SpanKind.Italic))
        assertTrue(spans("snake_case_name", SpanKind.Italic).isEmpty())
        assertEquals(listOf("a **b** c"), spans("*a **b** c*", SpanKind.Italic))
        assertEquals(listOf("b"), spans("*a **b** c*", SpanKind.Bold))
    }

    @Test fun codeAndFences() {
        assertEquals(listOf("x*y*"), spans("`x*y*`", SpanKind.Code))
        val t = "```kt\nval a = *1*\n```\nafter *x*"
        assertEquals(listOf("val a = *1*"), spans(t, SpanKind.CodeBlock))
        assertEquals(listOf("x"), spans(t, SpanKind.Italic))
    }

    @Test fun listsLinksFrontMatter() {
        assertEquals(listOf("- ", "[x]"), spans("- [x] done", SpanKind.Marker))
        assertEquals(listOf("text"), spans("see [text](http://a.b)", SpanKind.Link))
        assertEquals(listOf("---\nid: 1\n---"), spans("---\nid: 1\n---\nbody", SpanKind.FrontMatter))
        assertTrue(spans("---\nno end", SpanKind.FrontMatter).isEmpty())
    }

    @Test fun wrapToggle() {
        val bold = Formatting.toggleWrap(EditState("hello world", 0, 5), "**")
        assertEquals("**hello** world", bold.text)
        assertEquals("hello world", Formatting.toggleWrap(bold, "**").text)
        assertEquals("***x***", Formatting.toggleWrap(EditState("**x**", 2, 3), "*").text)
        assertEquals("**x**", Formatting.toggleWrap(EditState("***x***", 3, 4), "*").text)
        val empty = Formatting.toggleWrap(EditState("a  c", 2, 2), "**")
        assertEquals("a **** c", empty.text)
        assertEquals(4, empty.selEnd)
        assertEquals("a  c", Formatting.toggleWrap(empty, "**").text)
    }

    @Test fun linesAndHeading() {
        assertEquals("- a\n- b", Formatting.toggleLine(EditState("a\nb", 0, 3), Formatting.LineKind.Bullet).text)
        assertEquals("a\nb", Formatting.toggleLine(EditState("- a\n- b", 0, 7), Formatting.LineKind.Bullet).text)
        assertEquals("1. a\n2. b", Formatting.toggleLine(EditState("- a\n- b", 0, 7), Formatting.LineKind.Numbered).text)
        assertEquals("- [ ] a", Formatting.toggleLine(EditState("a", 0, 0), Formatting.LineKind.Checkbox).text)
        var s = EditState("title", 5, 5)
        s = Formatting.cycleHeading(s); assertEquals("# title", s.text); assertEquals(7, s.selEnd)
        s = Formatting.cycleHeading(Formatting.cycleHeading(s)); assertEquals("### title", s.text)
        assertEquals("title", Formatting.cycleHeading(s).text)
    }

    @Test fun linksInsert() {
        assertEquals("[word]()", Formatting.insertLink(EditState("word", 0, 4)).text)
        assertEquals(7, Formatting.insertLink(EditState("word", 0, 4)).selEnd)
        assertEquals("[](https://x.y)", Formatting.insertLink(EditState("https://x.y", 0, 11)).text)
    }

    @Test fun undoGroupsTyping() {
        val h = UndoHistory(EditState("", 0, 0))
        var t = ""
        for ((i, c) in "hello".withIndex()) { t += c; h.onChange(EditState(t, t.length, t.length), 100L * i) }
        assertEquals("", h.undo()!!.text)
        assertFalse(h.canUndo)
        assertEquals("hello", h.redo()!!.text)
        h.onChange(EditState("hello!", 6, 6), 10_000) // after a pause: new step
        assertEquals("hello", h.undo()!!.text)
        h.onChange(EditState("hello?", 6, 6), 10_001)
        assertFalse(h.canRedo)
    }
}
