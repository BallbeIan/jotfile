package app.jotfile.core.util

/** Source of new note ids (UUIDs). Injected so the core stays free of platform classes and tests are deterministic. */
fun interface IdGenerator { fun newId(): String }

/** Source of the current time in milliseconds since 1970-01-01T00:00:00Z. */
fun interface Clock { fun nowMillis(): Long }

/** ISO-8601 UTC formatting without java.time, so this module can move to Kotlin Multiplatform. */
object IsoTime {
    /** `2026-12-05T10:08:00Z` */
    fun format(epochMillis: Long): String {
        val (y, mo, d, h, mi, s) = fields(epochMillis)
        return "%04d-%02d-%02dT%02d:%02d:%02dZ".format(y, mo, d, h, mi, s)
    }

    /** `20261205-100800`, used in conflict copy names. */
    fun stamp(epochMillis: Long): String {
        val (y, mo, d, h, mi, s) = fields(epochMillis)
        return "%04d%02d%02d-%02d%02d%02d".format(y, mo, d, h, mi, s)
    }

    private val iso = Regex("""^(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2})(?::(\d{2}))?(?:\.\d+)?\s*(Z|[+-]\d{2}:?\d{2})?)?$""")

    /** Reads `2024-01-02`, `2024-01-02 03:04`, `2024-01-02T03:04:05Z`, `...+01:00`. No zone means UTC. Null if unreadable. */
    fun parse(text: String): Long? {
        val m = iso.matchEntire(text.trim()) ?: return null
        val g = m.groupValues
        val y = g[1].toLong(); val mo = g[2].toLong(); val d = g[3].toLong()
        val h = g[4].ifEmpty { "0" }.toLong(); val mi = g[5].ifEmpty { "0" }.toLong(); val sec = g[6].ifEmpty { "0" }.toLong()
        if (mo !in 1..12 || d !in 1..31 || h > 23 || mi > 59 || sec > 59) return null
        val yy = if (mo <= 2) y - 1 else y
        val era = yy.floorDiv(400L)
        val yoe = yy - era * 400
        val doy = (153 * (mo + (if (mo > 2) -3 else 9)) + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        val days = era * 146_097 + doe - 719_468
        var ms = (((days * 24 + h) * 60 + mi) * 60 + sec) * 1000
        val zone = g[7]
        if (zone.isNotEmpty() && zone != "Z") {
            val digits = zone.drop(1).replace(":", "")
            val offset = (digits.take(2).toLong() * 60 + digits.drop(2).toLong()) * 60_000
            ms -= if (zone[0] == '-') -offset else offset
        }
        return ms
    }

    private data class Fields(val y: Long, val mo: Long, val d: Long, val h: Long, val mi: Long, val s: Long)

    private fun fields(epochMillis: Long): Fields {
        val secs = epochMillis.floorDiv(1000L)
        val days = secs.floorDiv(86_400L)
        val sod = secs.mod(86_400L)
        // Civil-from-days (Howard Hinnant's algorithm).
        val z = days + 719_468
        val era = z.floorDiv(146_097L)
        val doe = z - era * 146_097
        val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = doy - (153 * mp + 2) / 5 + 1
        val m = if (mp < 10) mp + 3 else mp - 9
        val y = yoe + era * 400 + if (m <= 2) 1 else 0
        return Fields(y, m, d, sod / 3600, sod % 3600 / 60, sod % 60)
    }
}
