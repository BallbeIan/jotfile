package app.jotfile.notes

import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.jotfile.core.note.ConflictChoice
import app.jotfile.core.note.DiffLine
import app.jotfile.core.note.LineDiff
import app.jotfile.core.note.NoteFormat
import app.jotfile.core.note.NoteBackup
import app.jotfile.core.note.NoteRepository
import app.jotfile.core.note.NoteTransfer
import app.jotfile.core.note.SyncConflicts
import app.jotfile.core.storage.NoteStorage
import app.jotfile.notes.editor.EditorState
import app.jotfile.notes.editor.WelcomeNote
import app.jotfile.notes.editor.longNote
import app.jotfile.notes.index.NoteIndex
import app.jotfile.notes.list.ListState

enum class Screen { List, Editor, Trash, Conflict, Settings }

/** What the activity does for the app state: the folder picker, and switching where notes live. */
interface AppHost {
    val locationName: String
    fun chooseFolder()
    fun storageFor(uri: Uri?): NoteStorage
    /** Remembers the new location and restarts the screen on it. Called on the main thread. */
    fun switchTo(uri: Uri?)
    fun locationProblem(): String?
    /** Opens the system "save as" screen for a backup zip. */
    fun createBackup()
    /** Opens the system file picker for a backup zip to restore. */
    fun restoreBackup()
    fun openOutput(uri: Uri): java.io.OutputStream?
    fun openInput(uri: Uri): java.io.InputStream?
    /** Redraws home-screen widgets (after a setting that changes them). */
    fun refreshWidgets()
}

/** Two versions of one note, for the compare screen. */
class ConflictState(val originalPath: String, val copyPath: String) {
    var loading by mutableStateOf(true)
    var diff by mutableStateOf<List<DiffLine>>(emptyList())
    var originalMissing by mutableStateOf(false)
    var originalTime by mutableStateOf(0L)
    var copyTime by mutableStateOf(0L)
    var working by mutableStateOf(false)
}

/** Which screen is showing, and the state behind each. */
class AppState(private val repo: NoteRepository, index: NoteIndex, prefs: SharedPreferences, private val host: AppHost, val settings: AppSettings) {
    val list = ListState(repo, index, prefs)
    val editor = EditorState(repo)
    var screen by mutableStateOf(Screen.List)
        private set
    /** A folder the user just picked, waiting for them to confirm switching to it. */
    var pendingFolder by mutableStateOf<Uri?>(null)
    /** Shown over everything while notes are being copied to a new folder. */
    var busy by mutableStateOf<String?>(null)
        private set
    var conflict by mutableStateOf<ConflictState?>(null)
        private set
    val locationName get() = host.locationName

    private val main = Handler(Looper.getMainLooper())

    init {
        list.folderMoved = { from, to -> settings.moveFolderColors(from, to) }
        editor.noteChoices = { list.allNotes() }
        editor.noteLinkHandler = { address, text -> openNoteLink(address, text) }
        // First run: a welcome note, so the list is not empty. Only in Jotfile's own storage, never a folder the user chose.
        if (!prefs.getBoolean(SEEDED, false)) {
            prefs.edit().putBoolean(SEEDED, true).apply()
            if (host.locationProblem() == null && repo.listNotes().isEmpty()) repo.newNote().save(WelcomeNote)
        }
        list.refresh(host::locationProblem)
    }

    private fun feedEditor() {
        editor.allTags = list.tags.map { it.tag }
        editor.allFolders = list.folders
    }

    /** A link inside a note was tapped. Notes are found by path first, then by the link's text, since a note's file name follows its title. */
    fun openNoteLink(address: String, text: String) {
        val path = app.jotfile.core.edit.NoteLinks.decode(address)
        val all = list.allNotes()
        fun bare(p: String) = p.substringAfterLast('/').removeSuffix(".md")
        val hit = all.firstOrNull { it.path == path } ?: all.firstOrNull { it.title.equals(text, ignoreCase = true) }
            ?: all.firstOrNull { bare(it.path).equals(bare(path), ignoreCase = true) }
        if (hit == null) editor.say("Couldn't find that note") else openNote(hit.path)
    }

    fun openNote(path: String) { feedEditor(); editor.openNote(path) { ok -> if (ok) screen = Screen.Editor } }
    fun newNote() { feedEditor(); editor.newNote(list.folder); screen = Screen.Editor }

    /** The new-note button was tapped: a solid circle grows from it, then the empty note opens underneath (see RevealOverlay). */
    var reveal by mutableStateOf<Reveal?>(null)
    class Reveal(val center: androidx.compose.ui.geometry.Offset, val color: androidx.compose.ui.graphics.Color)
    fun newNoteWithReveal(center: androidx.compose.ui.geometry.Offset, color: androidx.compose.ui.graphics.Color) { if (reveal == null) reveal = Reveal(center, color) }
    /** Text shared from another app: saved as a new note at once, then shown. */
    fun newSharedNote(body: String) {
        feedEditor()
        editor.newNote("", body)
        screen = Screen.Editor
        list.report("Saved as a new note")
    }

    fun newStressNote() { feedEditor(); editor.newNote(list.folder, longNote(10_000)); screen = Screen.Editor }

