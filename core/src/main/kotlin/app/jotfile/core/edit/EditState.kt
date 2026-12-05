package app.jotfile.core.edit

/** Text plus selection (offsets into the text; start == end is a cursor). */
data class EditState(val text: String, val selStart: Int, val selEnd: Int) {
    val lo get() = minOf(selStart, selEnd)
    val hi get() = maxOf(selStart, selEnd)
}
