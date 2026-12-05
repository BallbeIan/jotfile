package app.jotfile.core.edit

/** Writing and reading the address part of a link to another note. Only the characters that break Markdown are escaped. */
object NoteLinks {
    fun encode(path: String): String = buildString {
        for (c in path) when (c) {
            ' ' -> append("%20"); '(' -> append("%28"); ')' -> append("%29"); '%' -> append("%25"); else -> append(c)
        }
    }

    fun decode(address: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < address.length) {
            val code = if (address[i] == '%' && i + 3 <= address.length) address.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (code != null) { out.append(code.toChar()); i += 3 } else { out.append(address[i]); i++ }
        }
        return out.toString()
    }

    fun isWebAddress(address: String) = address.startsWith("http://") || address.startsWith("https://") || address.startsWith("mailto:")
}
