package app.jotfile.core

import app.jotfile.core.note.NoteBackup
import app.jotfile.core.storage.InMemoryNoteStorage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BackupTest {
    private fun zipOf(vararg files: Pair<String, ByteArray>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z -> for ((n, b) in files) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return bos.toByteArray()
    }

    @Test fun roundTrip() {
        val a = InMemoryNoteStorage()
        a.write("One.md", "# One\nünïcode ✓"); a.write("Work/Two.md", "two"); a.write("Work/skip.png", "x")
        val bos = ByteArrayOutputStream()
        assertEquals(2, NoteBackup.write(a, bos))
        val b = InMemoryNoteStorage()
        val r = NoteBackup.restore(b, ByteArrayInputStream(bos.toByteArray()))
        assertEquals(2, r.added)
        assertEquals("# One\nünïcode ✓", b.read("One.md"))
        assertEquals("two", b.read("Work/Two.md"))
    }

    @Test fun restoreNeverOverwrites() {
        val b = InMemoryNoteStorage()
        b.write("A.md", "mine"); b.write("Same.md", "same")
        val z = zipOf("A.md" to "theirs".toByteArray(), "Same.md" to "same".toByteArray(), "New.md" to "new".toByteArray())
        val r = NoteBackup.restore(b, ByteArrayInputStream(z))
        assertEquals(1, r.added); assertEquals(1, r.alreadyThere); assertEquals(1, r.renamed)
        assertEquals("mine", b.read("A.md"))
        assertEquals("theirs", b.read("A 2.md"))
    }

    @Test fun unsafeAndUnusableEntriesAreIgnored() {
        val b = InMemoryNoteStorage()
        val z = zipOf(
            "../evil.md" to "x".toByteArray(), "/abs.md" to "x".toByteArray(), "a/../../b.md" to "x".toByteArray(),
            ".hidden.md" to "x".toByteArray(), "pic.png" to "x".toByteArray(), "bin.md" to byteArrayOf(0xC3.toByte(), 0x28),
            "ok.md" to "fine".toByteArray(), "win\\path.md" to "w".toByteArray(),
        )
        val r = NoteBackup.restore(b, ByteArrayInputStream(z))
        assertEquals(2, r.added)
        assertEquals(6, r.ignored)
        assertEquals("fine", b.read("ok.md"))
        assertEquals("w", b.read("win/path.md"))
        assertNull(b.read("../evil.md"))
    }
}
