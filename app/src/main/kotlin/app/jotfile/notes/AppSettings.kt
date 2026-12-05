package app.jotfile.notes

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeMode(val label: String) { System("Match phone"), Light("Light"), Dark("Dark") }

enum class ListLayout(val label: String) { List("List"), Grid("Side by side") }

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

    fun changeTheme(m: ThemeMode) { theme = m; prefs.edit().putString(THEME, m.name).apply() }
    fun changeTextSize(s: TextSize) { textSize = s; prefs.edit().putString(TEXT, s.name).apply() }
    fun changeListLayout(l: ListLayout) { listLayout = l; prefs.edit().putString(LAYOUT, l.name).apply() }
    fun changeLines(on: Boolean) { lines = on; prefs.edit().putBoolean(LINES, on).apply() }
    fun changeHideWidgetTitles(hide: Boolean) { hideWidgetTitles = hide; prefs.edit().putBoolean(HIDE_TITLES, hide).apply() }

    companion object {
        private const val FILE = "settings"
        private const val THEME = "theme"
        private const val TEXT = "text_size"
        private const val LAYOUT = "list_layout"
        private const val LINES = "list_lines"
        private const val HIDE_TITLES = "hide_widget_titles"

        /** Read without building the state, for the widget. */
        fun hideWidgetTitles(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(HIDE_TITLES, false)
    }
}
