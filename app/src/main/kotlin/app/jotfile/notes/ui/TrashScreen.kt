package app.jotfile.notes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.jotfile.core.note.FileNames
import app.jotfile.core.note.NoteFile
import app.jotfile.notes.AppState

@Composable
fun TrashScreen(app: AppState) {
    val list = app.list
    val scheme = MaterialTheme.colorScheme
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<NoteFile?>(null) }
    BackHandler { app.closeTrash() }

    Surface(Modifier.fillMaxSize(), color = scheme.background, contentColor = scheme.onBackground) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { app.closeTrash() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                    Text("Trash", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    TextButton(enabled = list.trash.isNotEmpty(), onClick = { confirmEmpty = true }) { Text("Empty") }
                }
                if (list.trash.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) { Text("The trash is empty.", color = scheme.onSurfaceVariant) }
                } else {
                    LazyColumn(Modifier.padding(horizontal = 16.dp)) {
                        items(list.trash) { f ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                                Text(FileNames.baseOf(f.name), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row {
                                    TextButton(onClick = { list.restore(f) }) { Text("Restore") }
                                    TextButton(onClick = { confirmDelete = f }) { Text("Delete forever", color = scheme.error) }
                                    Text(formatDate(LocalContext.current, f.modifiedMillis), Modifier.weight(1f).padding(top = 12.dp), fontSize = 12.sp, color = scheme.onSurfaceVariant)
                                }
                            }
                            HorizontalDivider(color = scheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }

    if (confirmEmpty) AlertDialog(
        onDismissRequest = { confirmEmpty = false },
        title = { Text("Empty the trash?") },
        text = { Text("All notes in the trash are deleted for good. This can't be undone.") },
        confirmButton = { TextButton(onClick = { confirmEmpty = false; list.emptyTrash() }) { Text("Delete all", color = scheme.error) } },
        dismissButton = { TextButton(onClick = { confirmEmpty = false }) { Text("Cancel") } },
    )
    confirmDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete forever?") },
            text = { Text("“${FileNames.baseOf(f.name)}” will be deleted for good. This can't be undone.") },
            confirmButton = { TextButton(onClick = { confirmDelete = null; list.deleteForever(f) }) { Text("Delete", color = scheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}
