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
