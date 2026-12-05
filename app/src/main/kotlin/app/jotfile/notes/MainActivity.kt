package app.jotfile.notes

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.jotfile.notes.editor.EditorScreen
import app.jotfile.notes.editor.EditorState
import app.jotfile.notes.ui.JotfileTheme

class MainActivity : ComponentActivity() {
    private lateinit var state: EditorState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        state = EditorState((application as JotfileApp).notes, getPreferences(MODE_PRIVATE))
        setContent { JotfileTheme { EditorScreen(state) } }
    }

    /** Anything not saved yet is written as soon as the app leaves the screen. */
    override fun onPause() {
        super.onPause()
        state.flush()
    }
}
