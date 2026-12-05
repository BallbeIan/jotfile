package app.jotfile.core

import app.jotfile.core.note.NoteFormat
import app.jotfile.core.note.NoteListing
import app.jotfile.core.note.NoteRepository
import app.jotfile.core.note.NoteSummaries
import app.jotfile.core.note.NoteSummary
import app.jotfile.core.note.SearchQuery
import app.jotfile.core.note.SortOrder
import app.jotfile.core.storage.InMemoryNoteStorage
import app.jotfile.core.util.Clock
import app.jotfile.core.util.IdGenerator
import app.jotfile.core.util.IsoTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ListingTest {
    private fun note(path: String, title: String = path, tags: List<String> = emptyList(), pinned: Boolean = false, created: Long = 0, modified: Long = 0) =
        NoteSummary(path, title, "", tags, pinned, created, modified)

    @Test fun summaryFromAFile() {
        val raw = "---\nid: a\ncreated: 2024-01-02T03:04:05Z\ntags: [x, y]\npinned: true\n---\n# Plan\n\nFirst **point** here\n- second\n```\n"
        val s = NoteSummaries.of("Work/Plan.md", NoteFormat.parse(raw), 99)
        assertEquals("Plan", s.title)
        assertEquals("First point here second", s.preview)
        assertEquals(listOf("x", "y"), s.tags)
        assertTrue(s.pinned)
        assertEquals(1_704_164_645_000, s.createdMillis)
        assertEquals("Work", s.folder)
        // No text: fall back to the file name; no front matter: created = modified.
        val e = NoteSummaries.of("Empty.md", NoteFormat.parse(""), 7)
        assertEquals("Empty", e.title)
        assertEquals(7, e.createdMillis)
    }

    @Test fun isoParsing() {
        assertEquals(0L, IsoTime.parse("1970-01-01T00:00:00Z"))
        assertEquals(1_704_164_645_000, IsoTime.parse("2024-01-02T03:04:05Z"))
        assertEquals(1_704_164_645_000, IsoTime.parse("2024-01-02T04:04:05+01:00"))
        assertEquals(1_704_164_645_000, IsoTime.parse("2024-01-01T22:04:05-0500"))
        assertEquals(1_704_164_640_000, IsoTime.parse("2024-01-02 03:04"))
        assertEquals(1_704_153_600_000, IsoTime.parse("2024-01-02"))
        assertNull(IsoTime.parse("yesterday"))
        assertNull(IsoTime.parse("2024-13-01"))
        val now = 1_796_465_280_000
        assertEquals(now, IsoTime.parse(IsoTime.format(now)))
    }

    @Test fun aBareHeadingMarkerIsAnEmptyNote() {
        assertTrue(app.jotfile.core.note.NoteFormat.isEmptyBody("# "))
        assertTrue(app.jotfile.core.note.NoteFormat.isEmptyBody("  \n"))
        assertFalse(app.jotfile.core.note.NoteFormat.isEmptyBody("# Plan"))
    }

    @Test fun searchQuery() {
        assertEquals("Hel* lo* wor*", SearchQuery.toMatch("  Hel'lo, \"wor"))
        assertEquals("snake* case*", SearchQuery.toMatch("snake_case"))
        assertEquals("café*", SearchQuery.toMatch("café"))
        assertNull(SearchQuery.toMatch(" -- *** "))
    }

    @Test fun groupsAndSorts() {
        val all = listOf(
            note("a.md", "banana", modified = 1, created = 30),
            note("b.md", "Apple", modified = 3, created = 10, pinned = true),
            note("c.md", "cherry", modified = 2, created = 20),
            note("Work/d.md", "date", modified = 9),
            note("Work/Deep/e.md", "elder", modified = 9),
            note("Other/f.md", "fig", modified = 9),
        )
        val folders = listOf("Other", "Work", "Work/Deep")
        val root = NoteListing.build(all, folders, "", SortOrder.Modified)
        assertEquals(listOf("Other" to 1, "Work" to 2), root.folders.map { it.name to it.noteCount })
        assertEquals(listOf("b.md"), root.pinned.map { it.path })
        assertEquals(listOf("c.md", "a.md"), root.notes.map { it.path })
        assertEquals(listOf("a.md", "c.md"), NoteListing.build(all, folders, "", SortOrder.Title).notes.map { it.path })
        assertEquals(listOf("a.md", "c.md"), NoteListing.build(all, folders, "", SortOrder.Created).notes.map { it.path })
        val work = NoteListing.build(all, folders, "Work", SortOrder.Modified)
        assertEquals(listOf("Deep"), work.folders.map { it.name })
        assertEquals(listOf("Work/d.md"), work.notes.map { it.path })
    }

    @Test fun tagFilterIgnoresFoldersAndCountsTags() {
        val all = listOf(
            note("a.md", tags = listOf("Work", "x")), note("Sub/b.md", tags = listOf("work")), note("c.md", tags = listOf("x")),
        )
        val l = NoteListing.build(all, listOf("Sub"), "", SortOrder.Title, tag = "WORK")
        assertTrue(l.folders.isEmpty())
        assertEquals(setOf("a.md", "Sub/b.md"), l.notes.map { it.path }.toSet())
        assertEquals(listOf("Work" to 2, "x" to 2), NoteListing.tags(all).map { it.tag to it.count })
    }

    private val st = InMemoryNoteStorage()
    private var n = 0
    private val repo = NoteRepository(st, IdGenerator { "id-${++n}" }, Clock { 1_796_465_280_000 })

    @Test fun foldersCreateRenameDelete() {
        assertEquals("Ideas", repo.createFolder("", "Ideas"))
        assertEquals("ideas 2", repo.createFolder("", "ideas"))
        assertEquals("Ideas/Deep", repo.createFolder("Ideas", "Deep: one?").let { repo.renameFolder(it, "Deep")!! })
        assertEquals(listOf("Ideas", "Ideas/Deep", "ideas 2"), repo.listFolders())
        assertTrue(repo.deleteFolderIfEmpty("ideas 2"))
        st.write("Ideas/Deep/n.md", "x")
        assertFalse(repo.deleteFolderIfEmpty("Ideas"))
        assertEquals("Ideas/Deep2", repo.renameFolder("Ideas/Deep", "Deep2"))
        assertEquals("x", st.read("Ideas/Deep2/n.md"))
    }

    @Test fun movingFolders() {
        st.write("A/n.md", "x"); st.write("B/m.md", "y"); st.write("B/A/old.md", "z")
        assertNull(repo.moveFolder("A", "A/Sub"), "not into itself")
        assertNull(repo.moveFolder("A", ""), "already there")
        assertEquals("B/A 2", repo.moveFolder("A", "B"))
        assertEquals("x", st.read("B/A 2/n.md"))
        assertEquals("z", st.read("B/A/old.md"))
        assertEquals("A 2", repo.moveFolder("B/A 2", ""))
    }

    @Test fun moveKeepsBothWhenNamesClash() {
        st.write("a.md", "one"); st.write("F/a.md", "two"); st.createFolder("F")
        assertEquals("F/a 2.md", repo.moveNote("a.md", "F"))
        assertEquals("two", st.read("F/a.md"))
        assertEquals("one", st.read("F/a 2.md"))
        assertEquals("F/a.md", repo.moveNote("F/a.md", "F"))
    }

    @Test fun trashTopLevelNote() {
        st.write("Top.md", "x")
        assertEquals(".trash/Top.md", repo.trash("Top.md"))
        assertEquals("Top.md", repo.restore(".trash/Top.md"))
    }

    @Test fun trashAndRestore() {
        st.write("Work/Plan.md", "plan")
        val t = repo.trash("Work/Plan.md")
        assertEquals(".trash/Work/Plan.md", t)
        assertFalse(st.exists("Work/Plan.md"))
        assertTrue(repo.listNotes().isEmpty(), "trashed notes are not listed as notes")
        assertEquals(listOf(t), repo.listTrash().map { it.path })

        st.write("Work/Plan.md", "newer plan")  // the name gets reused meanwhile
        assertEquals("Work/Plan 2.md", repo.restore(t))
        assertEquals("plan", st.read("Work/Plan 2.md"))
        assertEquals("newer plan", st.read("Work/Plan.md"))

        val again = repo.trash("Work/Plan 2.md")
        assertTrue(repo.deleteForever(again))
        assertTrue(repo.listTrash().isEmpty())
        repo.trash("Work/Plan.md"); repo.emptyTrash()
        assertTrue(repo.listTrash().isEmpty())
    }

    @Test fun pinAndTagByPath() {
        st.write("N.md", "---\nid: n1\ntags: []\npinned: false\n---\nbody")
        repo.setPinned("N.md", true)
        repo.setTags("N.md", listOf("a", "b"))
        assertEquals("---\nid: n1\ntags: [a, b]\npinned: true\n---\nbody", st.read("N.md"))
        st.write("Plain.md", "just text")
        repo.setPinned("Plain.md", true)
        assertTrue(st.read("Plain.md")!!.endsWith("---\njust text"))
        assertTrue(st.read("Plain.md")!!.contains("pinned: true"))
    }
}
