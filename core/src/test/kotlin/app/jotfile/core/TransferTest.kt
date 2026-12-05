package app.jotfile.core

import app.jotfile.core.note.NoteFormat
import app.jotfile.core.note.NoteListing
import app.jotfile.core.note.NoteRepository
import app.jotfile.core.note.NoteSummaries
import app.jotfile.core.note.SortOrder
import app.jotfile.core.storage.InMemoryNoteStorage
import app.jotfile.core.util.Clock
import app.jotfile.core.util.IdGenerator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TransferTest {
    private fun repo(st: InMemoryNoteStorage) = NoteRepository(st, IdGenerator { "id" }, Clock { 1_000L })

    @Test fun copiesNotesAndFoldersWithoutOverwriting() {
        val a = InMemoryNoteStorage()
        val b = InMemoryNoteStorage()
        a.write("One.md", "one"); a.write("F/Two.md", "two"); a.write("Same.md", "same"); a.write("Clash.md", "mine")
        b.write("Same.md", "same"); b.write("Clash.md", "theirs")
        val n = app.jotfile.core.note.NoteTransfer.copyAll(a, b)
        assertEquals(3, n)
        assertEquals("one", b.read("One.md"))
        assertEquals("two", b.read("F/Two.md"))
        assertEquals("theirs", b.read("Clash.md"), "an existing note is never overwritten")
        assertEquals("mine", b.read("Clash 2.md"))
    }

    @Test fun sessionNoticesOutsideChangeAndDeletion() {
        val st = InMemoryNoteStorage()
        st.write("N.md", "# N\n")
        val r = repo(st)
        val s = r.open("N.md")
        assertEquals(false, s.changedOnDisk())
        st.write("N.md", "# N\nedited elsewhere\n")
        assertEquals(true, s.changedOnDisk())
        st.delete("N.md")
        assertNull(s.changedOnDisk())
    }

    @Test fun thousandNotesListQuickly() {
        val st = InMemoryNoteStorage()
        for (i in 0 until 1000) st.write("Folder ${i % 20}/Note $i.md", "# Note $i\n\n" + "word ".repeat(100))
        val r = repo(st)
        val t0 = System.nanoTime()
        val files = r.listNotes()
        val all = files.map { NoteSummaries.of(it.path, NoteFormat.parse(st.read(it.path)!!), it.modifiedMillis) }
        val listing = NoteListing.build(all, r.listFolders(), "", SortOrder.Modified, null)
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertEquals(1000, files.size)
        assertEquals(20, listing.folders.size)
        assertTrue(ms < 3000, "took $ms ms")
    }
}
