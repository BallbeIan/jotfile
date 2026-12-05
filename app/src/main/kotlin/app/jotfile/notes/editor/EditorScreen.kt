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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.sp
import app.jotfile.notes.R

@Composable
fun EditorScreen(state: EditorState) {
    val mdTheme = remember { MdTheme() }
    val scheme = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    var showTiming by remember { mutableStateOf(true) }
    var styling by remember { mutableStateOf(true) }
    var showNotes by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(state.message) {
        state.message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); state.consumeMessage() }
    }

    // The Surface supplies the content colour for the title and icons (the default is black, invisible in dark mode).
    Surface(Modifier.fillMaxSize(), color = scheme.background, contentColor = scheme.onBackground) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(state.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // Save state, and the prototype timing read-out. It lives up here because the editor view is drawn
                    // above anything below it.
                    val line = listOf(state.status, if (showTiming) state.timing else "").filter { it.isNotEmpty() }.joinToString(" · ")
                    Text(line.ifEmpty { " " }, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = scheme.onSurfaceVariant)
                }
                IconButton(onClick = { state.undo() }, enabled = state.canUndo) { Icon(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.undo)) }
                IconButton(onClick = { state.redo() }, enabled = state.canRedo) { Icon(Icons.AutoMirrored.Outlined.Redo, stringResource(R.string.redo)) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more)) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("New note") }, onClick = { menu = false; state.newNote() })
                        DropdownMenuItem(text = { Text("Notes…") }, onClick = { menu = false; state.refreshNotes(); showNotes = true })
                        DropdownMenuItem(text = { Text("New note: 10,000-word test") }, onClick = { menu = false; state.newStressNote() })
                        if (BuildConfig.DEBUG) {
                            DropdownMenuItem(text = { Text("Simulate outside edit (test)") }, onClick = { menu = false; state.simulateOutsideEdit() })
                        }
                        DropdownMenuItem(text = { Text(if (styling) "Turn styling off (test)" else "Turn styling on") }, onClick = { menu = false; styling = !styling; state.setStyling(styling) })
                        DropdownMenuItem(text = { Text(if (showTiming) "Hide timing" else "Show timing") }, onClick = { menu = false; showTiming = !showTiming })
                    }
                }
            }

            // Wide screens (tablets, foldables): keep a readable column in the middle.
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = 720.dp).fillMaxSize().background(scheme.surface)) {
                    val text = scheme.onSurface.toArgb()
                    val accent = scheme.primary.toArgb()
                    AndroidView(
                        modifier = Modifier.fillMaxSize().clipToBounds(),
                        factory = { ctx ->
                            mdTheme.set(text, accent)
                            MarkdownEditText(ctx, mdTheme).also { it.setTextColor(text); state.attach(it) }
                        },
                        update = { it.applyColors(text, accent) },
                    )
                }
            }
            FormattingBar(state)
        }
    }

    if (showNotes) {
        AlertDialog(
            onDismissRequest = { showNotes = false },
            confirmButton = { TextButton(onClick = { showNotes = false }) { Text("Close") } },
            title = { Text("Notes") },
            text = {
                if (state.notes.isEmpty()) Text("No notes yet.")
                else LazyColumn {
                    items(state.notes) { n ->
                        Text(
                            n.path + if (n.conflictOf != null) "  (conflicted copy)" else "",
                            Modifier.fillMaxWidth().clickable { showNotes = false; state.openNote(n.path) }.padding(vertical = 12.dp),
                            color = if (n.conflictOf != null) scheme.error else scheme.onSurface,
                        )
                    }
                }
            },
        )
    }
}
