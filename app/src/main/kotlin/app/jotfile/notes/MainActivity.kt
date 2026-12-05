package app.jotfile.notes

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.jotfile.notes.index.NoteIndex
import app.jotfile.notes.ui.AppRoot
import app.jotfile.notes.ui.JotfileTheme

class MainActivity : ComponentActivity() {
    private lateinit var app: AppState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        app = AppState((application as JotfileApp).notes, NoteIndex(applicationContext), getPreferences(MODE_PRIVATE))
        setContent { JotfileTheme { AppRoot(app) } }
    }

    override fun onStart() {
        super.onStart()
        app.onResume()
    }

    /** Anything not saved yet is written as soon as the app leaves the screen. */
    override fun onPause() {
        super.onPause()
        app.onPause()
    }
}
