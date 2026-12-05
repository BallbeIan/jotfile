package app.jotfile.notes.editor

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.jotfile.core.edit.EditState
import app.jotfile.core.edit.Formatting
import app.jotfile.core.edit.UndoHistory
import app.jotfile.core.note.FileNames
import app.jotfile.core.note.NoteRepository
import app.jotfile.core.note.NoteSession
import app.jotfile.core.note.SaveResult
import app.jotfile.core.storage.NotUtf8Exception
import java.util.concurrent.Executors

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

    /** Bumped when a new, empty note opens, so the screen can bring up the keyboard for it. */
    var keyboardRequest by mutableStateOf(0)
        private set
    private var keyboardWanted = false

    private var view: MarkdownEditText? = null
    private var session: NoteSession? = null
    private val history = UndoHistory(EditState("", 0, 0))
    private val handler = Handler(Looper.getMainLooper())
    private val saveSoon = Runnable { flush() }
    private var dirty = false
    /** All reads and writes of the open note run here, one after another, so typing never waits on storage. */
    private val saver = Executors.newSingleThreadExecutor()

    /** Path of the open note, or null for a new note that has no file yet. */
    val path: String? get() = session?.path
    val folder: String get() = session?.folder ?: ""

    // ---- opening ----

    /** Opens a note (after anything unsaved has been written). [done] gets true once it is showing, false if it could not be opened. */
    fun openNote(path: String, done: (Boolean) -> Unit) {
        flush()
        saver.execute {
            val s = try { repo.open(path) } catch (e: Exception) { handler.post { message = "Couldn't open that note: ${e.message}"; done(false) }; return@execute }
            handler.post { start(s, s.body, saveNow = false); done(true) }
        }
    }

    fun newNote(folder: String, body: String = "") {
        flush()
        // The first line of a note is its title, so a new note starts as a heading.
        start(repo.newNote(folder), body.ifEmpty { "# " }, saveNow = body.isNotEmpty(), cursorAtEnd = body.isEmpty())
        if (body.isEmpty()) { keyboardWanted = true; keyboardRequest++ }
    }

    /** True once if the keyboard should come up for the note that just opened. */
    fun takeKeyboardRequest(): Boolean = keyboardWanted.also { keyboardWanted = false }

    fun showKeyboard() {
        val v = view ?: return
        v.requestFocus()
        (v.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
            .showSoftInput(v, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
    }

    private fun start(s: NoteSession, text: String, saveNow: Boolean, cursorAtEnd: Boolean = false) {
        session = s
        val at = if (cursorAtEnd) text.length else 0
        history.reset(EditState(text, at, at))
        view?.loadText(text, at)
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

    /** Closes the on-screen keyboard and takes focus off the text, so it doesn't stay open on the next screen. */
    fun hideKeyboard() {
        val v = view ?: return
        v.clearFocus()
        (v.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
            .hideSoftInputFromWindow(v.windowToken, 0)
    }

    /** Lets go of the editor view. Pass the view being removed, so a newer view that already took over is left alone. */
    fun detach(from: MarkdownEditText? = null) {
        if (from != null && view !== from) return
        hideKeyboard()
        view?.host = null
        view = null
    }

    // ---- saving ----

    /** Starts saving anything unsaved, in the background. Call when leaving the note or the app. */
    fun flush() {
        handler.removeCallbacks(saveSoon)
        val s = session ?: return
        if (!dirty) return
        val text = history.current.text
        dirty = false
        saver.execute {
            val r = s.save(text)
            handler.post { saved(s, r) }
        }
    }

    /** Runs [action] on the main thread once every save started so far has finished. */
    fun afterSaves(action: () -> Unit) { saver.execute { handler.post(action) } }

    /** Blocks until saves started so far are done. Only for the app being paused, where the process may be killed next. */
    fun flushNow() {
        flush()
        try { saver.submit { }.get(5, java.util.concurrent.TimeUnit.SECONDS) } catch (e: Exception) { /* still saving: the save carries on */ }
    }

    private fun saved(s: NoteSession, r: SaveResult) {
        when (r) {
            SaveResult.Unchanged, is SaveResult.Saved -> if (session === s && !dirty) status = SAVED
            is SaveResult.SavedAsConflictCopy -> {
                if (session === s && !dirty) status = SAVED
                message = "This note was changed elsewhere. Your version was kept as ${r.path.substringAfterLast('/')}; the other version is untouched."
            }
            is SaveResult.Failed -> {
                if (session === s) { dirty = true; status = "Not saved" }
                message = "Couldn't save: ${r.error.message ?: r.error::class.simpleName}"
                if (session === s) handler.postDelayed(saveSoon, RETRY_MS)
            }
        }
        if (session === s) title = displayName()
    }

    /**
     * The app is back in front while a note is open: if another app changed the file meanwhile and there is nothing
     * unsaved here, show the new text. With unsaved text the save rules keep both versions instead.
     */
    fun checkOutsideChange() {
        val s = session ?: return
        val p = s.path ?: return
        if (dirty) return
        saver.execute {
            try {
                when (s.changedOnDisk()) {
                    true -> {
                        val fresh = repo.open(p)
                        handler.post { if (session === s && !dirty) { start(fresh, fresh.body, saveNow = false); message = "This note was updated by another app" } }
                    }
                    null -> handler.post { if (session === s) message = "This note's file was deleted by another app. Your text is still here; saving will put it back." }
                    false -> {}
                }
            } catch (e: NotUtf8Exception) {
                handler.post { message = "This note's file was replaced by something that isn't text. Your text is kept; nothing was overwritten." }
            } catch (e: Exception) { /* storage unavailable right now: try again next time */ }
        }
    }

    private fun displayName() = session?.fileName?.let { FileNames.baseOf(it) } ?: NEW_NOTE

    fun consumeMessage() { message = null }

    // ---- note actions ----

    fun togglePin() {
        val s = session ?: return
        val now = !pinned
        pinned = now
        saver.execute { s.setPinned(now) }   // same thread as saving, so it can't clash with a save in progress
        markEdited()
    }

    fun updateTags(list: List<String>) {
        val s = session ?: return
        saver.execute { s.setTags(list) }
        tags = list
        markEdited()
    }

    /** Moves the open note to the trash, then calls [done] on the main thread. Does nothing if it has no file yet. */
    fun trashOpenNote(done: () -> Unit) {
        flush()
        val s = session
        saver.execute {
            val p = s?.path
            var err: String? = null
            if (p != null) try { repo.trash(p) } catch (e: Exception) { err = "Couldn't delete: ${e.message}" }
            handler.post { if (err != null) message = err else if (session === s) session = null; done() }
        }
    }

    /** Moves the open note to another folder and keeps editing it there. */
    fun moveOpenNote(toFolder: String) {
        flush()
        val s = session ?: return
        saver.execute {
            val p = s.path ?: return@execute
            try {
                val moved = repo.moveNote(p, toFolder)
                val fresh = repo.open(moved)
                handler.post { if (session === s) { val text = history.current.text; start(fresh, text, saveNow = text != fresh.body) } }
            } catch (e: Exception) { handler.post { message = "Couldn't move: ${e.message}" } }
        }
    }

    /** Debug aid: another app changes the open note's file, as a sync tool would. */
    fun simulateOutsideEdit() {
        val p = session?.path ?: run { message = "Type something first so the note has a file"; return }
        val storage = repo.storage
        saver.execute {
            storage.read(p)?.let { storage.write(p, it + "\nEdited by another app.\n") }
            handler.post { message = "Simulated an outside edit. Leave the app and come back (nothing unsaved): it reloads. Or type first: it is kept as a separate copy." }
        }
    }

    // ---- text callbacks ----

    override fun onUserEdit(text: String, selStart: Int, selEnd: Int) {
        history.onChange(EditState(text, selStart, selEnd), SystemClock.uptimeMillis())
        markEdited()
    }

    /** Set by the screen and the app: where a tapped link goes. */
    var webLinkHandler: ((String) -> Unit)? = null
    var noteLinkHandler: ((address: String, text: String) -> Unit)? = null
    /** The notes that can be linked to. */
    var noteChoices: () -> List<app.jotfile.core.note.NoteSummary> = { emptyList() }

    override fun onOpenLink(address: String, text: String) {
        if (app.jotfile.core.edit.NoteLinks.isWebAddress(address)) webLinkHandler?.invoke(address) else noteLinkHandler?.invoke(address, text)
    }

    fun say(text: String) { message = text }

    private var lastExit: Formatting.Exit? = null

    /** Bold, italic, strike: tap to switch on, tap again to step out past the closing marks, tap twice quickly to cancel. */
    fun toggleInline(marker: String) = apply { s ->
        val (next, exit) = Formatting.toggleInline(s, marker, SystemClock.uptimeMillis(), lastExit)
        lastExit = exit
        next
    }

    fun insertNoteLink(note: app.jotfile.core.note.NoteSummary) = apply { Formatting.insertNoteLink(it, note.title, note.path) }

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
        const val RETRY_MS = 5_000L
    }
}
