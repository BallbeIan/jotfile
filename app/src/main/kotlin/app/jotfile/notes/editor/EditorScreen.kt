package app.jotfile.notes.editor

import androidx.compose.foundation.background
import app.jotfile.notes.BuildConfig
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.clickable
import android.widget.Toast
import app.jotfile.notes.ui.TagsDialog
import app.jotfile.notes.ui.FolderPickerDialog
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.runtime.DisposableEffect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.sp
import app.jotfile.notes.R

@Composable
fun EditorScreen(state: EditorState, textSp: Float, onBack: () -> Unit, onDelete: () -> Unit) {
    val mdTheme = remember { MdTheme() }
    val scheme = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    var showTiming by remember { mutableStateOf(true) }
    var styling by remember { mutableStateOf(true) }
    var showTags by remember { mutableStateOf(false) }
    var showNotePicker by remember { mutableStateOf(false) }
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    DisposableEffect(state) { state.webLinkHandler = { uriHandler.openUri(it) }; onDispose { state.webLinkHandler = null } }
    var showMove by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(state.keyboardRequest) {
        if (state.takeKeyboardRequest()) { kotlinx.coroutines.delay(300); state.showKeyboard() }   // wait for the window to take focus
    }
    BackHandler(onBack = { state.hideKeyboard(); onBack() })
    val mine = remember { arrayOfNulls<MarkdownEditText>(1) }
    DisposableEffect(state) { onDispose { state.detach(mine[0]) } }
    val context = LocalContext.current

    LaunchedEffect(state.message) {
        state.message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); state.consumeMessage() }
    }

    // The Surface supplies the content colour for the title and icons (the default is black, invisible in dark mode).
    Surface(Modifier.fillMaxSize(), color = scheme.background, contentColor = scheme.onBackground) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { state.hideKeyboard(); onBack() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back to notes") }
                Column(Modifier.weight(1f)) {
                    Text(state.title, style = MaterialTheme.typography.titleLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // Save state, and the prototype timing read-out. It lives up here because the editor view is drawn
                    // above anything below it.
                    val line = listOf(state.status, if (BuildConfig.DEBUG && showTiming) state.timing else "").filter { it.isNotEmpty() }.joinToString(" · ")
                    Text(line.ifEmpty { " " }, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = scheme.onSurfaceVariant)
                }
                IconButton(onClick = { state.togglePin() }) {
                    Icon(if (state.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, if (state.pinned) "Unpin" else "Pin")
                }
                IconButton(onClick = { state.undo() }, enabled = state.canUndo) { Icon(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.undo)) }
                IconButton(onClick = { state.redo() }, enabled = state.canRedo) { Icon(Icons.AutoMirrored.Outlined.Redo, stringResource(R.string.redo)) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more)) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("Tags…") }, onClick = { menu = false; showTags = true })
                        DropdownMenuItem(text = { Text("Move to folder…") }, onClick = { menu = false; showMove = true })
                        DropdownMenuItem(text = { Text("Delete note") }, onClick = { menu = false; confirmDelete = true })
                        // Prototype tools: only in debug builds.
                        if (BuildConfig.DEBUG) {
                            DropdownMenuItem(text = { Text("Simulate outside edit (test)") }, onClick = { menu = false; state.simulateOutsideEdit() })
                            DropdownMenuItem(text = { Text(if (styling) "Turn styling off (test)" else "Turn styling on") }, onClick = { menu = false; styling = !styling; state.setStyling(styling) })
                            DropdownMenuItem(text = { Text(if (showTiming) "Hide timing" else "Show timing") }, onClick = { menu = false; showTiming = !showTiming })
                        }
                    }
                }
            }

            // Wide screens (tablets, foldables): keep a readable column in the middle.
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = 720.dp).fillMaxSize().padding(horizontal = 8.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp)).background(scheme.surface)) {
                    val text = scheme.onSurface.toArgb()
                    val accent = scheme.primary.toArgb()
                    AndroidView(
                        modifier = Modifier.fillMaxSize().clipToBounds(),
                        factory = { ctx ->
                            mdTheme.set(text, accent)
                            MarkdownEditText(ctx, mdTheme).also { it.setTextColor(text); mine[0] = it; state.attach(it) }
                        },
                        update = { it.applyColors(text, accent); it.applyTextSize(textSp) },
                    )
                }
            }
            FormattingBar(state, onNoteLink = { showNotePicker = true })
        }
    }

    if (showNotePicker) {
        app.jotfile.notes.ui.NotePickerDialog(state.noteChoices(), onDismiss = { showNotePicker = false }) { showNotePicker = false; state.insertNoteLink(it) }
    }
    if (showTags) {
        TagsDialog(state.tags, state.allTags, onDismiss = { showTags = false }, onSave = { state.updateTags(it); showTags = false })
    }
    if (showMove) {
        FolderPickerDialog(state.allFolders, state.folder, onDismiss = { showMove = false }, onPick = { showMove = false; state.moveOpenNote(it) })
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this note?") },
            text = { Text("It moves to the trash, where you can restore it.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}
