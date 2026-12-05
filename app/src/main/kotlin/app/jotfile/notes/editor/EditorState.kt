package app.jotfile.notes.editor

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.jotfile.core.edit.EditState
import app.jotfile.core.edit.UndoHistory

/** Owns the note text history and drives undo/redo and the formatting actions on the [MarkdownEditText]. */
class EditorState(initial: String) : MarkdownEditText.Host {
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set
    var timing by mutableStateOf("")
        private set

    private var view: MarkdownEditText? = null
    private val history = UndoHistory(EditState(initial, 0, 0))

    fun attach(v: MarkdownEditText) {
        view = v
        v.host = this
        val s = history.current
        v.loadText(s.text, s.selStart, s.selEnd)
        timing = "%,d words".format(wordCount())
        sync()
    }

    override fun onUserEdit(text: String, selStart: Int, selEnd: Int) {
        history.onChange(EditState(text, selStart, selEnd), SystemClock.uptimeMillis())
        sync()
    }

    override fun onSelection(selStart: Int, selEnd: Int) {
        history.onChange(history.current.copy(selStart = selStart, selEnd = selEnd), SystemClock.uptimeMillis())
    }

    override fun onTiming(styleMs: Double, editToFrameMs: Double) {
        timing = "%,d words · styling %.1f ms · edit to frame %.0f ms".format(wordCount(), styleMs, editToFrameMs)
    }

    private fun wordCount(): Int {
        var words = 0
        var inWord = false
        for (c in history.current.text) {
            if (c.isWhitespace()) inWord = false else if (!inWord) { inWord = true; words++ }
        }
        return words
    }

    fun setStyling(on: Boolean) { view?.stylingEnabled = on }

    /** Runs a formatting action as its own undo step. */
    fun apply(action: (EditState) -> EditState) {
        val v = view ?: return
        val next = action(EditState(v.text.toString(), v.selectionStart, v.selectionEnd))
        history.onChange(next, SystemClock.uptimeMillis(), newStep = true)
        v.setEditState(next)
        sync()
    }

    fun undo() { history.undo()?.let { view?.setEditState(it) }; sync() }
    fun redo() { history.redo()?.let { view?.setEditState(it) }; sync() }

    fun load(text: String) {
        history.reset(EditState(text, 0, 0))
        view?.loadText(text)
        timing = "%,d words".format(wordCount())
        sync()
    }

    private fun sync() {
        canUndo = history.canUndo
        canRedo = history.canRedo
    }
}
