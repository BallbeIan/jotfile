package app.jotfile.notes.storage

import app.jotfile.core.storage.NoteStorage
import app.jotfile.core.storage.NotUtf8Exception
import app.jotfile.core.storage.StoredEntry
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Notes as real files under [root] (app-private storage by default). */
class FileNoteStorage(private val root: File) : NoteStorage {
    init { root.mkdirs() }

    private fun file(path: String): File {
        if (path.isEmpty()) return root
        val parts = path.split('/')
        require(parts.none { it.isEmpty() || it == "." || it == ".." }) { "Invalid note path: $path" }
        return File(root, parts.joinToString(File.separator))
    }

    override fun list(dir: String): List<StoredEntry> =
        file(dir).listFiles()
            ?.filter { !it.name.startsWith(".") }
            ?.map { StoredEntry(it.name, it.isDirectory, it.lastModified(), if (it.isFile) it.length() else 0L) }
            ?: emptyList()

    override fun read(path: String): String? {
        val f = file(path)
        if (!f.isFile) return null
        val bytes = f.readBytes()
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            throw NotUtf8Exception(path)
        }
    }

    override fun write(path: String, text: String) {
        val f = file(path)
        f.parentFile?.mkdirs()
        atomicWrite(f, text)
    }

    override fun createExclusive(path: String, text: String): Boolean {
        val f = file(path)
        f.parentFile?.mkdirs()
        if (!f.createNewFile()) return false   // atomic: only one caller can create it
        try {
            atomicWrite(f, text)
        } catch (e: Exception) {
            f.delete()
            throw e
        }
        return true
    }

    override fun rename(from: String, to: String): Boolean {
        val src = file(from)
        val dst = file(to)
        if (!src.exists() || dst.exists()) return false
        dst.parentFile?.mkdirs()
        return try { Files.move(src.toPath(), dst.toPath()); true } catch (e: FileAlreadyExistsException) { false }
    }

    override fun delete(path: String) = file(path).delete()
    override fun exists(path: String) = file(path).exists()
    override fun lastModified(path: String): Long? = file(path).takeIf { it.exists() }?.lastModified()
    override fun createFolder(path: String) = file(path).mkdirs()

    /** Writes to a temporary file, flushes it to disk, then renames it over the target: never a half-written note. */
    private fun atomicWrite(target: File, text: String) {
        val tmp = File(target.parentFile, ".${target.name}.tmp")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } finally {
            tmp.delete()   // only still there if something failed
        }
    }
}
