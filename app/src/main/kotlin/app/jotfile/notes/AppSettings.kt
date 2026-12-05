package app.jotfile.notes

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeMode(val label: String) { System("Match phone"), Light("Light"), Dark("Dark") }

enum class ListLayout(val label: String) { List("List"), Grid("Side by side") }

/** The colours the user can change. Each one is stored separately for the light and the dark theme. */
enum class ColorSlot(val label: String) {
    Accent("Accent (buttons, links)"), Background("Background"), Cards("Cards and note page"), Text("Text"), Pencil("Pencil icon and the new-note flash")
}

enum class TextSize(val label: String, val sp: Float) {
    Small("Small", 15f), Default("Default", 17f), Large("Large", 20f), Larger("Larger", 24f)
}

/** The user's choices from the Settings screen, kept in their own preferences file (the widget reads it too). */
class AppSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var theme by mutableStateOf(runCatching { ThemeMode.valueOf(prefs.getString(THEME, "") ?: "") }.getOrDefault(ThemeMode.System))
        private set
    var textSize by mutableStateOf(runCatching { TextSize.valueOf(prefs.getString(TEXT, "") ?: "") }.getOrDefault(TextSize.Default))
        private set
    var listLayout by mutableStateOf(runCatching { ListLayout.valueOf(prefs.getString(LAYOUT, "") ?: "") }.getOrDefault(ListLayout.Grid))
        private set
    var lines by mutableStateOf(prefs.getBoolean(LINES, true))
        private set
    var hideWidgetTitles by mutableStateOf(prefs.getBoolean(HIDE_TITLES, false))
        private set

    private val colorOverrides = mutableStateMapOf<String, Int>().also { m ->
        for (slot in ColorSlot.entries) for (dark in listOf(false, true)) { val k = colorKey(slot, dark); if (prefs.contains(k)) m[k] = prefs.getInt(k, 0) }
    }
    /** Folder colours the user picked, by folder path. */
    val folderColors = mutableStateMapOf<String, Int>().also { m ->
        runCatching { val o = org.json.JSONObject(prefs.getString(FOLDER_COLORS, "{}") ?: "{}"); o.keys().forEach { m[it] = o.getInt(it) } }
    }

    fun colorOverride(slot: ColorSlot, dark: Boolean): Int? = colorOverrides[colorKey(slot, dark)]
    fun setColor(slot: ColorSlot, dark: Boolean, argb: Int?) {
        val k = colorKey(slot, dark)
        if (argb == null) { colorOverrides.remove(k); prefs.edit().remove(k).apply() } else { colorOverrides[k] = argb; prefs.edit().putInt(k, argb).apply() }
    }
    fun resetColors(dark: Boolean) { for (slot in ColorSlot.entries) setColor(slot, dark, null) }

    fun setFolderColor(path: String, argb: Int?) {
        if (argb == null) folderColors.remove(path) else folderColors[path] = argb
        saveFolderColors()
    }
    /** A folder was renamed or moved: its colour (and its sub-folders') follows. */
    fun moveFolderColors(from: String, to: String) {
        val moved = folderColors.keys.filter { it == from || it.startsWith("$from/") }
        if (moved.isEmpty()) return
        for (k in moved) { val c = folderColors.remove(k)!!; folderColors[to + k.removePrefix(from)] = c }
        saveFolderColors()
    }
    private fun saveFolderColors() {
        val o = org.json.JSONObject(); folderColors.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString(FOLDER_COLORS, o.toString()).apply()
    }

    fun changeTheme(m: ThemeMode) { theme = m; prefs.edit().putString(THEME, m.name).apply() }
    fun changeTextSize(s: TextSize) { textSize = s; prefs.edit().putString(TEXT, s.name).apply() }
    fun changeListLayout(l: ListLayout) { listLayout = l; prefs.edit().putString(LAYOUT, l.name).apply() }
    fun changeLines(on: Boolean) { lines = on; prefs.edit().putBoolean(LINES, on).apply() }
    fun changeHideWidgetTitles(hide: Boolean) { hideWidgetTitles = hide; prefs.edit().putBoolean(HIDE_TITLES, hide).apply() }

    companion object {
        private const val FILE = "settings"
        private const val FOLDER_COLORS = "folder_colors"
        private fun colorKey(slot: ColorSlot, dark: Boolean) = "color_${if (dark) "dark" else "light"}_${slot.name}"
        private const val THEME = "theme"
        private const val TEXT = "text_size"
        private const val LAYOUT = "list_layout"
        private const val LINES = "list_lines"
        private const val HIDE_TITLES = "hide_widget_titles"

        /** Read without building the state, for the widget. */
        fun hideWidgetTitles(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(HIDE_TITLES, false)
    }
}
