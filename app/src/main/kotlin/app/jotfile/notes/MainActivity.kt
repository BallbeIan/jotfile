package app.jotfile.notes

import android.content.Intent
import android.graphics.Color
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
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
import app.jotfile.notes.widget.NotesWidget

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

    private val backupMaker = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> if (uri != null) app.writeBackup(uri) }
    private val backupPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) app.restoreFrom(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        app = AppState(jotfile.notes, NoteIndex(applicationContext, jotfile.indexName()), getPreferences(MODE_PRIVATE), this, AppSettings(this))
        setContent {
            val mode = app.settings.theme
            val dark = when (mode) { ThemeMode.System -> isSystemInDarkTheme(); ThemeMode.Light -> false; ThemeMode.Dark -> true }
            // Keep the status and navigation bar icons readable on the chosen theme.
            LaunchedEffect(dark) {
                val bar = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
            }
            JotfileTheme(mode, app.settings) { AppRoot(app) }
        }
        if (savedInstanceState == null) handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** Widget, tile, shortcut and share requests. Each is handled once. */
    private fun handle(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            ACTION_NEW_NOTE -> app.newNote()
            ACTION_OPEN_NOTE -> intent.getStringExtra(EXTRA_PATH)?.let { app.openNote(it) }
            Intent.ACTION_SEND -> shareIntoNote(intent)
            else -> return
        }
        setIntent(Intent(Intent.ACTION_MAIN))
    }

    private fun shareIntoNote(intent: Intent) {
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
        var text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        if (text.isNullOrEmpty()) {
            @Suppress("DEPRECATION")
            val stream = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            if (stream != null) text = try {
                val bytes = contentResolver.openInputStream(stream)?.use { it.readBytes() }
                if (bytes == null || bytes.size > MAX_SHARED_BYTES) null
                else Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes)).toString()
            } catch (e: Exception) { null }
        }
        if (text.isNullOrBlank()) {
            app.list.report("Nothing to save: that wasn't text Jotfile can read.")
            return
        }
        // A shared page title becomes the note's heading, so the note gets a sensible name.
        val body = if (subject.isNotEmpty() && !text.trimStart().startsWith("#")) "# $subject\n\n$text" else text
        app.newSharedNote(body)
    }

    override fun onStop() {
        super.onStop()
        NotesWidget.refresh(applicationContext)   // the widget lists the latest notes
    }

    override val locationName: String get() = jotfile.locationName()
    override fun createBackup() { backupMaker.launch("Jotfile-backup-" + java.time.LocalDate.now() + ".zip") }
    override fun restoreBackup() { backupPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }
    override fun openOutput(uri: Uri) = contentResolver.openOutputStream(uri, "wt")
    override fun openInput(uri: Uri) = contentResolver.openInputStream(uri)
    override fun refreshWidgets() = NotesWidget.refresh(applicationContext)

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

    companion object {
        const val ACTION_NEW_NOTE = "app.jotfile.notes.action.NEW_NOTE"
        const val ACTION_OPEN_NOTE = "app.jotfile.notes.action.OPEN_NOTE"
        const val EXTRA_PATH = "path"
        private const val MAX_SHARED_BYTES = 2_000_000
    }
}
