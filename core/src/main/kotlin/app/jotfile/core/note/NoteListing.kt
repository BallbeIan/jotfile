package app.jotfile.core.note

import app.jotfile.core.util.IsoTime

/** What the note list needs to know about a note, without its full text. */
data class NoteSummary(
    val path: String,
    val title: String,
    val preview: String,
    val tags: List<String>,
    val pinned: Boolean,
    val createdMillis: Long,
    val modifiedMillis: Long,
) {
    val name: String get() = path.substringAfterLast('/')
    val folder: String get() = path.substringBeforeLast('/', "")
    val conflictOf: String? get() = SyncConflicts.parse(name)?.originalName
}

object NoteSummaries {
    fun of(path: String, parsed: ParsedNote, modifiedMillis: Long): NoteSummary {
        val (title, preview) = NoteFormat.titleAndPreview(parsed.body)
        val fm = parsed.frontMatter
        return NoteSummary(
            path = path,
            title = title.ifEmpty { FileNames.baseOf(path.substringAfterLast('/')) },
            preview = preview,
            tags = fm?.tags ?: emptyList(),
            pinned = fm?.pinned ?: false,
            createdMillis = fm?.created?.let { IsoTime.parse(it) } ?: modifiedMillis,
            modifiedMillis = modifiedMillis,
        )
    }
}

object SearchQuery {
    /** An FTS MATCH expression: every typed word must match the start of a word in the note. Null if nothing to search. */
    fun toMatch(input: String): String? {
        val words = input.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.take(8)
        return if (words.isEmpty()) null else words.joinToString(" ") { "$it*" }
    }
}

enum class SortOrder { Modified, Created, Title }

data class FolderRow(val path: String, val name: String, val noteCount: Int)
data class TagCount(val tag: String, val count: Int)
data class Listing(val folders: List<FolderRow>, val pinned: List<NoteSummary>, val notes: List<NoteSummary>)

object NoteListing {
    /**
     * The home screen for [folder]: its sub-folders, then pinned notes, then the rest. With a [tag] chosen the folder
     * structure is set aside and every note with that tag is listed, wherever it lives.
     */
    fun build(all: List<NoteSummary>, folders: List<String>, folder: String, sort: SortOrder, tag: String? = null): Listing {
        val shown = if (tag != null) all.filter { n -> n.tags.any { it.equals(tag, ignoreCase = true) } } else all.filter { it.folder == folder }
        val rows = if (tag != null) emptyList() else folders
            .filter { it.substringBeforeLast('/', "") == folder }
            .map { f -> FolderRow(f, f.substringAfterLast('/'), all.count { it.path.startsWith("$f/") }) }
            .sortedBy { it.name.lowercase() }
        val sorted = sorted(shown, sort)
        return Listing(rows, sorted.filter { it.pinned }, sorted.filter { !it.pinned })
    }

    fun sorted(notes: List<NoteSummary>, sort: SortOrder): List<NoteSummary> = when (sort) {
        SortOrder.Modified -> notes.sortedByDescending { it.modifiedMillis }
        SortOrder.Created -> notes.sortedByDescending { it.createdMillis }
        SortOrder.Title -> notes.sortedWith(compareBy({ it.title.lowercase() }, { it.path }))
    }

    /** Every tag in use with how many notes carry it, most used first. */
    fun tags(all: List<NoteSummary>): List<TagCount> =
        all.flatMap { n -> n.tags.map { it.lowercase() to it } }
            .groupBy({ it.first }, { it.second })
            .map { (_, names) -> TagCount(names.first(), names.size) }
            .sortedWith(compareByDescending<TagCount> { it.count }.thenBy { it.tag.lowercase() })
}
