package app.jotfile.notes.list

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.jotfile.core.note.Listing
import app.jotfile.core.note.NoteFile
import app.jotfile.core.note.NoteListing
import app.jotfile.core.note.NoteRepository
import app.jotfile.core.note.NoteSummary
import app.jotfile.core.note.SearchQuery
import app.jotfile.core.note.SortOrder
import app.jotfile.core.note.TagCount
import app.jotfile.notes.index.NoteIndex
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import android.os.SystemClock
import app.jotfile.core.storage.NotUtf8Exception

class SearchResult(val note: NoteSummary, val snippet: String)

/**
 * The note list screen's state. File and database work runs on one background thread; results are posted back to the
 * main thread, so the UI never waits on storage.
 */
class ListState(
    private val repo: NoteRepository,
    private val index: NoteIndex,
    private val prefs: SharedPreferences,
) {
    var folder by mutableStateOf("")
        private set
    var query by mutableStateOf("")
        private set
    var tag by mutableStateOf<String?>(null)
        private set
    var sort by mutableStateOf(runCatching { SortOrder.valueOf(prefs.getString(SORT, "") ?: "") }.getOrDefault(SortOrder.Modified))
        private set
    var listing by mutableStateOf(Listing(emptyList(), emptyList(), emptyList()))
        private set
    var tags by mutableStateOf<List<TagCount>>(emptyList())
        private set
    var results by mutableStateOf<List<SearchResult>>(emptyList())
        private set
    var folders by mutableStateOf<List<String>>(emptyList())
        private set
    var trash by mutableStateOf<List<NoteFile>>(emptyList())
        private set
    var loaded by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    /** "Indexing 340 of 1,000" while the first scan of a big folder runs, else empty. */
    var indexing by mutableStateOf("")
        private set
    /** Debug read-out of the last scan. */
    var scanInfo by mutableStateOf("")
        private set
    /** Why the notes folder can't be used, if it can't. */
    var problem by mutableStateOf<String?>(null)
        private set

    private var all: List<NoteSummary> = emptyList()
    /** Every note in the notes folder, for pickers (the note-link chooser). */
    fun allNotes(): List<NoteSummary> = all
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val runSearch = Runnable { search() }

    val searching get() = query.isNotBlank()

    private val queued = AtomicBoolean(false)

    /** Rescans the files into the index and redraws. Call on start, when returning to the app, and after changes. */
    fun refresh(problemCheck: (() -> String?)? = null) {
        if (!queued.compareAndSet(false, true)) return   // one is already waiting: it will see the latest files
        background {
            queued.set(false)
            val t0 = SystemClock.elapsedRealtime()
            val found = problemCheck?.invoke()
            if (found != null) { main.post { problem = found; loaded = true }; return@background }
            if (problemCheck != null) main.post { problem = null }
            else if (problem != null) return@background   // can't reach the folder: only a checked refresh may retry
            if (!loaded) {
                // Show what was indexed last time straight away; the scan below brings it up to date.
                val cached = index.all()
                if (cached.isNotEmpty()) main.post { if (!loaded) { all = cached; recompute() } }
            }
            val changed = index.sync(repo) { done, total -> main.post { indexing = "Indexing $done of $total notes…" } }
            val summaries = index.all()
            val dirs = repo.listFolders()
            val ms = SystemClock.elapsedRealtime() - t0
            main.post {
                all = summaries
                folders = dirs
                if (folder.isNotEmpty() && folder !in dirs) folder = ""
                loaded = true
                indexing = ""
                scanInfo = "${summaries.size} notes · scan ${ms} ms" + if (changed) " (changed)" else ""
                recompute()
                if (searching) search()
            }
        }
    }

    private fun recompute() {
        listing = NoteListing.build(all, folders, folder, sort, tag)
        tags = NoteListing.tags(all)
        if (tag != null && tags.none { it.tag.equals(tag, ignoreCase = true) }) { tag = null; recompute() }
    }

    // ---- what is shown ----

    fun openFolder(path: String) { folder = path; recompute() }
    fun up() { folder = folder.substringBeforeLast('/', ""); recompute() }

    fun changeSort(order: SortOrder) {
        sort = order
        prefs.edit().putString(SORT, order.name).apply()
        recompute()
    }

    fun toggleTag(t: String) { tag = if (tag.equals(t, ignoreCase = true)) null else t; recompute() }

    fun changeQuery(q: String) {
        query = q
        main.removeCallbacks(runSearch)
        if (q.isBlank()) { results = emptyList(); return }
        main.postDelayed(runSearch, 150)
    }

    private fun search() {
        val match = SearchQuery.toMatch(query)
        if (match == null) { results = emptyList(); return }
        val asked = query
        val scope = folder   // inside a folder, only that folder (and its sub-folders) is searched
        background {
            val hits = index.search(match).filter { scope.isEmpty() || it.path.startsWith("$scope/") }
            main.post {
                if (asked != query) return@post   // typed on since
                val byPath = all.associateBy { it.path }
                results = hits.mapNotNull { h -> byPath[h.path]?.let { SearchResult(it, h.snippet) } }
            }
        }
    }

    // ---- changes ----

    fun createFolder(name: String) = change { repo.createFolder(folder, name) }.also { }

    fun renameFolder(current: String, name: String) {
        background {
            try {
                val renamed = repo.renameFolder(current, name)
                main.post { if (renamed != null) { folderMoved(current, renamed); if (folder == current) folder = renamed } }
            } catch (e: Exception) { post("Couldn't rename the folder: ${e.message}") }
            refresh()
        }
    }

    fun deleteFolder(current: String) {
        background {
            if (repo.deleteFolderIfEmpty(current)) main.post { if (folder == current) up() } else post("Only an empty folder can be deleted. Move or delete its notes first.")
            refresh()
        }
    }

    fun togglePin(n: NoteSummary) = change { repo.setPinned(n.path, !n.pinned) }
    fun moveToTrash(n: NoteSummary) = change { repo.trash(n.path); post("“${n.title}” moved to the trash") }
    fun move(n: NoteSummary, toFolder: String) = change { repo.moveNote(n.path, toFolder); post("Moved “${n.title}” to ${toFolder.ifEmpty { "Notes" }.substringAfterLast('/')}") }
    fun moveFolder(path: String, toFolder: String) = change {
        val moved = repo.moveFolder(path, toFolder)
        if (moved != null) { main.post { folderMoved(path, moved) }; post("Moved “${path.substringAfterLast('/')}” to ${toFolder.ifEmpty { "Notes" }.substringAfterLast('/')}") }
        else post("Couldn't move that folder there")
    }

    /** Called when a folder gets a new path (rename or move), so things keyed by path can follow it. */
    var folderMoved: (from: String, to: String) -> Unit = { _, _ -> }

    fun loadTrash() = background { val t = repo.listTrash(); main.post { trash = t } }
    fun restore(n: NoteFile) = change { repo.restore(n.path); post("Restored") }.also { loadTrash() }
    fun deleteForever(n: NoteFile) = change { repo.deleteForever(n.path) }.also { loadTrash() }
    fun emptyTrash() = change { repo.emptyTrash() }.also { loadTrash() }

    /** Debug: writes [count] notes into a folder "Stress test", for trying a big collection. */
    fun createTestNotes(count: Int) = background {
        val st = repo.storage
        st.createFolder("Stress test")
        val t0 = SystemClock.elapsedRealtime()
        val words = listOf("alpha", "bravo", "charlie", "delta", "echo", "foxtrot", "golf", "hotel", "india", "juliet", "kilo", "lima")
        for (i in 1..count) {
            val body = StringBuilder("# Test note ").append(i).append("\n\n")
            for (w in 0 until 80) body.append(words[(i * 7 + w * 3) % words.size]).append(if (w % 12 == 11) "\n" else " ")
            if (i % 100 == 0) body.append("\nneedle").append(i).append("\n")
            st.createExclusive("Stress test/Test note %04d.md".format(i), body.toString())
            if (i % 50 == 0) main.post { indexing = "Writing test notes $i of $count…" }
        }
        main.post { message = "Wrote $count notes in ${SystemClock.elapsedRealtime() - t0} ms. Search for needle500 to find one." }
        main.post { indexing = "" }
        refresh()
    }

    fun deleteTestNotes() = background {
        val st = repo.storage
        main.post { indexing = "Deleting the test notes…" }
        // A chosen folder deletes a whole folder in one go; private storage needs its files removed first.
        st.delete("Stress test")
        val left = st.list("Stress test")
        for ((i, e) in left.withIndex()) {
            st.delete("Stress test/${e.name}")
            if (i % 50 == 0) main.post { indexing = "Deleting the test notes… ${i} of ${left.size}" }
        }
        if (left.isNotEmpty()) st.delete("Stress test")
        main.post { indexing = ""; message = "Test notes deleted" }
        refresh()
    }

    fun consumeMessage() { message = null }

    /** Shows a message to the user (a toast). */
    fun report(text: String) = post(text)

    private fun post(text: String) { main.post { message = text } }

    /** Runs a change on the worker, reports a failure, then refreshes. */
    private fun change(action: () -> Unit) = background {
        try { action() } catch (e: Exception) { post("That didn't work: ${e.message}") }
        refresh()
    }

    private fun background(task: () -> Unit) { worker.execute { try { task() } catch (e: Exception) { post("Something went wrong: ${e.message}") } } }

    private companion object { const val SORT = "sort_order" }
}
