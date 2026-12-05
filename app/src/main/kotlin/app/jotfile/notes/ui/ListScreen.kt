package app.jotfile.notes.ui

import android.net.Uri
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
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items as gridItems
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import app.jotfile.notes.ListLayout
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Sort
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.toArgb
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

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(app: AppState) {
    val list = app.list
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val drag = remember { DragState() }
    var fabCenter by remember { mutableStateOf(Offset.Zero) }
    var moreMenu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<ListDialog?>(null) }

    BackHandler(enabled = list.searching || list.folder.isNotEmpty()) {
        if (list.searching) list.changeQuery("") else list.up()
    }
    LaunchedEffect(list.message) { list.message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); list.consumeMessage() } }

    Surface(Modifier.fillMaxSize(), color = scheme.background, contentColor = scheme.onBackground) {
      Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(start = if (list.folder.isEmpty()) Gap else 4.dp, end = 4.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (list.folder.isNotEmpty()) {
                            val over = drag.active && drag.hover == DropUp
                            val grow by animateFloatAsState(if (over) 1.25f else 1f, spring(), label = "up")
                            IconButton(onClick = { list.up() }, Modifier.dropTarget(drag, DropUp).scale(grow).background(if (over) scheme.primary.copy(alpha = 0.25f) else androidx.compose.ui.graphics.Color.Transparent, androidx.compose.foundation.shape.CircleShape)) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, if (drag.active) "Move up one folder" else "Back")
                            }
                        }
                    Text(
                        if (list.folder.isEmpty()) stringResourceAppName() else list.folder.substringAfterLast('/'),
                        Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Box {
                        IconButton(onClick = { moreMenu = true }) { Icon(Icons.Outlined.MoreVert, "More") }
                        PillMenu(
                            moreMenu, { moreMenu = false },
                            buildList {
                                add(PillItem(Icons.Outlined.CreateNewFolder, "New folder") { dialog = ListDialog.NewFolder })
                                add(PillItem(Icons.Outlined.Settings, "Settings") { app.openSettings() })
                                if (list.folder.isEmpty()) add(PillItem(Icons.Outlined.Delete, "Trash") { app.openTrash() })
                                if (list.folder.isNotEmpty()) {
                                    add(PillItem(Icons.Outlined.DriveFileRenameOutline, "Rename this folder") { dialog = ListDialog.RenameFolder(list.folder) })
                                    add(PillItem(Icons.Outlined.DeleteForever, "Delete this folder") { dialog = ListDialog.DeleteFolder(list.folder) })
                                }
                                if (BuildConfig.DEBUG) {
                                    add(PillItem(Icons.Outlined.BugReport, "New note: 10,000-word test") { app.newStressNote() })
                                    add(PillItem(Icons.Outlined.Science, "Create 1,000 test notes") { list.createTestNotes(1000) })
                                    add(PillItem(Icons.Outlined.CleaningServices, "Delete the test notes") { list.deleteTestNotes() })
                                }
                            },
                        )
                    }
                }

                list.problem?.let { why -> ProblemView(app, why); return@Column }
                if (list.indexing.isNotEmpty()) Text(list.indexing, Modifier.padding(horizontal = Gap), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                if (BuildConfig.DEBUG && list.scanInfo.isNotEmpty()) Text(list.scanInfo, Modifier.padding(horizontal = Gap), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                SearchField(list)

                if (list.tags.isNotEmpty() && !list.searching) {
                    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Gap), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(list.tags) { t ->
                            FilterChip(selected = list.tag.equals(t.tag, true), onClick = { list.toggleTag(t.tag) }, label = { Text("${t.tag} ${t.count}") })
                        }
                    }
                }

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    // Opening a folder slides the new contents in from the right, going up slides them in from the left.
                    var lastFolder by remember { mutableStateOf(list.folder) }
                    val deeper = list.folder.length >= lastFolder.length
                    SideEffect { lastFolder = list.folder }
                    AnimatedContent(
                        targetState = list.folder,
                        transitionSpec = {
                            val dir = if (deeper) 1 else -1
                            (slideInHorizontally(tween(260)) { dir * it / 6 } + fadeIn(tween(240))) togetherWith fadeOut(tween(90))
                        },
                        label = "folder",
                    ) { shownFolder ->
                        androidx.compose.runtime.key(shownFolder) { Column(Modifier.fillMaxSize()) {
                            if (list.listing.folders.isNotEmpty() && !list.searching && list.tag == null) FolderStrip(list, app, drag) { dialog = it }
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                if (list.searching) SearchResults(list, app) else Notes(list, app, drag) { dialog = it }
                            }
                        } }
                    }
                    FloatingActionButton(
                        onClick = { app.newNoteWithReveal(fabCenter, scheme.onPrimary) },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(Gap).onGloballyPositioned { fabCenter = it.boundsInRoot().center },
                        containerColor = scheme.primary, contentColor = scheme.onPrimary,
                        shape = androidx.compose.foundation.shape.CircleShape,
                    ) { Icon(Icons.Outlined.Edit, "New note") }
                }
            }
        }
        if (drag.active) DragGhost(drag)
      }
    }

    when (val d = dialog) {
        ListDialog.NewFolder -> NameDialog("New folder", "", "Create", { dialog = null }, capitalizeWords = true) { list.createFolder(it); dialog = null }
        is ListDialog.RenameFolder -> NameDialog("Rename folder", d.path.substringAfterLast('/'), "Rename", { dialog = null }, capitalizeWords = true) { list.renameFolder(d.path, it); dialog = null }
        is ListDialog.DeleteFolder -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Delete this folder?") },
            text = { Text("Only an empty folder can be deleted.") },
            confirmButton = { TextButton(onClick = { dialog = null; list.deleteFolder(d.path) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
        )
        is ListDialog.MoveNote -> FolderPickerDialog(list.folders, d.note.folder, { dialog = null }) { list.move(d.note, it); dialog = null }
        ListDialog.Location -> LocationDialog(app) { dialog = null }
        is ListDialog.FolderColor -> ColorPickerDialog(
            "Colour for “${d.path.substringAfterLast('/')}”", folderColor(d.path, app.settings.folderColors), { dialog = null },
        ) { c -> app.settings.setFolderColor(d.path, c?.toArgb()); dialog = null }
        null -> {}
    }

    app.pendingFolder?.let { uri ->
        AlertDialog(
            onDismissRequest = { app.pendingFolder = null },
            title = { Text("Use this folder?") },
            text = { Text(Uri.decode(uri.lastPathSegment ?: uri.toString()) + "\n\nCopying adds your current notes to it without overwriting anything. Without copying, the notes you have now stay where they are and you can switch back any time.") },
            confirmButton = { TextButton(onClick = { app.switchLocation(uri, copy = true) }) { Text("Copy notes and switch") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { app.pendingFolder = null }) { Text("Cancel") }
                    TextButton(onClick = { app.switchLocation(uri, copy = false) }) { Text("Just switch") }
                }
            },
        )
    }
}