    fun closeEditor() {
        editor.flush()
        editor.afterSaves { list.refresh() }
        screen = Screen.List
    }

    fun deleteOpenNote() {
        editor.trashOpenNote { list.refresh() }
        screen = Screen.List
    }

    fun openTrash() { list.loadTrash(); screen = Screen.Trash }
    fun closeTrash() { list.refresh(); screen = Screen.List }

    // ---- sync conflicts ----

    fun openConflict(copyPath: String) {
        val name = SyncConflicts.parse(copyPath.substringAfterLast('/'))?.originalName ?: return openNote(copyPath)
        val folder = copyPath.substringBeforeLast('/', "")
        val c = ConflictState(if (folder.isEmpty()) name else "$folder/$name", copyPath)
        conflict = c
        screen = Screen.Conflict
        Thread {
            val st = repo.storage
            try {
                val orig = try { st.read(c.originalPath) } catch (e: Exception) { null }
                val copy = st.read(c.copyPath) ?: ""
                val diff = LineDiff.diff(orig?.let { NoteFormat.parse(it).body } ?: "", NoteFormat.parse(copy).body)
                val ot = st.lastModified(c.originalPath) ?: 0L
                val ct = st.lastModified(c.copyPath) ?: 0L
                main.post { c.originalMissing = orig == null; c.diff = diff; c.originalTime = ot; c.copyTime = ct; c.loading = false }
            } catch (e: Exception) {
                main.post { list.report("Couldn't read the notes: ${e.message}"); closeConflict() }
            }
        }.start()
    }

    fun closeConflict() { conflict = null; list.refresh(); screen = Screen.List }

    fun resolveConflict(choice: ConflictChoice) {
        val c = conflict ?: return
        c.working = true
        Thread {
            try { repo.resolveConflict(c.originalPath, c.copyPath, choice) } catch (e: Exception) { list.report("Couldn't resolve: ${e.message}") }
            main.post { closeConflict() }
        }.start()
    }

    // ---- settings, backup and restore ----

    fun openSettings() { screen = Screen.Settings }
    fun closeSettings() { list.refresh(); screen = Screen.List }
    fun hideWidgetTitles(hide: Boolean) { settings.changeHideWidgetTitles(hide); host.refreshWidgets() }

    fun createBackup() = host.createBackup()
    fun restoreBackup() = host.restoreBackup()

    /** Writes every note into the zip the user chose. */
    fun writeBackup(uri: Uri) {
        editor.flushNow()
        busy = "Backing up…"
        Thread {
            try {
                val out = host.openOutput(uri) ?: throw java.io.IOException("Can't write to that file")
                val n = out.use { NoteBackup.write(repo.storage, it) { c -> main.post { busy = "Backed up $c notes…" } } }
                main.post { busy = null; list.report("Backed up $n notes") }
            } catch (e: Exception) {
                main.post { busy = null; list.report("The backup did not finish: ${e.message}. Delete that file and try again.") }
            }
        }.start()
    }

    /** Adds the notes from a backup zip. Nothing is overwritten. */
    fun restoreFrom(uri: Uri) {
        editor.flushNow()
        busy = "Restoring…"
        Thread {
            try {
                val input = host.openInput(uri) ?: throw java.io.IOException("Can't read that file")
                val r = input.use { NoteBackup.restore(repo.storage, it) { c -> main.post { busy = "Restored $c notes…" } } }
                val parts = buildList {
                    add("${r.added} added")
                    if (r.alreadyThere > 0) add("${r.alreadyThere} already there")
                    if (r.renamed > 0) add("${r.renamed} kept under a new name")
                    if (r.ignored > 0) add("${r.ignored} skipped")
                }
                main.post { busy = null; list.report("Restored: " + parts.joinToString(", ")); list.refresh() }
            } catch (e: Exception) {
                main.post { busy = null; list.report("Couldn't restore: ${e.message}. Nothing was changed.") }
            }
        }.start()
    }

    // ---- where notes live ----

    fun chooseFolder() = host.chooseFolder()

    /** Moves to [uri] (null = Jotfile's private storage), optionally copying the current notes there first. */
    fun switchLocation(uri: Uri?, copy: Boolean) {
        pendingFolder = null
        editor.flushNow()
        busy = if (copy) "Copying notes…" else "Switching…"
        Thread {
            try {
                if (copy) {
                    val n = NoteTransfer.copyAll(repo.storage, host.storageFor(uri)) { done -> if (done % 25 == 0) main.post { busy = "Copied $done notes…" } }
                    list.report("Copied $n notes")
                }
                main.post { host.switchTo(uri) }
            } catch (e: Exception) {
                main.post { busy = null; list.report("Couldn't switch: ${e.message}. Your notes were not changed.") }
            }
        }.start()
    }

    /** The app is leaving the screen: write anything unsaved. */
    fun onPause() = editor.flushNow()

    /** The app is back: pick up changes other apps made. */
    fun onResume() {
        if (screen == Screen.Editor) editor.checkOutsideChange()
        if (screen != Screen.Editor) list.refresh(host::locationProblem)
    }

    private companion object { const val SEEDED = "seeded_welcome_note" }
}
