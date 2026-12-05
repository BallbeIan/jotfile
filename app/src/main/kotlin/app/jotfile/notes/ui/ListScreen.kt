package app.jotfile.notes.ui

import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.jotfile.core.note.FolderRow
import app.jotfile.core.note.NoteSummary
import app.jotfile.core.note.SortOrder
import app.jotfile.notes.BuildConfig
import app.jotfile.notes.AppState
import app.jotfile.notes.R
import app.jotfile.notes.list.ListState

private val Gap = 16.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListScreen(app: AppState) {
    val list = app.list
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    var sortMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<ListDialog?>(null) }

    BackHandler(enabled = list.searching || list.folder.isNotEmpty()) {
        if (list.searching) list.changeQuery("") else list.up()
    }
    LaunchedEffect(list.message) { list.message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); list.consumeMessage() } }

    Surface(Modifier.fillMaxSize(), color = scheme.background, contentColor = scheme.onBackground) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(start = if (list.folder.isEmpty()) Gap else 4.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (list.folder.isNotEmpty()) IconButton(onClick = { list.up() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                    Text(
                        if (list.folder.isEmpty()) stringResourceAppName() else list.folder.substringAfterLast('/'),
                        Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Box {
                        IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Outlined.Sort, "Sort") }
                        DropdownMenu(sortMenu, { sortMenu = false }) {
                            SortOrder.entries.forEach { o ->
                                DropdownMenuItem(
                                    text = { Text((if (o == list.sort) "✓ " else "") + when (o) { SortOrder.Modified -> "Date modified"; SortOrder.Created -> "Date created"; SortOrder.Title -> "Title" }) },
                                    onClick = { sortMenu = false; list.changeSort(o) },
                                )
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { moreMenu = true }) { Icon(Icons.Outlined.MoreVert, "More") }
                        DropdownMenu(moreMenu, { moreMenu = false }) {
                            DropdownMenuItem(text = { Text("New folder") }, onClick = { moreMenu = false; dialog = ListDialog.NewFolder })
                            DropdownMenuItem(text = { Text("Trash") }, onClick = { moreMenu = false; app.openTrash() })
                            if (list.folder.isNotEmpty()) {
                                DropdownMenuItem(text = { Text("Rename this folder") }, onClick = { moreMenu = false; dialog = ListDialog.RenameFolder })
                                DropdownMenuItem(text = { Text("Delete this folder") }, onClick = { moreMenu = false; dialog = ListDialog.DeleteFolder })
                            }
                            if (BuildConfig.DEBUG) {
                                DropdownMenuItem(text = { Text("New note: 10,000-word test") }, onClick = { moreMenu = false; app.newStressNote() })
                            }
                        }
                    }
                }

                SearchField(list)

                if (list.tags.isNotEmpty() && !list.searching) {
                    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Gap), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(list.tags) { t ->
                            FilterChip(selected = list.tag.equals(t.tag, true), onClick = { list.toggleTag(t.tag) }, label = { Text("${t.tag} ${t.count}") })
                        }
                    }
                }

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (list.searching) SearchResults(list, app) else Notes(list, app) { dialog = it }
                    FloatingActionButton(
                        onClick = { app.newNote() },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(Gap),
                        containerColor = scheme.primary, contentColor = scheme.onPrimary,
                    ) { Icon(Icons.Filled.Add, "New note") }
                }
            }
        }
    }

    when (val d = dialog) {
        ListDialog.NewFolder -> NameDialog("New folder", "", "Create", { dialog = null }) { list.createFolder(it); dialog = null }
        ListDialog.RenameFolder -> NameDialog("Rename folder", list.folder.substringAfterLast('/'), "Rename", { dialog = null }) { list.renameFolder(it); dialog = null }
        ListDialog.DeleteFolder -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Delete this folder?") },
            text = { Text("Only an empty folder can be deleted.") },
            confirmButton = { TextButton(onClick = { dialog = null; list.deleteFolder() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
        )
        is ListDialog.MoveNote -> FolderPickerDialog(list.folders, d.note.folder, { dialog = null }) { list.move(d.note, it); dialog = null }
        null -> {}
    }
}

sealed interface ListDialog {
    data object NewFolder : ListDialog
    data object RenameFolder : ListDialog
    data object DeleteFolder : ListDialog
    class MoveNote(val note: NoteSummary) : ListDialog
}

@Composable
private fun stringResourceAppName() = androidx.compose.ui.res.stringResource(R.string.app_name)

@Composable
private fun SearchField(list: ListState) {
    TextField(
        value = list.query,
        onValueChange = { list.changeQuery(it) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = Gap, vertical = 8.dp),
        placeholder = { Text(if (list.folder.isEmpty()) "Search all notes" else "Search all notes (not just this folder)") },
        leadingIcon = { Icon(Icons.Outlined.Search, null) },
        trailingIcon = { if (list.query.isNotEmpty()) IconButton(onClick = { list.changeQuery("") }) { Icon(Icons.Outlined.Close, "Clear search") } },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { list.changeQuery(list.query) }),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Notes(list: ListState, app: AppState, show: (ListDialog) -> Unit) {
    val l = list.listing
    if (list.loaded && l.folders.isEmpty() && l.pinned.isEmpty() && l.notes.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                if (list.tag != null) "No notes with this tag." else "No notes here yet. Tap + to write one.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(start = Gap, end = Gap, bottom = 96.dp)) {
        if (l.folders.isNotEmpty()) {
            item { SectionLabel("Folders") }
            item { Group(l.folders.size) { i -> FolderItem(l.folders[i]) { list.openFolder(l.folders[i].path) } } }
        }
        if (l.pinned.isNotEmpty()) {
            item { SectionLabel("Pinned") }
            item { Group(l.pinned.size) { i -> NoteItem(l.pinned[i], list, app, show) } }
        }
        if (l.notes.isNotEmpty()) {
            item { SectionLabel(if (l.pinned.isEmpty() && l.folders.isEmpty()) "Notes" else "Notes") }
            item { Group(l.notes.size) { i -> NoteItem(l.notes[i], list, app, show) } }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text.uppercase(), Modifier.padding(start = 12.dp, top = 20.dp, bottom = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** An iOS-style grouped block: rounded, with hairline dividers between rows. */
@Composable
private fun Group(count: Int, row: @Composable (Int) -> Unit) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column {
            for (i in 0 until count) {
                if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                row(i)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderItem(f: FolderRow, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().combinedClickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Folder, null, tint = MaterialTheme.colorScheme.primary)
        Text(f.name, Modifier.weight(1f).padding(start = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(f.noteCount.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteItem(n: NoteSummary, list: ListState, app: AppState, show: (ListDialog) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier.fillMaxWidth().combinedClickable(onClick = { app.openNote(n.path) }, onLongClick = { menu = true }).padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (n.pinned) Icon(Icons.Filled.PushPin, null, Modifier.padding(end = 6.dp), tint = MaterialTheme.colorScheme.primary)
                Text(n.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formatDate(LocalContext.current, n.modifiedMillis), Modifier.padding(start = 8.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (n.preview.isNotEmpty()) Text(n.preview, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (n.conflictOf != null) Text("Conflicted copy of ${n.conflictOf}", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            if (n.tags.isNotEmpty()) Text(n.tags.joinToString("  ") { "#$it" }, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.primary)
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text(if (n.pinned) "Unpin" else "Pin") }, onClick = { menu = false; list.togglePin(n) })
            DropdownMenuItem(text = { Text("Move to folder…") }, onClick = { menu = false; show(ListDialog.MoveNote(n)) })
            DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; list.moveToTrash(n) })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchResults(list: ListState, app: AppState) {
    if (list.results.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) { Text("No matches.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        return
    }
    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(start = Gap, end = Gap, bottom = 96.dp, top = 8.dp)) {
        item {
            Group(list.results.size) { i ->
                val r = list.results[i]
                Column(Modifier.fillMaxWidth().combinedClickable(onClick = { app.openNote(r.note.path) }).padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(r.note.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(highlight(r.snippet, MaterialTheme.colorScheme.primary), fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (r.note.folder.isNotEmpty()) Text(r.note.folder.replace("/", " › "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Bolds the parts of a search snippet that the index wrapped in U+E000 ... U+E001. */
private fun highlight(snippet: String, color: androidx.compose.ui.graphics.Color): AnnotatedString = buildAnnotatedString {
    var on = false
    for (ch in snippet) when (ch) {
        '' -> on = true
        '' -> on = false
        '\n' -> append(' ')
        else -> if (on) withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = color)) { append(ch) } else append(ch)
    }
}

fun formatDate(context: android.content.Context, millis: Long): String {
    val now = System.currentTimeMillis()
    return when {
        DateUtils.isToday(millis) -> DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_SHOW_TIME)
        now - millis < 6 * DateUtils.DAY_IN_MILLIS && millis < now -> DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY)
        else -> DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_YEAR)
    }
}
