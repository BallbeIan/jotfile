package app.jotfile.notes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.jotfile.notes.AppState
import app.jotfile.notes.BuildConfig
import app.jotfile.notes.ColorSlot
import app.jotfile.core.note.SortOrder
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.TextButton
import app.jotfile.notes.ListLayout
import app.jotfile.notes.TextSize
import app.jotfile.notes.ThemeMode

private const val REPO = "https://github.com/BallbeIan/jotfile"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(app: AppState) {
    val scheme = MaterialTheme.colorScheme
    val s = app.settings
    val uri = LocalUriHandler.current
    var showLocation by remember { mutableStateOf(false) }
    var pickSlot by remember { mutableStateOf<ColorSlot?>(null) }
    BackHandler { app.closeSettings() }

    Surface(Modifier.fillMaxSize(), color = scheme.background, contentColor = scheme.onBackground) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize().verticalScroll(rememberScrollState())) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { app.closeSettings() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                    Text("Settings", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                }

                Header("Appearance")
                Card {
                    Text("Theme", Modifier.padding(16.dp, 14.dp, 16.dp, 4.dp), fontWeight = FontWeight.Medium)
                    FlowRow(Modifier.padding(horizontal = 12.dp)) {
                        ThemeMode.entries.forEach { m -> FilterChip(selected = s.theme == m, onClick = { s.changeTheme(m) }, label = { Text(m.label) }, modifier = Modifier.padding(horizontal = 4.dp)) }
                    }
                    HorizontalDivider(Modifier.padding(top = 10.dp, start = 16.dp), color = scheme.outlineVariant)
                    Text("Text size in notes", Modifier.padding(16.dp, 14.dp, 16.dp, 4.dp), fontWeight = FontWeight.Medium)
                    FlowRow(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                        TextSize.entries.forEach { t -> FilterChip(selected = s.textSize == t, onClick = { s.changeTextSize(t) }, label = { Text(t.label) }, modifier = Modifier.padding(horizontal = 4.dp)) }
                    }
                    Text(
                        "The quick brown fox jumps over the lazy dog.\nThis is how your notes will look.",
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        fontSize = s.textSize.sp.sp, lineHeight = (s.textSize.sp * 1.4f).sp,
                    )
                }

                Header("Notes list")
                Card {
                    Text("Layout", Modifier.padding(16.dp, 14.dp, 16.dp, 4.dp), fontWeight = FontWeight.Medium)
                    FlowRow(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                        ListLayout.entries.forEach { l -> FilterChip(selected = s.listLayout == l, onClick = { s.changeListLayout(l) }, label = { Text(l.label) }, modifier = Modifier.padding(horizontal = 4.dp)) }
                    }
                    HorizontalDivider(Modifier.padding(start = 16.dp), color = scheme.outlineVariant)
                    Text("Sort notes by", Modifier.padding(16.dp, 14.dp, 16.dp, 4.dp), fontWeight = FontWeight.Medium)
                    FlowRow(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                        SortOrder.entries.forEach { o ->
                            FilterChip(
                                selected = app.list.sort == o, onClick = { app.list.changeSort(o) },
                                label = { Text(when (o) { SortOrder.Modified -> "Date modified"; SortOrder.Created -> "Date created"; SortOrder.Title -> "Title" }) },
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                    HorizontalDivider(Modifier.padding(start = 16.dp), color = scheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().clickable { s.changeLines(!s.lines) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Lines between notes")
                            Text("A thin grey line between notes in the list layout.", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                        }
                        Switch(checked = s.lines, onCheckedChange = { s.changeLines(it) })
                    }
                }

                Header("Colours")
                Card {
                    val dark = LocalDarkTheme.current
                    ColorSlot.entries.forEach { slot ->
                        val now = when (slot) {
                            ColorSlot.Accent -> scheme.primary; ColorSlot.Background -> scheme.background; ColorSlot.Cards -> scheme.surface
                            ColorSlot.Text -> scheme.onSurface; ColorSlot.Pencil -> scheme.onPrimary
                        }
                        Row(Modifier.fillMaxWidth().clickable { pickSlot = slot }.padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(slot.label, Modifier.weight(1f))
                            Box(Modifier.size(30.dp).clip(CircleShape).background(now).border(1.dp, scheme.outlineVariant, CircleShape))
                        }
                        HorizontalDivider(Modifier.padding(start = 16.dp), color = scheme.outlineVariant)
                    }
                    Text("These apply to the ${if (LocalDarkTheme.current) "dark" else "light"} theme you are in now. Folder colours: hold a folder and let go.", Modifier.padding(16.dp, 10.dp), fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    TextButton(onClick = { s.resetColors(dark) }, Modifier.padding(horizontal = 8.dp)) { Text("Reset all colours in this theme") }
                }

                Header("Home-screen widget")
                Card {
                    Row(Modifier.fillMaxWidth().clickable { app.hideWidgetTitles(!s.hideWidgetTitles) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Hide note titles in the widget")
                            Text("Anyone who sees your home screen can't read them.", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                        }
                        Switch(checked = s.hideWidgetTitles, onCheckedChange = { app.hideWidgetTitles(it) })
                    }
                }

                Header("Your notes")
                Card {
                    Link("Where notes are kept", app.locationName) { showLocation = true }
                    HorizontalDivider(Modifier.padding(start = 16.dp), color = scheme.outlineVariant)
                    Link("Back up all notes…", "Saves a zip of plain .md files") { app.createBackup() }
                    HorizontalDivider(Modifier.padding(start = 16.dp), color = scheme.outlineVariant)
                    Link("Restore from a backup…", "Adds notes from a zip; never overwrites") { app.restoreBackup() }
                    HorizontalDivider(Modifier.padding(start = 16.dp), color = scheme.outlineVariant)
                    Link("Trash", "Deleted notes wait here") { app.openTrash() }
                }

                Header("About")
                Card {
                    Column(Modifier.padding(16.dp)) {
                        Text("Jotfile ${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.Medium)
                        Text(
                            "Simple notes, saved as files you own. Everything stays on your phone: no account, no ads, no tracking, no internet access.",
                            Modifier.padding(top = 4.dp), fontSize = 14.sp, color = scheme.onSurfaceVariant,
                        )
                        Text("By quietloop", Modifier.padding(top = 4.dp), fontSize = 14.sp, color = scheme.onSurfaceVariant)
                    }
                    HorizontalDivider(Modifier.padding(start = 16.dp), color = scheme.outlineVariant)
                    Link("Privacy policy", null) { uri.openUri("$REPO/blob/main/docs/PRIVACY.md") }
                    HorizontalDivider(Modifier.padding(start = 16.dp), color = scheme.outlineVariant)
                    Link("Source code and help", null) { uri.openUri(REPO) }
                    HorizontalDivider(Modifier.padding(start = 16.dp), color = scheme.outlineVariant)
                    Link("Font: Inter (SIL Open Font License)", null) { uri.openUri("https://github.com/rsms/inter") }
                }
                Box(Modifier.padding(bottom = 32.dp))
            }
        }
    }
    pickSlot?.let { slot ->
        val dark = LocalDarkTheme.current
        ColorPickerDialog(slot.label, when (slot) {
            ColorSlot.Accent -> scheme.primary; ColorSlot.Background -> scheme.background; ColorSlot.Cards -> scheme.surface
            ColorSlot.Text -> scheme.onSurface; ColorSlot.Pencil -> scheme.onPrimary
        }, { pickSlot = null }) { c -> s.setColor(slot, dark, c?.toArgb()); pickSlot = null }
    }
    if (showLocation) LocationDialog(app) { showLocation = false }
}

@Composable
private fun Header(text: String) {
    Text(text.uppercase(), Modifier.padding(start = 28.dp, top = 20.dp, bottom = 6.dp).semantics { heading() }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer) { Column { content() } }
}

@Composable
private fun Link(title: String, subtitle: String?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(title)
        if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
