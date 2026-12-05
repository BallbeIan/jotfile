package app.jotfile.notes.editor

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.jotfile.core.edit.EditState
import app.jotfile.core.edit.UndoHistory
import app.jotfile.core.note.NoteFile
import app.jotfile.core.note.NoteRepository
import app.jotfile.core.note.NoteSession
import app.jotfile.core.note.SaveResult
import app.jotfile.core.note.SyncConflicts

/** Owns the open note: its text history, undo/redo, formatting actions and autosave. */
class EditorState(private val repo: NoteRepository, private val prefs: SharedPreferences) : MarkdownEditText.Host {
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set
    var timing by mutableStateOf("")
        private set
    /** The open note's file name, or a placeholder while a new note has no text yet. */
    var title by mutableStateOf("")
        private set
    var status by mutableStateOf("")
        private set
    /** A one-off message for the user (shown once, then cleared). */
    var message by mutableStateOf<String?>(null)
        private set
    var notes by mutableStateOf<List<NoteFile>>(emptyList())
        private set

    private var view: MarkdownEditText? = null
    private var session: NoteSession = firstSession()
    private val history = UndoHistory(EditState(session.body, 0, 0))
    private val handler = Handler(Looper.getMainLooper())
    private val saveSoon = Runnable { flush() }
    private var dirty = false

    init { showSession() }

    // ---- opening notes ----

    /** The most recently changed note, a welcome note on the very first run, or an empty new note. */
    private fun firstSession(): NoteSession {
        for (n in repo.listNotes()) {
            if (SyncConflicts.isConflict(n.name)) continue
            try { return repo.open(n.path) } catch (e: Exception) { /* unreadable: try the next one */ }
        }
        if (!prefs.getBoolean(SEEDED, false)) {
            prefs.edit().putBoolean(SEEDED, true).apply()
            return repo.newNote().also { it.save(WelcomeNote) }
        }
        return repo.newNote()
    }

    fun attach(v: MarkdownEditText) {
        view = v
        v.host = this
        val s = history.current
        v.loadText(s.text, s.selStart, s.selEnd)
        updateWords()
        sync()
    }

    /** Switches to [next], saving the current note first. [initialBody] is for a new note that starts with text. */
    private fun switchTo(next: NoteSession, initialBody: String? = null) {
        flush()
        session = next
        val text = initialBody ?: next.body
        history.reset(EditState(text, 0, 0))
        view?.loadText(text)
        dirty = initialBody != null
        showSession()
        updateWords()
        sync()
        if (dirty) flush()
    }

    fun newNote() = switchTo(repo.newNote())

    /** A new note holding the 10,000-word test text (a prototype aid). */
    fun newStressNote() = switchTo(repo.newNote(), longNote(10_000))

    fun openNote(path: String) {
        try {
            switchTo(repo.open(path))
        } catch (e: Exception) {
            message = "Couldn't open $path: ${e.message}"
        }
    }

    fun refreshNotes() { notes = repo.listNotes() }

    // ---- saving ----

    /** Saves now if there is anything unsaved. Call when the app goes to the background. */
    fun flush() {
        handler.removeCallbacks(saveSoon)
        if (!dirty) return
        when (val r = session.save(history.current.text)) {
            SaveResult.Unchanged -> status = SAVED
            is SaveResult.Saved -> status = SAVED
            is SaveResult.SavedAsConflictCopy -> {
                status = SAVED
                message = "This note was changed elsewhere. Your version was kept as ${r.path.substringAfterLast('/')}; the other version is untouched."
            }
            is SaveResult.Failed -> {
                status = "Not saved"
                message = "Couldn't save: ${r.error.message ?: r.error::class.simpleName}"
                return   // stays dirty, so the next edit tries again
            }
        }
        dirty = false
        title = session.fileName ?: NEW_NOTE
    }

    private fun showSession() {
        title = session.fileName ?: NEW_NOTE
        status = if (session.path == null) "" else SAVED
    }

    fun consumeMessage() { message = null }

    /** Debug aid: another app changes the open note's file, as a sync tool would. */
    fun simulateOutsideEdit() {
        val p = session.path ?: run { message = "Type something first so the note has a file"; return }
        val storage = repo.storage
        storage.read(p)?.let { storage.write(p, it + "\nEdited by another app.\n") }
        message = "Simulated an outside edit of $p. Now type in the note: it should be kept as a separate copy."
    }

    // ---- text callbacks ----

    override fun onUserEdit(text: String, selStart: Int, selEnd: Int) {
        history.onChange(EditState(text, selStart, selEnd), SystemClock.uptimeMillis())
        dirty = true
        status = "Editing"
        handler.removeCallbacks(saveSoon)
        handler.postDelayed(saveSoon, SAVE_DELAY_MS)
        sync()
    }

    override fun onSelection(selStart: Int, selEnd: Int) {
        history.onChange(history.current.copy(selStart = selStart, selEnd = selEnd), SystemClock.uptimeMillis())
    }

    override fun onTiming(styleMs: Double, editToFrameMs: Double) {
        timing = "%,d words · styling %.1f ms · edit to frame %.0f ms".format(wordCount(), styleMs, editToFrameMs)
    }

    private fun updateWords() { timing = "%,d words".format(wordCount()) }

    private fun wordCount(): Int {
        var words = 0
        var inWord = false
        for (c in history.current.text) {
            if (c.isWhitespace()) inWord = false else if (!inWord) { inWord = true; words++ }
        }
        return words
    }

    fun setStyling(on: Boolean) { view?.stylingEnabled = on }

    // ---- formatting and undo ----

    /** Runs a formatting action as its own undo step. */
    fun apply(action: (EditState) -> EditState) {
        val v = view ?: return
        val next = action(EditState(v.text.toString(), v.selectionStart, v.selectionEnd))
        history.onChange(next, SystemClock.uptimeMillis(), newStep = true)
        v.setEditState(next)
        markEdited()
    }

    fun undo() { history.undo()?.let { view?.setEditState(it); markEdited() }; sync() }
    fun redo() { history.redo()?.let { view?.setEditState(it); markEdited() }; sync() }

    // Programmatic changes don't come back through onUserEdit, so schedule the save here.
    private fun markEdited() {
        dirty = true
        status = "Editing"
        handler.removeCallbacks(saveSoon)
        handler.postDelayed(saveSoon, SAVE_DELAY_MS)
        sync()
    }

    private fun sync() {
        canUndo = history.canUndo
        canRedo = history.canRedo
    }

    private companion object {
        const val SEEDED = "seeded_welcome_note"
        const val SAVED = "Saved"
        const val NEW_NOTE = "New note"
        const val SAVE_DELAY_MS = 800L
    }
}
