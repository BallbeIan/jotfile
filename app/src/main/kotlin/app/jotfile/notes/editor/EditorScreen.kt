package app.jotfile.notes.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.jotfile.notes.R
import app.jotfile.notes.ui.Inter

@Composable
fun EditorScreen() {
    val state = remember { EditorState(WelcomeNote) }
    val scheme = MaterialTheme.colorScheme
    val transformation = remember(scheme.onSurface, scheme.primary) { MarkdownTransformation(MdColors(scheme.onSurface, scheme.primary)) }
    var menu by remember { mutableStateOf(false) }
    var showTiming by remember { mutableStateOf(true) }
    var timing by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }

    // Timing read-out: time from the edit to the end of the frame that shows it (two frame callbacks later).
    LaunchedEffect(state.value.text) {
        val t0 = state.lastEditNanos
        if (t0 == 0L) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        androidx.compose.runtime.withFrameNanos { }
        val ms = (System.nanoTime() - t0) / 1e6
        val words = state.value.text.split(Regex("\\s+")).count { it.isNotEmpty() }
        timing = "%,d words · styling %.1f ms · edit to frame %.0f ms".format(words, transformation.lastBuildMs, ms)
    }

    // The Surface supplies the content colour for the title and icons (the default is black, invisible in dark mode).
    Surface(Modifier.fillMaxSize(), color = scheme.background, contentColor = scheme.onBackground) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 8.dp))
            IconButton(onClick = { state.undo() }, enabled = state.canUndo) { Icon(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.undo)) }
            IconButton(onClick = { state.redo() }, enabled = state.canRedo) { Icon(Icons.AutoMirrored.Outlined.Redo, stringResource(R.string.redo)) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more)) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("Load 10,000-word test note") }, onClick = { menu = false; state.load(longNote(10_000)) })
                    DropdownMenuItem(text = { Text("Load welcome note") }, onClick = { menu = false; state.load(WelcomeNote) })
                    DropdownMenuItem(text = { Text("Clear") }, onClick = { menu = false; state.load("") })
                    DropdownMenuItem(text = { Text(if (showTiming) "Hide timing" else "Show timing") }, onClick = { menu = false; showTiming = !showTiming })
                }
            }
        }

        // Wide screens (tablets, foldables): keep a readable column in the middle.
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            BoxWithConstraints(Modifier.widthIn(max = 720.dp).fillMaxSize().background(scheme.surface)) {
                val minHeight = maxHeight
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    BasicTextField(
                        value = state.value,
                        onValueChange = state::onValueChange,
                        visualTransformation = transformation,
                        textStyle = TextStyle(fontFamily = Inter, fontSize = 17.sp, color = scheme.onSurface),
                        cursorBrush = SolidColor(scheme.primary),
                        modifier = Modifier.fillMaxWidth().heightIn(min = minHeight).padding(16.dp).focusRequester(focus),
                    )
                }
            }
        }
        if (showTiming && timing.isNotEmpty()) {
            Text(timing, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), fontSize = 11.sp, color = scheme.onSurfaceVariant)
        }
        FormattingBar(state)
    }
    }
}
