package app.jotfile.core

import app.jotfile.core.note.FileNames
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FileNamesTest {
    @Test fun stripsCharactersWindowsForbids() {
        assertEquals("abcdefghi", FileNames.sanitize("a\\b/c:d*e?f\"g<h>i|"))
        assertEquals("What", FileNames.sanitize("What?"))
        assertEquals("Untitled", FileNames.sanitize("???"))
    }

    @Test fun trailingDotsAndSpaces() {
        assertEquals("Note", FileNames.sanitize("Note. . "))
        assertEquals("hidden", FileNames.sanitize("..hidden"))
        assertEquals("a b", FileNames.sanitize("a \t\n  b"))
    }

    @Test fun reservedNames() {
        for (n in listOf("CON", "con", "Prn", "AUX", "NUL", "COM1", "lpt9")) assertEquals(n + "_", FileNames.sanitize(n))
        assertEquals("CON_.txt", FileNames.sanitize("CON.txt"))
        assertEquals("CONSOLE", FileNames.sanitize("CONSOLE"))
        assertEquals("COM10", FileNames.sanitize("COM10"))
    }

    @Test fun duplicatesIgnoreCase() {
        assertEquals("Note.md", FileNames.uniqueName("Note", emptyList()))
        assertEquals("Note 2.md", FileNames.uniqueName("Note", listOf("Note.md")))
        assertEquals("Note 2.md", FileNames.uniqueName("Note", listOf("note.MD")))
        assertEquals("Note 3.md", FileNames.uniqueName("Note", listOf("NOTE.md", "note 2.md")))
    }

    @Test fun longNamesStayWithinByteLimitWithoutBreakingCharacters() {
        val long = FileNames.sanitize("é".repeat(200))
        assertTrue(long.toByteArray().size <= 120)
        assertTrue(long.all { it == 'é' })
        val emoji = FileNames.sanitize("😀".repeat(100))
        assertTrue(emoji.toByteArray().size <= 120)
        assertTrue(emoji.none { it.isSurrogate() } || emoji.length % 2 == 0)
        assertTrue(FileNames.truncate("ab😀cd", 3) == "ab")
    }

    @Test fun helpers() {
        assertTrue(FileNames.isNoteFile("a.MD"))
        assertTrue(!FileNames.isNoteFile(".a.md"))
        assertTrue(!FileNames.isNoteFile("a.txt"))
        assertEquals("a", FileNames.baseOf("a.md"))
        assertEquals("Meeting", FileNames.withoutDuplicateSuffix("Meeting 12"))
    }
}
