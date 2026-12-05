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

    private var all: List<NoteSummary> = emptyList()
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val runSearch = Runnable { search() }

    val searching get() = query.isNotBlank()

    /** Rescans the files into the index and redraws. Call on start, when returning to the app, and after changes. */
    fun refresh() = background {
        index.sync(repo)
        val summaries = index.all()
        val dirs = repo.listFolders()
        main.post {
            all = summaries
            folders = dirs
            if (folder.isNotEmpty() && folder !in dirs) folder = ""
            loaded = true
            recompute()
            if (searching) search()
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
        background {
            val hits = index.search(match)
            main.post {
                if (asked != query) return@post   // typed on since
                val byPath = all.associateBy { it.path }
                results = hits.mapNotNull { h -> byPath[h.path]?.let { SearchResult(it, h.snippet) } }
            }
        }
    }

    // ---- changes ----

    fun createFolder(name: String) = change { repo.createFolder(folder, name) }.also { }

    fun renameFolder(name: String) {
        val current = folder
        background {
            try {
                val renamed = repo.renameFolder(current, name)
                main.post { if (renamed != null && folder == current) folder = renamed }
            } catch (e: Exception) { post("Couldn't rename the folder: ${e.message}") }
            refresh()
        }
    }

    fun deleteFolder() {
        val current = folder
        background {
            if (repo.deleteFolderIfEmpty(current)) main.post { up() } else post("Only an empty folder can be deleted. Move or delete its notes first.")
            refresh()
        }
    }

    fun togglePin(n: NoteSummary) = change { repo.setPinned(n.path, !n.pinned) }
    fun moveToTrash(n: NoteSummary) = change { repo.trash(n.path); post("“${n.title}” moved to the trash") }
    fun move(n: NoteSummary, toFolder: String) = change { repo.moveNote(n.path, toFolder) }

    fun loadTrash() = background { val t = repo.listTrash(); main.post { trash = t } }
    fun restore(n: NoteFile) = change { repo.restore(n.path); post("Restored") }.also { loadTrash() }
    fun deleteForever(n: NoteFile) = change { repo.deleteForever(n.path) }.also { loadTrash() }
    fun emptyTrash() = change { repo.emptyTrash() }.also { loadTrash() }

    fun consumeMessage() { message = null }

    private fun post(text: String) { main.post { message = text } }

    /** Runs a change on the worker, reports a failure, then refreshes. */
    private fun change(action: () -> Unit) = background {
        try { action() } catch (e: Exception) { post("That didn't work: ${e.message}") }
        refresh()
    }

    private fun background(task: () -> Unit) { worker.execute { try { task() } catch (e: Exception) { post("Something went wrong: ${e.message}") } } }

    private companion object { const val SORT = "sort_order" }
}
