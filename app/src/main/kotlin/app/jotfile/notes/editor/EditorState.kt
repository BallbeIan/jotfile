package app.jotfile.notes.editor

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.jotfile.core.edit.EditState
import app.jotfile.core.edit.UndoHistory
import app.jotfile.core.note.FileNames
import app.jotfile.core.note.NoteRepository
import app.jotfile.core.note.NoteSession
import app.jotfile.core.note.SaveResult

/** Owns the open note: its text history, undo/redo, formatting actions, tags, pin and autosave. */
class EditorState(private val repo: NoteRepository) : MarkdownEditText.Host {
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set
    var timing by mutableStateOf("")
        private set
    /** The open note's name, or a placeholder while a new note has no text yet. */
    var title by mutableStateOf("")
        private set
    var status by mutableStateOf("")
        private set
    var pinned by mutableStateOf(false)
        private set
    var tags by mutableStateOf<List<String>>(emptyList())
        private set
    /** Existing tags and folders, for the dialogs (kept up to date by the app). */
    var allTags by mutableStateOf<List<String>>(emptyList())
    var allFolders by mutableStateOf<List<String>>(emptyList())
    /** A one-off message for the user (shown once, then cleared). */
    var message by mutableStateOf<String?>(null)
        private set

    private var view: MarkdownEditText? = null
    private var session: NoteSession? = null
    private val history = UndoHistory(EditState("", 0, 0))
    private val handler = Handler(Looper.getMainLooper())
    private val saveSoon = Runnable { flush() }
    private var dirty = false

    /** Path of the open note, or null for a new note that has no file yet. */
    val path: String? get() = session?.path
    val folder: String get() = session?.folder ?: ""

    // ---- opening ----

    fun openNote(path: String): Boolean {
        flush()
        val s = try { repo.open(path) } catch (e: Exception) { message = "Couldn't open that note: ${e.message}"; return false }
        start(s, s.body, saveNow = false)
        return true
    }

    fun newNote(folder: String, body: String = "") = start(repo.newNote(folder), body, saveNow = body.isNotEmpty())

    private fun start(s: NoteSession, text: String, saveNow: Boolean) {
        session = s
        history.reset(EditState(text, 0, 0))
        view?.loadText(text)
        dirty = saveNow
        title = displayName()
        status = if (s.path == null) "" else SAVED
        pinned = s.pinned
        tags = s.tags
        updateWords()
        sync()
        if (saveNow) flush()
    }

    fun attach(v: MarkdownEditText) {
        view = v
        v.host = this
        val s = history.current
        v.loadText(s.text, s.selStart, s.selEnd)
        updateWords()
        sync()
    }

    fun detach() {
        view?.host = null
        view = null
    }

    // ---- saving ----

    /** Saves now if there is anything unsaved. Call when leaving the note or the app. */
    fun flush() {
        handler.removeCallbacks(saveSoon)
        val s = session ?: return
        if (!dirty) return
        when (val r = s.save(history.current.text)) {
            SaveResult.Unchanged, is SaveResult.Saved -> status = SAVED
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
        title = displayName()
    }

    private fun displayName() = session?.fileName?.let { FileNames.baseOf(it) } ?: NEW_NOTE

    fun consumeMessage() { message = null }

    // ---- note actions ----

    fun togglePin() {
        val s = session ?: return
        s.setPinned(!pinned)
        pinned = s.pinned
        markEdited()
    }

    fun updateTags(list: List<String>) {
        val s = session ?: return
        s.setTags(list)
        tags = s.tags
        markEdited()
    }

    /** Moves the open note to the trash. Returns false if it has no file yet (nothing to delete). */
    fun trashOpenNote(): Boolean {
        flush()
        val p = session?.path ?: return false
        return try { repo.trash(p); session = null; true } catch (e: Exception) { message = "Couldn't delete: ${e.message}"; false }
    }

    /** Moves the open note to another folder and keeps editing it there. */
    fun moveOpenNote(toFolder: String) {
        flush()
        val p = session?.path ?: return
        try {
            val moved = repo.moveNote(p, toFolder)
            val text = history.current.text
            val s = repo.open(moved)
            start(s, text, saveNow = false)
        } catch (e: Exception) { message = "Couldn't move: ${e.message}" }
    }

    /** Debug aid: another app changes the open note's file, as a sync tool would. */
    fun simulateOutsideEdit() {
        val p = session?.path ?: run { message = "Type something first so the note has a file"; return }
        val storage = repo.storage
        storage.read(p)?.let { storage.write(p, it + "\nEdited by another app.\n") }
        message = "Simulated an outside edit of $p. Now type in the note: it should be kept as a separate copy."
    }

    // ---- text callbacks ----

    override fun onUserEdit(text: String, selStart: Int, selEnd: Int) {
        history.onChange(EditState(text, selStart, selEnd), SystemClock.uptimeMillis())
        markEdited()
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
        const val SAVED = "Saved"
        const val NEW_NOTE = "New note"
        const val SAVE_DELAY_MS = 800L
    }
}
