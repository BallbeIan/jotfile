package app.jotfile.notes

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import app.jotfile.core.storage.NoteStorage
import app.jotfile.notes.index.NoteIndex
import app.jotfile.notes.ui.AppRoot
import app.jotfile.notes.ui.JotfileTheme

class MainActivity : ComponentActivity(), AppHost {
    private lateinit var app: AppState
    private val jotfile get() = application as JotfileApp

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (e: SecurityException) {
            app.list.report("That folder can't be kept open for Jotfile. Pick another one.")
            return@registerForActivityResult
        }
        app.pendingFolder = uri
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        app = AppState(jotfile.notes, NoteIndex(applicationContext, jotfile.indexName()), getPreferences(MODE_PRIVATE), this)
        setContent { JotfileTheme { AppRoot(app) } }
    }

    override val locationName: String get() = jotfile.locationName()
    override fun chooseFolder() { picker.launch(null) }
    override fun storageFor(uri: Uri?): NoteStorage = jotfile.storageFor(uri)
    override fun locationProblem(): String? = jotfile.locationProblem()

    override fun switchTo(uri: Uri?) {
        val old = jotfile.locationUri
        jotfile.setLocation(uri)
        // Let go of the old folder's permission so the system doesn't keep a growing list.
        if (old != null && old != uri) try { contentResolver.releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (e: Exception) {}
        recreate()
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
