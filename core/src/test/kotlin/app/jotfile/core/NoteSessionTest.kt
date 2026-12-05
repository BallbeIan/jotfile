package app.jotfile.core

import app.jotfile.core.note.NoteRepository
import app.jotfile.core.note.SaveResult
import app.jotfile.core.storage.InMemoryNoteStorage
import app.jotfile.core.util.Clock
import app.jotfile.core.util.IdGenerator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoteSessionTest {
    private val st = InMemoryNoteStorage()
    private var idCounter = 0
    private var now = 1_796_465_280_000L
    private val repo = NoteRepository(st, IdGenerator { "id-${++idCounter}" }, Clock { now })

    @Test fun newNoteCreatesNothingUntilThereIsText() {
        val s = repo.newNote()
        assertEquals(SaveResult.Unchanged, s.save(""))
        assertEquals(SaveResult.Unchanged, s.save("  \n"))
        assertTrue(repo.listNotes().isEmpty())
        assertNull(s.path)
    }

    @Test fun firstSaveNamesFileFromTitleAndAddsFrontMatter() {
        val s = repo.newNote()
        val r = s.save("# Shopping: list?\n\n- milk\n")
        assertIs<SaveResult.Saved>(r)
        assertEquals("Shopping list.md", s.fileName)
        assertEquals(
            "---\nid: id-1\ncreated: 2026-12-05T10:08:00Z\ntags: []\npinned: false\n---\n# Shopping: list?\n\n- milk\n",
            st.read("Shopping list.md"),
        )
    }

    @Test fun openingNeverWrites() {
        st.write("Old.md", "plain text, no front matter\n")
        val before = st.lastModified("Old.md")
        val s = repo.open("Old.md")
        assertEquals("plain text, no front matter\n", s.body)
        assertEquals(SaveResult.Unchanged, s.save(s.body))
        assertEquals(before, st.lastModified("Old.md"))
        assertEquals("plain text, no front matter\n", st.read("Old.md"))
    }

    @Test fun editingAFileWithoutFrontMatterAddsIt() {
        st.write("Old.md", "plain text\n")
        val s = repo.open("Old.md")
        s.save("plain text\nsecond line\n")
        val raw = st.read("Old.md")!!
        assertTrue(raw.startsWith("---\nid: id-1\ncreated: "))
        assertTrue(raw.endsWith("---\nplain text\nsecond line\n"))
    }

    @Test fun unknownFieldsSurviveAnEditExactly() {
        val original = "---\ntitle: Keep me\nweird:   spacing  \n# note\nlist:\n  - a\n---\nbody\n"
        st.write("X.md", original)
        val s = repo.open("X.md")
        s.save("body\nmore\n")
        val raw = st.read("X.md")!!
        // Only an id was added; every original line is still there, in order and unchanged.
        assertEquals(original.replace("list:\n  - a\n", "list:\n  - a\nid: id-1\n").replace("body\n", "body\nmore\n"), raw)
    }

    @Test fun pinAndTagsRewriteJustTheFrontMatter() {
        st.write("P.md", "---\nid: p1\ntags: []\npinned: false\n---\nbody")
        val s = repo.open("P.md")
        s.setPinned(true)
        s.setTags(listOf("x", "y"))
        assertIs<SaveResult.Saved>(s.save("body"))
        assertEquals("---\nid: p1\ntags: [x, y]\npinned: true\n---\nbody", st.read("P.md"))
    }

    @Test fun duplicateTitlesGetNumbersEvenWhenOnlyCaseDiffers() {
        repo.newNote().also { it.save("Ideas") }
        val b = repo.newNote().also { it.save("ideas") }
        val c = repo.newNote().also { it.save("IDEAS") }
        assertEquals("ideas 2.md", b.fileName)
        assertEquals("IDEAS 3.md", c.fileName)
    }

    @Test fun noteMadeHereFollowsItsTitle() {
        val s = repo.newNote()
        s.save("Draft")
        s.save("Draft of a plan")
        assertEquals("Draft of a plan.md", s.fileName)
        assertEquals(1, repo.listNotes().size)
        assertTrue(st.read("Draft of a plan.md")!!.endsWith("Draft of a plan"))
    }

    @Test fun existingFileKeepsItsNameUnlessTheTitleIsEdited() {
        st.write("Meeting notes 2024.md", "Quarterly review\n\ntext\n")
        val s = repo.open("Meeting notes 2024.md")
        s.save("Quarterly review\n\nmore text\n")
        assertEquals("Meeting notes 2024.md", s.fileName)
        s.save("Q4 review\n\nmore text\n")
        assertEquals("Q4 review.md", s.fileName)
        assertFalse(st.exists("Meeting notes 2024.md"))
    }

    @Test fun renameNeverOverwritesAnotherNote() {
        st.write("Other.md", "other")
        val s = repo.newNote()
        s.save("Mine")
        s.save("Other")
        assertEquals("Other 2.md", s.fileName)
        assertEquals("other", st.read("Other.md"))
    }

    @Test fun changedOnDiskMeansBothVersionsAreKept() {
        val s = repo.newNote()
        s.save("Plan\n\nv1\n")
        val path = s.path!!
        st.write(path, st.read(path)!! + "added by sync\n")  // another app edits the file
        val outside = st.read(path)

        val r = s.save("Plan\n\nv2 mine\n")
        assertIs<SaveResult.SavedAsConflictCopy>(r)
        assertEquals(outside, st.read(path), "the other version is untouched")
        assertTrue(r.path.contains("(conflicted copy"))
        assertTrue(st.read(r.path)!!.contains("v2 mine"))
        assertTrue(!st.read(r.path)!!.contains("id: id-1"), "the copy has its own id")
        assertEquals(listOf(path), repo.conflicts().map { it.originalPath })

        // Later saves go to the copy and do not touch the original again.
        s.save("Plan\n\nv3 mine\n")
        assertEquals(outside, st.read(path))
        assertTrue(st.read(r.path)!!.contains("v3 mine"))
    }

    @Test fun deletedWhileEditingIsRestored() {
        val s = repo.newNote()
        s.save("Gone soon")
        st.delete(s.path!!)
        val r = s.save("Gone soon, edited")
        assertIs<SaveResult.Saved>(r)
        assertTrue(st.read(s.path!!)!!.endsWith("Gone soon, edited"))
    }

    @Test fun bomAndCrlfAreKept() {
        st.write("W.md", "﻿---\r\nid: w\r\n---\r\nline\r\n")
        val s = repo.open("W.md")
        s.setPinned(true)
        s.save("line\r\n")
        assertEquals("﻿---\r\nid: w\r\npinned: true\r\n---\r\nline\r\n", st.read("W.md"))
    }

    @Test fun listingSkipsAttachmentsAndOtherFiles() {
        st.write("a.md", "a"); st.write("b.txt", "b"); st.write("attachments/pic.md", "no"); st.write("F/c.md", "c"); st.write(".hidden.md", "h")
        assertEquals(setOf("a.md", "F/c.md"), repo.listNotes().map { it.path }.toSet())
    }
}
