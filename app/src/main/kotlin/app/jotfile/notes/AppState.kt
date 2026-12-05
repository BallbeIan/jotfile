package app.jotfile.notes

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.jotfile.core.note.NoteRepository
import app.jotfile.notes.editor.EditorState
import app.jotfile.notes.editor.WelcomeNote
import app.jotfile.notes.editor.longNote
import app.jotfile.notes.index.NoteIndex
import app.jotfile.notes.list.ListState

enum class Screen { List, Editor, Trash }

/** Which screen is showing, and the state behind each. */
class AppState(private val repo: NoteRepository, index: NoteIndex, prefs: SharedPreferences) {
    val list = ListState(repo, index, prefs)
    val editor = EditorState(repo)
    var screen by mutableStateOf(Screen.List)
        private set

    init {
        // First run: a welcome note, so the list is not empty.
        if (!prefs.getBoolean(SEEDED, false)) {
            prefs.edit().putBoolean(SEEDED, true).apply()
            if (repo.listNotes().isEmpty()) repo.newNote().save(WelcomeNote)
        }
        list.refresh()
    }

    private fun feedEditor() {
        editor.allTags = list.tags.map { it.tag }
        editor.allFolders = list.folders
    }

    fun openNote(path: String) { feedEditor(); if (editor.openNote(path)) screen = Screen.Editor }
    fun newNote() { feedEditor(); editor.newNote(list.folder); screen = Screen.Editor }
    fun newStressNote() { feedEditor(); editor.newNote(list.folder, longNote(10_000)); screen = Screen.Editor }

    fun closeEditor() {
        editor.flush()
        list.refresh()
        screen = Screen.List
    }

    fun deleteOpenNote() {
        if (editor.trashOpenNote()) editor.consumeMessage()
        list.refresh()
        screen = Screen.List
    }

    fun openTrash() { list.loadTrash(); screen = Screen.Trash }
    fun closeTrash() { list.refresh(); screen = Screen.List }

    /** The app is leaving the screen: write anything unsaved. */
    fun onPause() = editor.flush()

    /** The app is back: pick up changes other apps made. */
    fun onResume() { if (screen != Screen.Editor) list.refresh() }

    private companion object { const val SEEDED = "seeded_welcome_note" }
}
