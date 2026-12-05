package app.jotfile.core.note

import app.jotfile.core.storage.NoteStorage
import app.jotfile.core.storage.NotUtf8Exception

/** Copying notes between storages, for when the user moves to another notes folder. */
object NoteTransfer {
    /**
     * Copies every note and folder from [from] into [to]. Never overwrites: a note already there with the same text
     * is skipped, one with different text arrives under a numbered name. Returns how many notes were copied.
     */
    fun copyAll(from: NoteStorage, to: NoteStorage, progress: (Int) -> Unit = {}): Int {
        var copied = 0
        fun walk(dir: String) {
            for (e in from.list(dir)) {
                val p = if (dir.isEmpty()) e.name else "$dir/${e.name}"
                if (e.isDirectory) {
                    if (e.name.equals("attachments", ignoreCase = true)) continue
                    to.createFolder(p)
                    walk(p)
                } else if (FileNames.isNoteFile(e.name)) {
                    val text = try { from.read(p) } catch (ex: NotUtf8Exception) { null } ?: continue
                    val existing = try { to.read(p) } catch (ex: NotUtf8Exception) { "\u0000" }
                    if (existing == text) continue
                    if (existing == null && to.createExclusive(p, text)) { copied++; progress(copied); continue }
                    var tries = 0
                    while (true) {
                        check(++tries < 100) { "No free name for $p" }
                        val name = FileNames.uniqueName(FileNames.baseOf(e.name), to.list(dir).map { it.name })
                        if (to.createExclusive(if (dir.isEmpty()) name else "$dir/$name", text)) break
                    }
                    copied++
                    progress(copied)
                }
            }
        }
        walk("")
        return copied
    }
}
