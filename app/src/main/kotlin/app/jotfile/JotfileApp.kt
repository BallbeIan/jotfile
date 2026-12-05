package app.jotfile.notes

import android.app.Application
import app.jotfile.core.note.NoteRepository
import app.jotfile.core.util.Clock
import app.jotfile.core.util.IdGenerator
import app.jotfile.notes.storage.FileNoteStorage
import java.io.File
import java.util.UUID

class JotfileApp : Application() {
    /** The notes, in app-private storage (`files/notes`). */
    val notes: NoteRepository by lazy {
        NoteRepository(
            FileNoteStorage(File(filesDir, "notes")),
            IdGenerator { UUID.randomUUID().toString() },
            Clock { System.currentTimeMillis() },
        )
    }
}
