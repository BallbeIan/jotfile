package app.jotfile.notes.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import app.jotfile.notes.AppSettings
import app.jotfile.notes.JotfileApp
import app.jotfile.notes.MainActivity
import app.jotfile.notes.R
import app.jotfile.notes.index.NoteIndex

/** Home-screen widget: the latest notes (pinned first), and a + button for a new one. */
class NotesWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = build(context)
        for (id in ids) manager.updateAppWidget(id, views)
    }

    companion object {
        private val ROWS = intArrayOf(R.id.widget_row1, R.id.widget_row2, R.id.widget_row3, R.id.widget_row4, R.id.widget_row5)

        /** Redraws every placed widget. Call after notes may have changed (the app does when it leaves the screen). */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, NotesWidget::class.java))
            if (ids.isEmpty()) return
            val views = build(context)
            for (id in ids) manager.updateAppWidget(id, views)
        }

        private fun open(context: Context, code: Int, configure: Intent.() -> Unit): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply { configure() }
            return PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        private fun build(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_notes)
            views.setOnClickPendingIntent(R.id.widget_new, open(context, 0) { action = MainActivity.ACTION_NEW_NOTE })
            // Tapping anywhere else on the widget just opens the app.
            views.setOnClickPendingIntent(R.id.widget_root, open(context, 1) { action = Intent.ACTION_MAIN })

            // Titles come from the search index (a cache of the files), so drawing the widget never touches the notes folder.
            val app = context.applicationContext as JotfileApp
            val hidden = AppSettings.hideWidgetTitles(context)
            val notes = if (hidden) emptyList() else try {
                val index = NoteIndex(context.applicationContext, app.indexName())
                try {
                    index.all().filter { it.conflictOf == null }.sortedWith(compareByDescending<app.jotfile.core.note.NoteSummary> { it.pinned }.thenByDescending { it.modifiedMillis }).take(ROWS.size)
                } finally { index.close() }
            } catch (e: Exception) { emptyList() }

            for ((i, row) in ROWS.withIndex()) {
                val n = notes.getOrNull(i)
                if (n == null) {
                    views.setViewVisibility(row, if (i == 0) View.VISIBLE else View.GONE)
                    if (i == 0) views.setTextViewText(row, context.getString(if (hidden) R.string.widget_hidden else R.string.widget_empty))
                    views.setOnClickPendingIntent(row, null)
                } else {
                    views.setViewVisibility(row, View.VISIBLE)
                    views.setTextViewText(row, (if (n.pinned) "📌 " else "") + n.title)
                    views.setOnClickPendingIntent(row, open(context, 10 + i) { action = MainActivity.ACTION_OPEN_NOTE; putExtra(MainActivity.EXTRA_PATH, n.path) })
                }
            }
            return views
        }
    }
}
