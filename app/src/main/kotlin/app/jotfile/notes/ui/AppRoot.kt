package app.jotfile.notes.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.hypot
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.jotfile.notes.AppState
import app.jotfile.notes.Screen
import app.jotfile.notes.editor.EditorScreen

@Composable
fun AppRoot(app: AppState) {
    AnimatedContent(
        targetState = app.screen,
        transitionSpec = {
            when {
                // The new-note circle already covers the screen: just cross-fade underneath it.
                app.reveal != null -> fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                targetState == Screen.List -> (slideInHorizontally(tween(300)) { -it / 5 } + fadeIn(tween(260))) togetherWith (slideOutHorizontally(tween(300)) { it / 3 } + fadeOut(tween(200)))
                else -> (slideInHorizontally(tween(300)) { it / 3 } + fadeIn(tween(260))) togetherWith (slideOutHorizontally(tween(300)) { -it / 5 } + fadeOut(tween(200)))
            }
        },
        label = "screen",
    ) { screen ->
        when (screen) {
            Screen.List -> ListScreen(app)
            Screen.Editor -> EditorScreen(app.editor, app.settings.textSize.sp, onBack = { app.closeEditor() }, onDelete = { app.deleteOpenNote() })
            Screen.Trash -> TrashScreen(app)
            Screen.Conflict -> ConflictScreen(app)
            Screen.Settings -> SettingsScreen(app)
        }
    }
    RevealOverlay(app)
    app.busy?.let { text ->
        // Blocks taps while notes are being copied to a new folder.
        Box(Modifier.fillMaxSize().background(Color(0xAA000000)), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text(text, Modifier.padding(top = 12.dp), color = Color.White, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** A solid circle that grows from the new-note button to cover the screen, then fades away as the empty note appears under it. */
@Composable
private fun RevealOverlay(app: AppState) {
    val r = app.reveal ?: return
    val grow = remember(r) { Animatable(0f) }
    val fade = remember(r) { Animatable(1f) }
    LaunchedEffect(r) {
        grow.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        app.newNote()
        delay(80)
        fade.animateTo(0f, tween(240))
        app.reveal = null
    }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }   // no taps while it plays
            .drawBehind {
                val far = maxOf(
                    hypot(r.center.x, r.center.y), hypot(size.width - r.center.x, r.center.y),
                    hypot(r.center.x, size.height - r.center.y), hypot(size.width - r.center.x, size.height - r.center.y),
                )
                drawCircle(r.color.copy(alpha = fade.value), radius = far * grow.value, center = r.center)
            },
    )
}