sealed interface ListDialog {
    data object NewFolder : ListDialog
    class RenameFolder(val path: String) : ListDialog
    class DeleteFolder(val path: String) : ListDialog
    class MoveNote(val note: NoteSummary) : ListDialog
    data object Location : ListDialog
    class FolderColor(val path: String) : ListDialog
}

/** The picked-up note or folder, following the finger. */
@Composable
private fun DragGhost(drag: DragState) {
    val pop by animateFloatAsState(1.08f, spring(dampingRatio = 0.5f), label = "pickup")
    Box(
        Modifier.offset { androidx.compose.ui.unit.IntOffset((drag.pointer.x - 80.dp.toPx()).toInt(), (drag.pointer.y - 28.dp.toPx()).toInt()) }
            .width(160.dp).scale(pop).shadow(14.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (drag.isFolder) Icon(Icons.Outlined.Folder, null, Modifier.padding(end = 8.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Text(drag.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun stringResourceAppName() = androidx.compose.ui.res.stringResource(R.string.app_name)

@Composable
private fun SearchField(list: ListState) {
    TextField(
        value = list.query,
        onValueChange = { list.changeQuery(it) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = Gap, vertical = 8.dp),
        placeholder = { Text(if (list.folder.isEmpty()) "Search all notes" else "Search in this folder") },
        leadingIcon = { Icon(Icons.Outlined.Search, null) },
        trailingIcon = { if (list.query.isNotEmpty()) IconButton(onClick = { list.changeQuery("") }) { Icon(Icons.Outlined.Close, "Clear search") } },
        singleLine = true,
        shape = RoundedCornerShape(50),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { list.changeQuery(list.query) }),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Notes(list: ListState, app: AppState, drag: DragState, show: (ListDialog) -> Unit) {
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
    if (app.settings.listLayout == ListLayout.Grid) {
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Adaptive(170.dp),
            contentPadding = PaddingValues(start = Gap, end = Gap, bottom = 96.dp),
            verticalItemSpacing = 12.dp, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (l.pinned.isNotEmpty()) {
                item(span = StaggeredGridItemSpan.FullLine, key = "h:pinned") { SectionLabel("Pinned") }
                gridItems(l.pinned, key = { "p:" + it.path }) { n -> NoteItem(n, list, app, drag, show, card = true) }
            }
            if (l.notes.isNotEmpty()) {
                item(span = StaggeredGridItemSpan.FullLine, key = "h:notes") { SectionLabel("Notes") }
                gridItems(l.notes, key = { "n:" + it.path }) { n -> NoteItem(n, list, app, drag, show, card = true) }
            }
        }
        return
    }
    val lines = app.settings.lines
    LazyColumn(contentPadding = PaddingValues(start = Gap, end = Gap, bottom = 96.dp)) {
        if (l.pinned.isNotEmpty()) {
            item { SectionLabel("Pinned") }
            groupRows(l.pinned.size, { "p:" + l.pinned[it].path }, lines) { i -> NoteItem(l.pinned[i], list, app, drag, show) }
        }
        if (l.notes.isNotEmpty()) {
            item { SectionLabel("Notes") }
            groupRows(l.notes.size, { "n:" + l.notes[it].path }, lines) { i -> NoteItem(l.notes[i], list, app, drag, show) }
        }
    }
}

/** Folders along the top: colour-washed tiles with a coloured tab, the note count and the name. Notes and folders can be dropped on them. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderStrip(list: ListState, app: AppState, drag: DragState, show: (ListDialog) -> Unit) {
    var menuFor by remember { mutableStateOf<String?>(null) }
    LazyRow(contentPadding = PaddingValues(horizontal = Gap, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(list.listing.folders, key = { it.path }) { f ->
            val c = folderColor(f.path, app.settings.folderColors)
            val shape = RoundedCornerShape(22.dp)
            val over = drag.active && drag.hover == f.path
            val grow by animateFloatAsState(if (over) 1.1f else 1f, spring(dampingRatio = 0.55f), label = "tile")
            val lifted = drag.active && drag.isFolder && drag.path == f.path
            Box {
                Column(
                    Modifier.width(118.dp).height(104.dp).scale(grow).alpha(if (lifted) 0.35f else 1f).clip(shape)
                        .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(c.copy(alpha = if (over) 0.6f else 0.34f), c.copy(alpha = if (over) 0.3f else 0.12f))))
                        .then(if (over) Modifier.border(2.dp, c, shape) else Modifier)
                        .dropTarget(drag, f.path)
                        .semantics(mergeDescendants = true) {}
                        .combinedClickable(onClickLabel = "Open folder", onClick = { list.openFolder(f.path) })
                        .dragSource(drag, f.path, f.name, true, onDrop = { t -> list.moveFolder(f.path, if (t == DropUp) f.path.substringBeforeLast('/', "").substringBeforeLast('/', "") else t) }, onHold = { menuFor = f.path })
                        .padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(26.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(c))
                        Spacer(Modifier.weight(1f))
                        Text(f.noteCount.toString(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                    }
                    Text(f.name, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                PillMenu(
                    menuFor == f.path, { menuFor = null }, horizontal = true, items = listOf(
                        PillItem(Icons.Outlined.DriveFileRenameOutline, "Rename") { show(ListDialog.RenameFolder(f.path)) },
                        PillItem(Icons.Outlined.Palette, "Folder colour") { show(ListDialog.FolderColor(f.path)) },
                        PillItem(Icons.Outlined.DeleteForever, "Delete") { show(ListDialog.DeleteFolder(f.path)) },
                    ),
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, Modifier.padding(start = 4.dp, top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * A grouped block: rounded at the top and bottom, optional hairline dividers between rows. Each row is its own lazy
 * item, so a folder of a thousand notes only builds the rows on screen.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.groupRows(count: Int, key: (Int) -> Any, lines: Boolean = true, row: @Composable (Int) -> Unit) {
    items(count, key = key) { i ->
        val r = 20.dp
        val shape = RoundedCornerShape(topStart = if (i == 0) r else 0.dp, topEnd = if (i == 0) r else 0.dp, bottomStart = if (i == count - 1) r else 0.dp, bottomEnd = if (i == count - 1) r else 0.dp)
        Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column {
                if (i > 0 && lines) HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                row(i)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteItem(n: NoteSummary, list: ListState, app: AppState, drag: DragState, show: (ListDialog) -> Unit, card: Boolean = false) {
    var menu by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val date = formatDate(LocalContext.current, n.modifiedMillis)
    val lifted = drag.active && !drag.isFolder && drag.path == n.path
    Box(if (card) Modifier.alpha(if (lifted) 0.35f else 1f).clip(RoundedCornerShape(22.dp)).background(scheme.surfaceContainer) else Modifier.alpha(if (lifted) 0.35f else 1f)) {
        Column(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) { if (n.pinned) stateDescription = "Pinned" }
                .combinedClickable(
                    onClickLabel = if (n.conflictOf != null) "Compare versions" else "Open note",
                    onClick = { if (n.conflictOf != null) app.openConflict(n.path) else app.openNote(n.path) },
                )
                .dragSource(drag, n.path, n.title, false, onDrop = { t -> list.move(n, if (t == DropUp) list.folder.substringBeforeLast('/', "") else t) }, onHold = { menu = true })
                .padding(horizontal = 16.dp, vertical = if (card) 16.dp else 12.dp),
        ) {
            if (card) {
                Text(n.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (n.preview.isNotEmpty()) Text(n.preview, Modifier.padding(top = 6.dp), fontSize = 14.sp, lineHeight = 20.sp, maxLines = 6, overflow = TextOverflow.Ellipsis, color = scheme.onSurfaceVariant)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(n.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(date, Modifier.padding(start = 8.dp), fontSize = 12.sp, color = scheme.onSurfaceVariant)
                }
                if (n.preview.isNotEmpty()) Text(n.preview, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = scheme.onSurfaceVariant)
            }
            if (n.conflictOf != null) Text("Conflicted copy of ${n.conflictOf} · tap to compare", Modifier.padding(top = 4.dp), fontSize = 12.sp, color = scheme.error)
            if (n.tags.isNotEmpty()) Text(n.tags.joinToString("  ") { "#$it" }, Modifier.padding(top = 6.dp), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = scheme.primary)
            if (card) {
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(date, Modifier.weight(1f), fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    if (n.pinned) Icon(Icons.Filled.PushPin, null, Modifier.size(14.dp), tint = scheme.primary)
                }
            } else if (n.pinned) {
                Icon(Icons.Filled.PushPin, null, Modifier.padding(top = 4.dp).size(14.dp), tint = scheme.primary)
            }
        }
        PillMenu(
            menu, { menu = false }, horizontal = true,
            items = listOf(
                PillItem(Icons.Outlined.PushPin, if (n.pinned) "Unpin" else "Pin") { list.togglePin(n) },
                PillItem(Icons.Outlined.DriveFileMove, "Move to folder") { show(ListDialog.MoveNote(n)) },
                PillItem(Icons.Outlined.Delete, "Delete") { list.moveToTrash(n) },
            ),
        )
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
        groupRows(list.results.size, { "s:" + list.results[it].note.path }) { i ->
            val r = list.results[i]
            Column(Modifier.fillMaxWidth().combinedClickable(onClick = { app.openNote(r.note.path) }).padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(r.note.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(highlight(r.snippet, MaterialTheme.colorScheme.primary), fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (r.note.folder.isNotEmpty()) Text(r.note.folder.replace("/", " › "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

@Composable
private fun ProblemView(app: AppState, why: String) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Can't reach your notes", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(why, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(app.locationName, Modifier.padding(top = 4.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Your notes are safe: nothing was changed or deleted.", Modifier.padding(top = 8.dp), fontSize = 14.sp)
        androidx.compose.material3.Button(onClick = { app.chooseFolder() }, Modifier.padding(top = 16.dp)) { Text("Choose the folder again") }
        TextButton(onClick = { app.onResume() }) { Text("Try again") }
        TextButton(onClick = { app.switchLocation(null, copy = false) }) { Text("Use Jotfile's private storage instead") }
    }
}
