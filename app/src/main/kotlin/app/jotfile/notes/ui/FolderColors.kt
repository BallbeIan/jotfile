package app.jotfile.notes.ui

import androidx.compose.ui.graphics.Color

/** Mid-tone colours that read well on both the light and the dark theme. A folder always gets the same one, picked from its path. */
private val Palette = listOf(
    Color(0xFFE5484D), Color(0xFFF76B15), Color(0xFF2FA84F), Color(0xFF12A594),
    Color(0xFF3E8EEA), Color(0xFF7B61D9), Color(0xFFD6409F), Color(0xFF8E8E93),
)

fun defaultFolderColor(path: String): Color = Palette[(path.hashCode() and Int.MAX_VALUE) % Palette.size]

/** The colour the user picked for this folder, or the automatic one. */
fun folderColor(path: String, picked: Map<String, Int>): Color = picked[path]?.let { Color(it) } ?: defaultFolderColor(path)
