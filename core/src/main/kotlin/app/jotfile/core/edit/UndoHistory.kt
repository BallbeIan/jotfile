package app.jotfile.core.edit

/**
 * Undo/redo as snapshots. Typing is grouped: consecutive single-character inserts (or deletes) within [groupMs]
 * form one step, a cursor move or a multi-character edit (paste, format, autocorrect) starts a new one.
 * Time is passed in so this stays pure and testable.
 */
class UndoHistory(initial: EditState, private val maxSteps: Int = 200, private val groupMs: Long = 1000) {
    private enum class Kind { Insert, Delete, Other }

    private companion object { const val SELECTION_GRACE_MS = 50L }

    var current: EditState = initial
        private set
    private val past = ArrayDeque<EditState>()
    private val future = ArrayDeque<EditState>()
    private var lastKind = Kind.Other
    private var lastAt = 0L

    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    fun onChange(new: EditState, nowMs: Long, newStep: Boolean = false) {
        val cur = current
        if (new.text == cur.text) {
            // Platform editors report the caret a moment after the text; only a later move ends a typing group.
            if ((new.selStart != cur.selStart || new.selEnd != cur.selEnd) && nowMs - lastAt > SELECTION_GRACE_MS) lastKind = Kind.Other
            current = new
            return
        }
        var p = 0
        val max = minOf(cur.text.length, new.text.length)
        while (p < max && cur.text[p] == new.text[p]) p++
        var s = 0
        while (s < max - p && cur.text[cur.text.length - 1 - s] == new.text[new.text.length - 1 - s]) s++
        val removed = cur.text.length - p - s
        val added = new.text.length - p - s
        val kind = when {
            removed == 0 && added == 1 -> Kind.Insert
            added == 0 && removed == 1 -> Kind.Delete
            else -> Kind.Other
        }
        val group = !newStep && kind != Kind.Other && kind == lastKind && nowMs - lastAt <= groupMs &&
            !(kind == Kind.Insert && new.text[p] == '\n')
        if (!group) {
            past.addLast(cur)
            if (past.size > maxSteps) past.removeFirst()
        }
        future.clear()
        current = new
        lastKind = if (newStep) Kind.Other else kind
        lastAt = nowMs
    }

    fun undo(): EditState? {
        val prev = past.removeLastOrNull() ?: return null
        future.addFirst(current)
        current = prev
        lastKind = Kind.Other
        return prev
    }

    fun redo(): EditState? {
        val next = future.removeFirstOrNull() ?: return null
        past.addLast(current)
        current = next
        lastKind = Kind.Other
        return next
    }

    fun reset(state: EditState) {
        past.clear(); future.clear(); current = state; lastKind = Kind.Other
    }
}
