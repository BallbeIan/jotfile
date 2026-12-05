package app.jotfile.notes.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, capitalizeWords: Boolean = false, onDone: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                text, { text = it }, singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = if (capitalizeWords) androidx.compose.ui.text.input.KeyboardCapitalization.Words else androidx.compose.ui.text.input.KeyboardCapitalization.None),
            )
        },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onDone(text.trim()) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Folder paths are "" for the top level, otherwise "a" or "a/b". */
@Composable
fun FolderPickerDialog(folders: List<String>, current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val options = listOf("") + folders
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to folder") },
        text = {
            LazyColumn {
                items(options) { f ->
                    val label = if (f.isEmpty()) "Notes (top level)" else f.replace("/", " › ")
                    Text(
                        if (f == current) "$label  ✓" else label,
                        Modifier.fillMaxWidth().clickable { onPick(f) }.padding(vertical = 12.dp),
                        color = if (f == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagsDialog(current: List<String>, suggestions: List<String>, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    var text by remember { mutableStateOf(current.joinToString(", ")) }
    fun parsed() = text.split(',', '#', '\n').map { it.trim().replace(Regex("\\s+"), "-") }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tags") },
        text = {
            Column {
                OutlinedTextField(text, { text = it }, label = { Text("Separate tags with commas") }, modifier = Modifier.fillMaxWidth())
                if (suggestions.isNotEmpty()) {
                    Text("Your tags", Modifier.padding(top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.labelMedium)
                    FlowRow {
                        val now = parsed()
                        suggestions.forEach { t ->
                            val on = now.any { it.equals(t, true) }
                            FilterChip(
                                selected = on,
                                onClick = {
                                    val next = if (on) now.filterNot { it.equals(t, true) } else now + t
                                    text = next.joinToString(", ")
                                },
                                label = { Text(t) },
                                modifier = Modifier.padding(end = 6.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(parsed()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Where the notes are kept, and how to change it. Used from Settings and from the unreachable-folder screen. */
@Composable
fun LocationDialog(app: app.jotfile.notes.AppState, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Where your notes are kept") },
        text = {
            Column {
                Text(app.locationName, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                Text(
                    "Notes are plain .md files. Pick a folder on your phone, SD card or a synced folder (for example one a sync app watches) and Jotfile will read and write the files there. Notes you already have are not touched; you can copy them to the new folder.",
                    Modifier.padding(top = 8.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onDismiss(); app.chooseFolder() }) { Text("Choose a folder…") } },
        dismissButton = {
            androidx.compose.foundation.layout.Row {
                TextButton(onClick = onDismiss) { Text("Close") }
                TextButton(onClick = { onDismiss(); app.switchLocation(null, copy = false) }) { Text("Use private storage") }
            }
        },
    )
}
