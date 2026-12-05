package app.jotfile.notes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.jotfile.core.note.ConflictChoice
import app.jotfile.core.note.DiffOp
import app.jotfile.notes.AppState

/** Compare a note with its conflicted copy (made when another app or a sync tool changed the same note) and decide. */
@Composable
fun ConflictScreen(app: AppState) {
    val c = app.conflict ?: return
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    var confirm by remember { mutableStateOf<ConflictChoice?>(null) }
    BackHandler { app.closeConflict() }

    Surface(Modifier.fillMaxSize(), color = scheme.background, contentColor = scheme.onBackground) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { app.closeConflict() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                    Text("Two versions of a note", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                if (c.loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    return@Column
                }
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(c.originalPath.substringAfterLast('/'), fontWeight = FontWeight.SemiBold)
                    Text(
                        if (c.originalMissing) "The original note is gone. Only the copy is left."
                        else "Original, changed ${formatDate(context, c.originalTime)}  ·  Copy, saved ${formatDate(context, c.copyTime)}",
                        fontSize = 12.sp, color = scheme.onSurfaceVariant,
                    )
                    Text(
                        "Red lines are only in the original, green lines are only in the copy.",
                        Modifier.padding(top = 4.dp), fontSize = 12.sp, color = scheme.onSurfaceVariant,
                    )
                }
                val same = c.diff.all { it.op == DiffOp.Same }
                if (same) Text("The text is identical. Only the notes' details differ.", Modifier.padding(16.dp), color = scheme.onSurfaceVariant)
                LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 8.dp)) {
                    items(c.diff) { d ->
                        val bg = when (d.op) { DiffOp.Removed -> Color(0x33D32F2F); DiffOp.Added -> Color(0x3343A047); else -> Color.Transparent }
                        val mark = when (d.op) { DiffOp.Removed -> "− "; DiffOp.Added -> "+ "; else -> "  " }
                        Text(mark + d.text, Modifier.fillMaxWidth().background(bg, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                    }
                }
                Column(Modifier.padding(16.dp)) {
                    if (c.working) { CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally)); return@Column }
                    if (!c.originalMissing) {
                        Button(onClick = { confirm = ConflictChoice.KeepOriginal }, Modifier.fillMaxWidth()) { Text("Keep the original, delete the copy") }
                        OutlinedButton(onClick = { confirm = ConflictChoice.UseCopy }, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Use the copy, replace the original") }
                    } else {
                        Button(onClick = { confirm = ConflictChoice.UseCopy }, Modifier.fillMaxWidth()) { Text("Restore the note from the copy") }
                    }
                    OutlinedButton(onClick = { app.resolveConflict(ConflictChoice.KeepBoth) }, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Keep both as separate notes") }
                    TextButton(onClick = { app.openNote(c.copyPath) }, Modifier.fillMaxWidth()) { Text("Open the copy to edit it") }
                }
            }
        }
    }

    confirm?.let { choice ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (choice == ConflictChoice.KeepOriginal) "Delete the copy?" else "Replace the original?") },
            text = {
                Text(
                    if (choice == ConflictChoice.KeepOriginal) "The copy's text is deleted for good. The original stays as it is."
                    else "The original's text is replaced by the copy's, and the copy is removed. The original's text is lost.",
                )
            },
            confirmButton = { TextButton(onClick = { confirm = null; app.resolveConflict(choice) }) { Text("Yes, do it", color = scheme.error) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}
