package app.jotfile.core

import app.jotfile.core.note.ConflictChoice
import app.jotfile.core.note.DiffOp
import app.jotfile.core.note.LineDiff
import app.jotfile.core.note.NoteRepository
import app.jotfile.core.note.SyncConflicts
import app.jotfile.core.storage.InMemoryNoteStorage
import app.jotfile.core.util.Clock
import app.jotfile.core.util.IdGenerator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConflictsTest {
    @Test fun recognisesConflictCopies() {
        assertEquals("Note.md", SyncConflicts.parse("Note.sync-conflict-20231205-101530-ABCDEFG.md")?.originalName)
        assertEquals("Note.md", SyncConflicts.parse("Note.sync-conflict-20231205-101530.md")?.originalName)
        assertEquals("My Note.md", SyncConflicts.parse("My Note (conflicted copy 2023-12-05).md")?.originalName)
        assertEquals("Note.md", SyncConflicts.parse("Note (Ian's conflicted copy 2023-12-05 101530).md")?.originalName)
        assertEquals("Note.md", SyncConflicts.parse("Note (conflicted copy 20261205-100800).md")?.originalName)
        assertNull(SyncConflicts.parse("Note.md"))
        assertNull(SyncConflicts.parse("Note.sync-conflict-20231205-101530-ABCDEFG.txt"))
        assertNull(SyncConflicts.parse("conflicted copy.md"))
    }

    @Test fun groupsByNoteAndFolder() {
        val groups = SyncConflicts.group(listOf(
            "A.md", "A.sync-conflict-20231205-101530-AAAAAAA.md", "a (conflicted copy 1).md",
            "Sub/B (conflicted copy 2).md", "B.sync-conflict-20231205-101530-AAAAAAA.md",
        ))
        assertEquals(3, groups.size)
        assertEquals(2, groups.first { it.originalPath == "A.md" }.copies.size)
        assertEquals("Sub/B.md", groups.first { it.copies.contains("Sub/B (conflicted copy 2).md") }.originalPath)
    }

    @Test fun lineDiff() {
        val d = LineDiff.diff("a\nb\nc\nd", "a\nB\nc\nd\ne")
        assertEquals(
            listOf(DiffOp.Same, DiffOp.Removed, DiffOp.Added, DiffOp.Same, DiffOp.Same, DiffOp.Added),
            d.map { it.op },
        )
        assertTrue(LineDiff.diff("same\n", "same\n").all { it.op == DiffOp.Same })
        assertEquals(listOf(DiffOp.Added), LineDiff.diff("", "x").map { it.op })
        assertEquals(emptyList(), LineDiff.diff("", ""))
    }

    private fun repo(storage: InMemoryNoteStorage): NoteRepository {
        var n = 0
        return NoteRepository(storage, IdGenerator { "new-${++n}" }, Clock { 1_796_465_280_000 })
    }

    @Test fun resolving() {
        val st = InMemoryNoteStorage()
        st.write("N.md", "---\nid: one\n---\nmine\n")
        st.write("N (conflicted copy 1).md", "---\nid: one\n---\ntheirs\n")
        val r = repo(st)

        assertEquals(listOf("N.md"), r.conflicts().map { it.originalPath })

        // Keep both: the copy becomes an ordinary note with its own id; nothing is lost.
        val kept = r.resolveConflict("N.md", "N (conflicted copy 1).md", ConflictChoice.KeepBoth)
        assertEquals("theirs.md", kept)
        assertTrue(st.read(kept!!)!!.contains("id: new-1"))
        assertEquals("---\nid: one\n---\nmine\n", st.read("N.md"))
        assertTrue(r.conflicts().isEmpty())

        // Use the copy: only now is the original replaced.
        st.write("N (conflicted copy 2).md", "copy two")
        r.resolveConflict("N.md", "N (conflicted copy 2).md", ConflictChoice.UseCopy)
        assertEquals("copy two", st.read("N.md"))
        assertTrue(!st.exists("N (conflicted copy 2).md"))

        // Keep the original: the copy is dropped.
        st.write("N (conflicted copy 3).md", "copy three")
        r.resolveConflict("N.md", "N (conflicted copy 3).md", ConflictChoice.KeepOriginal)
        assertEquals("copy two", st.read("N.md"))
        assertTrue(!st.exists("N (conflicted copy 3).md"))
    }
}
