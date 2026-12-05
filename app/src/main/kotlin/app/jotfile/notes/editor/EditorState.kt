package app.jotfile.notes.editor

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import app.jotfile.core.edit.EditState
import app.jotfile.core.edit.UndoHistory

/** Holds the text field value and drives undo/redo and the formatting actions. */
class EditorState(initial: String) {
    var value by mutableStateOf(TextFieldValue(initial))
        private set
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set
    /** Uptime of the last text edit, used by the timing read-out. */
    var lastEditNanos = 0L
        private set

    private val history = UndoHistory(initial.toEditState())

    fun onValueChange(v: TextFieldValue) {
        if (v.text != value.text) lastEditNanos = System.nanoTime()
        value = v
        history.onChange(v.toEditState(), SystemClock.uptimeMillis())
        sync()
    }

    /** Runs a formatting action as its own undo step. */
    fun apply(action: (EditState) -> EditState) {
        val next = action(value.toEditState())
        lastEditNanos = System.nanoTime()
        value = TextFieldValue(next.text, TextRange(next.selStart, next.selEnd))
        history.onChange(next, SystemClock.uptimeMillis(), newStep = true)
        sync()
    }

    fun undo() = history.undo()?.let { show(it) }
    fun redo() = history.redo()?.let { show(it) }

    fun load(text: String) {
        value = TextFieldValue(text)
        history.reset(text.toEditState())
        lastEditNanos = System.nanoTime()
        sync()
    }

    private fun show(s: EditState) {
        value = TextFieldValue(s.text, TextRange(s.selStart, s.selEnd))
        lastEditNanos = System.nanoTime()
        sync()
    }

    private fun sync() {
        canUndo = history.canUndo
        canRedo = history.canRedo
    }
}

private fun String.toEditState() = EditState(this, 0, 0)
private fun TextFieldValue.toEditState() = EditState(text, selection.start, selection.end)
