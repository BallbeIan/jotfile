package app.jotfile.core.note

import app.jotfile.core.storage.NoteStorage
import app.jotfile.core.storage.NotUtf8Exception
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** What a restore did. Nothing in the notes folder is ever overwritten or deleted by a restore. */
data class RestoreResult(
    /** Notes added as new files. */
    val added: Int,
    /** Notes already there with the same text. */
    val alreadyThere: Int,
    /** Notes whose name was taken by a different note, so they were added under a numbered name. */
    val renamed: Int,
    /** Entries that were not notes Jotfile can use (not Markdown, not UTF-8, unsafe path, too big). */
    val ignored: Int,
)

/**
 * A backup is an ordinary zip of the notes as plain `.md` files in their folders, so it can be opened and used without
 * Jotfile. Restoring only ever adds.
 */
object NoteBackup {
    private const val MAX_ENTRY_BYTES = 8 * 1024 * 1024
    private const val MAX_ENTRIES = 200_000

    /** Writes every note in [storage] to [out] (the stream is finished but not closed). Returns how many notes. */
    fun write(storage: NoteStorage, out: OutputStream, progress: (Int) -> Unit = {}): Int {
        val zip = ZipOutputStream(out)
        var count = 0
        fun walk(dir: String) {
            for (e in storage.list(dir)) {
                val p = if (dir.isEmpty()) e.name else "$dir/${e.name}"
                if (e.isDirectory) {
                    if (!e.name.equals("attachments", ignoreCase = true)) walk(p)
                } else if (FileNames.isNoteFile(e.name)) {
                    val text = try { storage.read(p) } catch (ex: NotUtf8Exception) { null } ?: continue
                    val entry = ZipEntry(p)
                    if (e.lastModified > 0) entry.time = e.lastModified
                    zip.putNextEntry(entry)
                    zip.write(text.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                    count++
                    if (count % 25 == 0) progress(count)
                }
            }
        }
        walk("")
        zip.finish()
        out.flush()
        return count
    }

    fun restore(storage: NoteStorage, input: InputStream, progress: (Int) -> Unit = {}): RestoreResult {
        val zip = ZipInputStream(input)
        var added = 0; var same = 0; var renamed = 0; var ignored = 0; var seen = 0
        while (true) {
            val entry = zip.nextEntry ?: break
            if (entry.isDirectory) continue
            if (++seen > MAX_ENTRIES) { ignored++; continue }
            val path = safePath(entry.name)
            val text = if (path == null) null else readText(zip)
            if (path == null || text == null) { ignored++; continue }
            val dir = path.substringBeforeLast('/', "")
            val existing = try { storage.read(path) } catch (e: NotUtf8Exception) { "\u0000" }
            when {
                existing == text -> same++
                existing == null && storage.createExclusive(path, text) -> added++
                else -> {
                    var tries = 0
                    while (true) {
                        check(++tries < 100) { "No free name for $path" }
                        val name = FileNames.uniqueName(FileNames.baseOf(path.substringAfterLast('/')), storage.list(dir).map { it.name })
                        if (storage.createExclusive(if (dir.isEmpty()) name else "$dir/$name", text)) break
                    }
                    renamed++
                }
            }
            progress(added + same + renamed)
        }
        return RestoreResult(added, same, renamed, ignored)
    }

    /** A zip entry name as a safe relative note path, or null if it is not one (traversal, hidden, not Markdown). */
    internal fun safePath(raw: String): String? {
        val name = raw.replace('\\', '/')
        val parts = name.split('/')
        if (name.startsWith("/") || parts.any { it.isEmpty() || it == "." || it == ".." || it.startsWith(".") || it.contains(':') }) return null
        if (parts.first().equals("attachments", ignoreCase = true)) return null
        return if (FileNames.isNoteFile(parts.last())) parts.joinToString("/") else null
    }

    private fun readText(zip: ZipInputStream): String? {
        val buf = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        while (true) {
            val n = zip.read(chunk)
            if (n < 0) break
            buf.write(chunk, 0, n)
            if (buf.size() > MAX_ENTRY_BYTES) return null
        }
        return try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(buf.toByteArray())).toString()
        } catch (e: CharacterCodingException) { null }
    }
}
