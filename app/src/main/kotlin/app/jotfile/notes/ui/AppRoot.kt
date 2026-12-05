package app.jotfile.notes.ui

import androidx.compose.runtime.Composable
import app.jotfile.notes.AppState
import app.jotfile.notes.Screen
import app.jotfile.notes.editor.EditorScreen

@Composable
fun AppRoot(app: AppState) {
    when (app.screen) {
        Screen.List -> ListScreen(app)
        Screen.Editor -> EditorScreen(app.editor, onBack = { app.closeEditor() }, onDelete = { app.deleteOpenNote() })
        Screen.Trash -> TrashScreen(app)
    }
}
