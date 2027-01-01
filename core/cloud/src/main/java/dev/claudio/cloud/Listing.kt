package dev.claudio.cloud

/** What a thing is: something the user made ([Data]), or how an app looks and behaves ([Look]). */
enum class Kind { Data, Look }

/** One saved content: the file [id], and what it has to read back as. [goneAt] is when a newer one took its place. */
data class Version(val id: String, val size: Long, val sum: String, val modified: Long, val savedAt: Long, val goneAt: Long = 0)

/** A thing by its name. [old] are the versions before, newest last. [deletedAt]: no longer in the app since then, 0 if it is. */
data class Entry(val name: String, val kind: Kind, val now: Version, val old: List<Version> = emptyList(), val deletedAt: Long = 0)

/** Everything an app has in the backup. Only [writer], one install of the app, may change it; [serial] goes up by one each time. */
data class Listing(val app: String, val writer: String, val serial: Long, val entries: Map<String, Entry> = emptyMap()) {
    val ids: Set<String> get() = entries.values.flatMapTo(HashSet()) { e -> e.old.map { it.id } + e.now.id }

    /** A line each, tab separated; an unknown line or a field too many is skipped, so a newer version may add some. */
    fun encode(): ByteArray = buildString {
        append("claudio backup 1\t${esc(app)}\t$writer\t$serial\n")
        for (e in entries.values) {
            append("thing\t${esc(e.name)}\t${e.kind}\t${e.deletedAt}\n")
            for (v in e.old + e.now) append("version\t${v.id}\t${v.size}\t${v.sum}\t${v.modified}\t${v.savedAt}\t${v.goneAt}\n")
        }
        append("end\n")
    }.encodeToByteArray()

    companion object {
        fun decode(bytes: ByteArray): Listing = try { parse(bytes.decodeToString().split('\n').map { it.split('\t') }) } catch (e: RuntimeException) { throw Damaged("the list") }

        private fun parse(lines: List<List<String>>): Listing {
            val head = lines[0]
            check(head[0] == "claudio backup 1") { "from a newer version" }
            check(lines.any { it[0] == "end" })
            val entries = LinkedHashMap<String, Entry>()
            var thing: List<String>? = null
            val versions = ArrayList<Version>()
            fun close() {
                val t = thing ?: return
                val name = unesc(t[1])
                entries[name] = Entry(name, if (t[2] == Kind.Look.name) Kind.Look else Kind.Data, versions.last(), versions.dropLast(1), t[3].toLong())
                versions.clear()
            }
            for (f in lines.drop(1)) when (f[0]) {
                "thing" -> { close(); thing = f }
                "version" -> versions += Version(f[1], f[2].toLong(), f[3], f[4].toLong(), f[5].toLong(), f[6].toLong())
            }
            close()
            return Listing(unesc(head[1]), head[2], head[3].toLong(), entries)
        }

        private fun esc(s: String) = s.replace("%", "%25").replace("\t", "%09").replace("\n", "%0A")
        private fun unesc(s: String) = s.replace("%0A", "\n").replace("%09", "\t").replace("%25", "%")
    }
}

/** How long what was replaced or deleted stays in the cloud. */
internal const val KEPT = 30 * 86_400_000L
internal const val DAY = 86_400_000L

/** [e] with [new] in place of the version it had. Of the versions replaced in one day only the first stays: how things were that morning. */
internal fun replaced(e: Entry, new: Version, now: Long): Entry {
    val before = e.now.copy(goneAt = now)
    val old = if (e.old.any { it.goneAt / DAY == now / DAY }) e.old else e.old + before
    return e.copy(now = new, old = old, deletedAt = 0)
}

/** Without what has been out of date, or deleted, for longer than [KEPT]. */
internal fun Listing.pruned(now: Long): Listing = copy(entries = entries
    .filterValues { it.deletedAt == 0L || now - it.deletedAt < KEPT }
    .mapValues { (_, e) -> e.copy(old = e.old.filter { now - it.goneAt < KEPT }) })
