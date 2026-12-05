package app.jotfile.notes.index

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.jotfile.core.note.NoteFormat
import app.jotfile.core.note.NoteRepository
import app.jotfile.core.note.NoteSummaries
import app.jotfile.core.note.NoteSummary
import app.jotfile.core.storage.NotUtf8Exception

data class SearchHit(val path: String, val snippet: String)

/**
 * A search index over the notes: one row per note plus a full-text table. It only caches what is in the files, so it
 * can be deleted at any time and is rebuilt by [sync]. Nothing here is the source of truth.
 */
class NoteIndex(context: Context, name: String) : SQLiteOpenHelper(context, name, null, VERSION) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE notes(path TEXT PRIMARY KEY, mtime INTEGER NOT NULL, size INTEGER NOT NULL, title TEXT NOT NULL, " +
                "preview TEXT NOT NULL, tags TEXT NOT NULL, pinned INTEGER NOT NULL, created INTEGER NOT NULL)",
        )
        db.execSQL("CREATE VIRTUAL TABLE notes_fts USING fts4(title, body, tokenize=unicode61)")
    }

    // A cache: on any schema change just start over.
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS notes")
        db.execSQL("DROP TABLE IF EXISTS notes_fts")
        onCreate(db)
    }

    /** Brings the index in line with the files: re-reads only notes that are new or whose time or size changed. */
    fun sync(repo: NoteRepository, progress: (done: Int, total: Int) -> Unit = { _, _ -> }): Boolean {
        val files = repo.listNotes()
        val known = snapshot()
        val present = files.mapTo(HashSet()) { it.path }
        val stale = known.keys.filter { it !in present }
        val changed = files.filter { known[it.path] != (it.modifiedMillis to it.size) }
        if (stale.isEmpty() && changed.isEmpty()) return false
        batch {
            stale.forEach { remove(it) }
            for ((n, f) in changed.withIndex()) {
                if (n % 20 == 0) progress(n, changed.size)
                try {
                    val raw = repo.storage.read(f.path) ?: continue
                    val parsed = NoteFormat.parse(raw)
                    upsert(NoteSummaries.of(f.path, parsed, f.modifiedMillis), f.size, parsed.body)
                } catch (e: NotUtf8Exception) {
                    remove(f.path)   // not a text note: leave it out of the list
                } catch (e: Exception) {
                    // unreadable right now (for example being written by a sync tool): picked up on the next sync
                }
            }
        }
        return true
    }

    private fun snapshot(): Map<String, Pair<Long, Long>> {
        val out = HashMap<String, Pair<Long, Long>>()
        readableDatabase.rawQuery("SELECT path, mtime, size FROM notes", null).use { c ->
            while (c.moveToNext()) out[c.getString(0)] = c.getLong(1) to c.getLong(2)
        }
        return out
    }

    fun all(): List<NoteSummary> {
        val out = ArrayList<NoteSummary>()
        readableDatabase.rawQuery("SELECT path, mtime, title, preview, tags, pinned, created FROM notes", null).use { c ->
            while (c.moveToNext()) {
                out += NoteSummary(
                    path = c.getString(0), modifiedMillis = c.getLong(1), title = c.getString(2), preview = c.getString(3),
                    tags = c.getString(4).split('\n').filter { it.isNotEmpty() }, pinned = c.getInt(5) != 0, createdMillis = c.getLong(6),
                )
            }
        }
        return out
    }

    /** Notes matching an FTS [match] expression, with a snippet whose matches are wrapped in U+E000 ... U+E001. */
    fun search(match: String, limit: Int = 100): List<SearchHit> {
        val out = ArrayList<SearchHit>()
        readableDatabase.rawQuery(
            "SELECT n.path, snippet(notes_fts, '', '', '…', -1, 14) FROM notes_fts " +
                "JOIN notes n ON n.rowid = notes_fts.docid WHERE notes_fts MATCH ? ORDER BY n.pinned DESC, n.mtime DESC LIMIT ?",
            arrayOf(match, limit.toString()),
        ).use { c -> while (c.moveToNext()) out += SearchHit(c.getString(0), c.getString(1) ?: "") }
        return out
    }

    private fun upsert(s: NoteSummary, size: Long, body: String) {
        val db = writableDatabase
        val cv = ContentValues().apply {
            put("path", s.path); put("mtime", s.modifiedMillis); put("size", size); put("title", s.title)
            put("preview", s.preview); put("tags", s.tags.joinToString("\n")); put("pinned", if (s.pinned) 1 else 0)
            put("created", s.createdMillis)
        }
        val existing = db.rawQuery("SELECT rowid FROM notes WHERE path = ?", arrayOf(s.path)).use { if (it.moveToFirst()) it.getLong(0) else -1L }
        val id = if (existing >= 0) {
            db.update("notes", cv, "path = ?", arrayOf(s.path))
            db.delete("notes_fts", "docid = ?", arrayOf(existing.toString()))
            existing
        } else db.insert("notes", null, cv)
        db.insert("notes_fts", null, ContentValues().apply { put("docid", id); put("title", s.title); put("body", body) })
    }

    private fun remove(path: String) {
        val db = writableDatabase
        val id = db.rawQuery("SELECT rowid FROM notes WHERE path = ?", arrayOf(path)).use { if (it.moveToFirst()) it.getLong(0) else -1L }
        if (id < 0) return
        db.delete("notes_fts", "docid = ?", arrayOf(id.toString()))
        db.delete("notes", "path = ?", arrayOf(path))
    }

    private fun batch(block: () -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try { block(); db.setTransactionSuccessful() } finally { db.endTransaction() }
    }

    private companion object { const val VERSION = 1 }
}
