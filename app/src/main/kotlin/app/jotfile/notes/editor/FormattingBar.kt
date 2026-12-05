package app.jotfile.notes.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import app.jotfile.core.edit.Formatting
import app.jotfile.notes.R

@Composable
fun FormattingBar(state: EditorState, modifier: Modifier = Modifier, onNoteLink: () -> Unit = {}) {
    Surface(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.surface, shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp), tonalElevation = 0.dp) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp)) {
            TextButton(stringResource(R.string.fmt_heading), "H", FontWeight.Bold) { state.apply(Formatting::cycleHeading) }
            TextButton(stringResource(R.string.fmt_bold), "B", FontWeight.Bold) { state.toggleInline("**") }
            TextButton(stringResource(R.string.fmt_italic), "I", FontWeight.Normal, italic = true) { state.toggleInline("*") }
            IconButton(stringResource(R.string.fmt_bullets), Icons.AutoMirrored.Outlined.FormatListBulleted) { state.apply { Formatting.toggleLine(it, Formatting.LineKind.Bullet) } }
            IconButton(stringResource(R.string.fmt_numbers), Icons.Outlined.FormatListNumbered) { state.apply { Formatting.toggleLine(it, Formatting.LineKind.Numbered) } }
            IconButton(stringResource(R.string.fmt_checkbox), Icons.Outlined.CheckBox) { state.apply { Formatting.toggleLine(it, Formatting.LineKind.Checkbox) } }
            IconButton("Link to another note", Icons.Outlined.Description, onNoteLink)
            IconButton(stringResource(R.string.fmt_link), Icons.Outlined.AddLink) { state.apply(Formatting::insertLink) }
            IconButton(stringResource(R.string.fmt_image), Icons.Outlined.Image) { state.apply(Formatting::insertImage) }
        }
    }
}

@Composable
private fun TextButton(description: String, label: String, weight: FontWeight, italic: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .semantics { contentDescription = description; role = Role.Button }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 18.sp, fontWeight = weight, fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun IconButton(description: String, icon: ImageVector, onClick: () -> Unit) {
    Box(
        Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = MaterialTheme.colorScheme.primary)
    }
}
