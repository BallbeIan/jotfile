package app.jotfile.notes.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private val Swatches = listOf(
    0xFFFBBF24, 0xFFB45309, 0xFFF76B15, 0xFFE5484D, 0xFFD6409F, 0xFF7B61D9, 0xFF4F46E5, 0xFF3E8EEA,
    0xFF12A594, 0xFF2FA84F, 0xFF84CC16, 0xFF8E8E93, 0xFFFFFFFF, 0xFFF6F3EE, 0xFF1C1917, 0xFF000000,
).map { Color(it) }

/** Pick a colour from a few swatches or type a hex code. [onPick] gets null for "back to the default". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPickerDialog(title: String, current: Color, onDismiss: () -> Unit, onPick: (Color?) -> Unit) {
    var hex by remember { mutableStateOf("") }
    val parsed = parseHex(hex)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                FlowRow {
                    Swatches.forEach { c ->
                        Box(
                            Modifier.padding(4.dp).size(40.dp).clip(CircleShape).background(c)
                                .clickable { onPick(c) }
                                .semantics { contentDescription = "Colour ${"#%06X".format(c.toArgb() and 0xFFFFFF)}" },
                        )
                    }
                }
                OutlinedTextField(
                    hex, { hex = it.take(7) }, Modifier.padding(top = 12.dp), singleLine = true,
                    label = { Text("Hex code, like #FBBF24") },
                    supportingText = { Text("Now: #%06X".format(current.toArgb() and 0xFFFFFF)) },
                    isError = hex.isNotEmpty() && parsed == null,
                )
            }
        },
        confirmButton = { TextButton(enabled = parsed != null, onClick = { onPick(parsed) }) { Text("Use this code") } },
        dismissButton = {
            Column {
                TextButton(onClick = { onPick(null) }) { Text("Back to default") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

private fun parseHex(s: String): Color? {
    val h = s.trim().removePrefix("#")
    if (h.length != 6 || !h.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
    return Color(0xFF000000 or h.toLong(16))
}
