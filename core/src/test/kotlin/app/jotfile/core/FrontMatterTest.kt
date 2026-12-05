package app.jotfile.core

import app.jotfile.core.note.FrontMatter
import app.jotfile.core.note.NoteFormat
import app.jotfile.core.util.IsoTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FrontMatterTest {
    private val obsidian = "---\nid: 6f1c\ncreated: 2024-01-02T03:04:05Z\ntags:\n  - work\n  - \"deep dive\"\npinned: true\n" +
        "aliases: [A, B]\n# keep this comment\ncssclasses:\n  - wide\n---\nBody line\n"

    @Test fun readsKnownFields() {
        val fm = NoteFormat.parse(obsidian).frontMatter!!
        assertEquals("6f1c", fm.id)
        assertEquals("2024-01-02T03:04:05Z", fm.created)
        assertEquals(listOf("work", "deep dive"), fm.tags)
        assertTrue(fm.pinned)
        assertEquals("Body line\n", NoteFormat.parse(obsidian).body)
    }

    @Test fun roundTripIsByteExact() {
        for (raw in listOf(obsidian, obsidian.replace("\n", "\r\n"), "﻿$obsidian", "---\nid: x\n---", "---\n---\nbody", "no front matter\n", "")) {
            val p = NoteFormat.parse(raw)
            assertEquals(raw, NoteFormat.compose(p.bom, p.frontMatter, p.body), "round trip of: ${raw.take(30)}")
        }
    }

    @Test fun changingOneFieldLeavesEverythingElseExact() {
        val p = NoteFormat.parse(obsidian)
        val changed = p.frontMatter!!.withPinned(false)
        assertEquals(obsidian.replace("pinned: true", "pinned: false"), NoteFormat.compose(false, changed, p.body))
        // Block style tags stay block style, with the same indentation.
        val tagged = p.frontMatter!!.withTags(listOf("work", "new tag"))
        assertEquals(
            obsidian.replace("  - \"deep dive\"", "  - \"new tag\""),
            NoteFormat.compose(false, tagged, p.body),
        )
    }

    @Test fun tagFormats() {
        fun tags(yaml: String) = NoteFormat.parse("---\n$yaml\n---\n").frontMatter!!.tags
        assertEquals(listOf("a", "b"), tags("tags: [a, b]"))
        assertEquals(listOf("a", "b"), tags("tags: a, b"))
        assertEquals(listOf("a", "b"), tags("tags: #a #b"))  // strictly a YAML comment, read leniently
        assertEquals(listOf("a"), tags("tags: a # note"))
        assertEquals(listOf("a"), tags("tags: \"a\""))
        assertEquals(emptyList(), tags("tags: []"))
        assertEquals(emptyList(), tags("title: x"))
    }

    @Test fun newTagsAreWrittenInlineAndQuotedWhenNeeded() {
        val fm = FrontMatter.create("id1", "2024-01-01T00:00:00Z").withTags(listOf("#one", "two words", "one"))
        assertEquals(listOf("one", "two words"), fm.tags)
        assertTrue(fm.render().contains("tags: [one, \"two words\"]"))
    }

    @Test fun missingFieldsAreAppended() {
        val p = NoteFormat.parse("---\ntitle: Hello\n---\nbody")
        val fm = p.frontMatter!!.withId("abc")
        assertEquals("---\ntitle: Hello\nid: abc\n---\n", fm.render())
    }

    @Test fun noFrontMatter() {
        assertNull(NoteFormat.parse("Just text\n---\nmore\n").frontMatter)
        assertNull(NoteFormat.parse("---\nunterminated: yes\nbody").frontMatter)
        // Two horizontal rules are not front matter.
        assertNull(NoteFormat.parse("---\nsome words\n---\nafter").frontMatter)
        assertNotNull(NoteFormat.parse("---\n---\nafter").frontMatter)
    }

    @Test fun crlfIsKept() {
        val raw = "---\r\nid: x\r\n---\r\nBody\r\n"
        val p = NoteFormat.parse(raw)
        assertEquals("\r\n", p.frontMatter!!.newline)
        assertEquals("---\r\nid: x\r\npinned: true\r\n---\r\nBody\r\n", NoteFormat.compose(false, p.frontMatter!!.withPinned(true), p.body))
    }

    @Test fun titles() {
        assertEquals("Hello world", NoteFormat.titleOf("# Hello **world**\n\nbody"))
        assertEquals("Buy milk", NoteFormat.titleOf("\n\n- [ ] Buy milk"))
        assertEquals("See site", NoteFormat.titleOf("> [See site](http://x.y)"))
        assertEquals("Real title", NoteFormat.titleOf("---\n***\nReal title"))
        assertEquals("", NoteFormat.titleOf("  \n\n"))
    }

    @Test fun isoTime() {
        assertEquals("1970-01-01T00:00:00Z", IsoTime.format(0))
        assertEquals("2024-02-29T23:59:59Z", IsoTime.format(1_709_251_199_000))
        assertEquals("20261205-100800", IsoTime.stamp(1_796_465_280_000))
    }
}
