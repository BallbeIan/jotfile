package app.jotfile.notes.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.jotfile.notes.AppState
import app.jotfile.notes.Screen
import app.jotfile.notes.editor.EditorScreen

@Composable
fun AppRoot(app: AppState) {
    when (app.screen) {
        Screen.List -> ListScreen(app)
        Screen.Editor -> EditorScreen(app.editor, app.settings.textSize.sp, onBack = { app.closeEditor() }, onDelete = { app.deleteOpenNote() })
        Screen.Trash -> TrashScreen(app)
        Screen.Conflict -> ConflictScreen(app)
        Screen.Settings -> SettingsScreen(app)
    }
    app.busy?.let { text ->
        // Blocks taps while notes are being copied to a new folder.
        Box(Modifier.fillMaxSize().background(Color(0xAA000000)), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text(text, Modifier.padding(top = 12.dp), color = Color.White, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
