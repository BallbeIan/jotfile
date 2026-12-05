package app.jotfile.notes.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Where the drag ended up when it is dropped on the "move up one level" target instead of a folder. */
const val DropUp = "\u0000up"

/** What is being dragged right now, where the finger is, and which drop targets are on screen. */
class DragState {
    var active by mutableStateOf(false); private set
    var label by mutableStateOf(""); private set
    var isFolder = false; private set
    var path = ""; private set
    var pointer by mutableStateOf(Offset.Zero); private set
    var hover by mutableStateOf<String?>(null); private set
    var grab = Offset.Zero; private set
    val targets = HashMap<String, Rect>()

    fun start(path: String, label: String, isFolder: Boolean, at: Offset) {
        this.path = path; this.label = label; this.isFolder = isFolder; pointer = at; active = true; hover = null
    }
    fun moveBy(d: Offset) {
        pointer += d
        hover = targets.entries.firstOrNull { it.value.contains(pointer) && !(isFolder && it.key == path) }?.key
    }
    fun end() { active = false; hover = null }
}

/**
 * Long-press then drag. Letting go over a drop target calls [onDrop] with the target (a folder path or [DropUp]);
 * letting go without moving calls [onHold]. Put this AFTER the click modifier so a finished drag isn't also a tap.
 */
fun Modifier.dragSource(drag: DragState, path: String, label: String, isFolder: Boolean, onDrop: (String) -> Unit, onHold: () -> Unit): Modifier = composed {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val haptic = LocalHapticFeedback.current
    var travelled by remember { mutableStateOf(0f) }
    var lastHover by remember { mutableStateOf<String?>(null) }
    this.onGloballyPositioned { coords = it }.pointerInput(path) {
        detectDragGesturesAfterLongPress(
            onDragStart = { off ->
                travelled = 0f
                drag.start(path, label, isFolder, (coords?.positionInRoot() ?: Offset.Zero) + off)
                lastHover = null
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            },
            onDrag = { change, amount ->
                change.consume()
                travelled += amount.getDistance()
                drag.moveBy(amount)
                if (drag.hover != lastHover) { lastHover = drag.hover; if (lastHover != null) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
            },
            onDragEnd = {
                val target = drag.hover
                drag.end()
                if (target != null) onDrop(target) else if (travelled < viewConfiguration.touchSlop * 2) onHold()
            },
            onDragCancel = { drag.end() },
        )
    }
}

/** Registers this view as a drop target while it is on screen. */
fun Modifier.dropTarget(drag: DragState, key: String): Modifier = composed {
    androidx.compose.runtime.DisposableEffect(key) { onDispose { drag.targets.remove(key) } }
    this.onGloballyPositioned { drag.targets[key] = Rect(it.positionInRoot(), androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat())) }
}

class PillItem(val icon: ImageVector, val label: String, val onClick: () -> Unit)

/** A slim pill with one round icon button per option; the circles pop in one after another. */
@Composable
fun PillMenu(expanded: Boolean, onDismiss: () -> Unit, items: List<PillItem>, horizontal: Boolean = false) {
    DropdownMenu(
        expanded, onDismiss,
        shape = RoundedCornerShape(32.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp, tonalElevation = 0.dp,
    ) {
        if (horizontal) {
            androidx.compose.foundation.layout.Row(Modifier.padding(horizontal = 6.dp)) {
                items.forEachIndexed { i, item -> PillCircle(i, item, horizontal = true) { onDismiss(); item.onClick() } }
            }
        } else {
            Column(Modifier.padding(horizontal = 6.dp)) {
                items.forEachIndexed { i, item -> PillCircle(i, item) { onDismiss(); item.onClick() } }
            }
        }
    }
}

@Composable
private fun PillCircle(index: Int, item: PillItem, horizontal: Boolean = false, onClick: () -> Unit) {
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(index * 45L); pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)) }
    Box(
        Modifier.padding(horizontal = if (horizontal) 3.dp else 0.dp, vertical = if (horizontal) 0.dp else 3.dp).scale(pop.value).size(44.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
            .semantics { contentDescription = item.label }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) { Icon(item.icon, null, tint = MaterialTheme.colorScheme.onSurface) }
}
