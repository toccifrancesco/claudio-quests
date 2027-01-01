package dev.claudio.cloud

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest

/** Something an app wants kept. With [modified] 0 the content is always compared; otherwise only when size or date changed. */
class Item(val name: String, val kind: Kind, val size: Long, val modified: Long, val open: () -> InputStream) {
    constructor(name: String, kind: Kind, bytes: ByteArray) : this(name, kind, bytes.size.toLong(), 0, { ByteArrayInputStream(bytes) })
}

sealed interface Outcome {
    /** [sent] things went up; none if there was nothing new. [failed] couldn't be read, and stay as they were in the backup. */
    data class Done(val sent: Int, val failed: List<String> = emptyList()) : Outcome
    /**
     * The backup there wasn't written by this install: another phone, or this app before it was installed again. Nothing was touched.
     * It takes a restore ([Backup.restore]) or the user's word ([Backup.takeOver]) to go on.
     */
    data class Another(val listing: Listing) : Outcome
}

/**
 * One app's backup. What is new goes up first, each thing under a new random name; then the list that names them; only then is what
 * nobody names any more deleted. Stopped at any point, the backup is the one before or the new one, never half.
 *
 * [dir] is the app's own, and must not survive an uninstall: it holds who we are and the last list. Not for more than one thread.
 */
class Backup(private val app: String, key: ByteArray, private val remote: Remote, private val dir: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val crypt = Crypt(key)
    private val listPath = "${crypt.folder}/list"
    private val cache = File(dir, "list")
    private val revFile = File(dir, "rev")
    private val me: String by lazy {
        val f = File(dir, "me")
        runCatching { f.readText() }.getOrNull()?.takeIf { it.length == 32 } ?: newId().also { write(f, it.encodeToByteArray()) }
    }

    private class Known(val listing: Listing, val rev: String)

    /** Looks at what is really there once an hour, or now if the user wants to be [sure]. */
    fun run(items: List<Item>, sure: Boolean = false): Outcome {
        val names = items.map { it.name }
        require(names.toSet().size == names.size) { "two things with the same name" }
        var known = local() ?: fetch()?.also(::remember)
        // Nothing there and nothing to say: no need for an empty backup.
        if (known == null && items.isEmpty()) return Outcome.Done(0)
        if (known != null && known.listing.writer != me) return Outcome.Another(known.listing).also { forget() }
        val sent = HashMap<String, Version>()
        val lost = if (known != null) check(known.listing, sure) else emptySet()
        repeat(TRIES) {
            val done = attempt(items, known, sent, lost)
            if (done != null) return done
            // The list there isn't the one we knew. Ours, if the answer to our last write got lost; otherwise someone else's.
            known = fetch()
            val l = known?.listing
            if (l != null && l.writer != me) { forget(); return Outcome.Another(l) }
            known?.let(::remember)
        }
        throw IOException("the backup keeps changing")
    }

    /** Null if the list in the cloud wasn't the [known] one. [sent] keeps what already went up, for the next try. */
    private fun attempt(items: List<Item>, known: Known?, sent: HashMap<String, Version>, lost: Set<String>): Outcome? {
        val now = clock()
        val before = known?.listing ?: Listing(app, me, 0)
        val entries = LinkedHashMap(before.entries)
        val failed = ArrayList<String>()
        var count = 0
        for (item in items) {
            val e = entries[item.name]
            val there = e != null && e.now.id !in lost
            if (there && e!!.deletedAt == 0L && item.modified != 0L && item.modified == e.now.modified && item.size == e.now.size) continue
            val sum = try { item.open().use(::sumOf) } catch (_: IOException) { failed += item.name; continue }
            if (there && sum == e!!.now.sum) {
                val same = e.copy(kind = item.kind, deletedAt = 0, now = e.now.copy(modified = item.modified))
                if (same != e) entries[item.name] = same
                continue
            }
            val v = sent[item.name]?.takeIf { it.sum == sum } ?: try { send(item, sum, now) } catch (_: Unreadable) { failed += item.name; continue }
            sent[item.name] = v
            entries[item.name] = when {
                e == null -> Entry(item.name, item.kind, v)
                there -> replaced(e, v, now).copy(kind = item.kind)
                else -> e.copy(kind = item.kind, now = v, deletedAt = 0)
            }
            count++
        }
        val here = items.mapTo(HashSet()) { it.name }
        for ((name, e) in entries) if (name !in here && e.deletedAt == 0L) entries[name] = e.copy(deletedAt = now)
        val next = before.copy(entries = entries).pruned(now)
        if (known != null && next == before) return Outcome.Done(0, failed)
        if (!store(next.copy(serial = before.serial + 1), known?.rev)) return null
        tidy(next.ids, before.ids)
        return Outcome.Done(count, failed)
    }

    private class Unreadable : IOException()

    private fun send(item: Item, sum: String, now: Long): Version {
        val id = newId()
        remote.put("${crypt.folder}/$id", crypt.sealedSize(item.size), null) { out ->
            val digest = MessageDigest.getInstance("SHA-256")
            var n = 0L
            val sealed = crypt.encrypt(id, NotClosing(out))
            val to = DigestOutputStream(sealed, digest)
            val input = try { item.open() } catch (_: IOException) { throw Unreadable() }
            input.use {
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val r = try { it.read(buf) } catch (_: IOException) { throw Unreadable() }
                    if (r < 0) break
                    n += r
                    if (n > item.size) throw Unreadable()
                    to.write(buf, 0, r)
                }
            }
            // It changed while it was read: not a content anyone ever had.
            if (n != item.size || digest.digest().hex() != sum) throw Unreadable()
            sealed.close()
        }
        return Version(id, item.size, sum, item.modified, now)
    }

    /** False if the list there isn't [rev]. */
    private fun store(l: Listing, rev: String?): Boolean {
        val sealed = crypt.sealList(l.encode())
        val f = try { remote.put(listPath, sealed, rev) } catch (_: Changed) { return false }
        remember(l, sealed, f.rev)
        return true
    }

    /** Deletes what the list no longer names. Not worth failing for: [check] finds what stays behind. */
    private fun tidy(ids: Set<String>, before: Set<String>) {
        runCatching { (before - ids).forEach { remote.delete("${crypt.folder}/$it") } }
    }

    /**
     * Once a day, that the files are really there: someone may have cleaned up by hand. Gives the ones that are missing or cut short,
     * to be sent again, and deletes what interrupted runs left behind. Only for a list of ours.
     */
    private fun check(l: Listing, sure: Boolean): Set<String> {
        val last = File(dir, "checked")
        if (!sure && clock() - (runCatching { last.readText().toLong() }.getOrNull() ?: 0) in 0 until HOUR) return emptySet()
        val files = remote.list(crypt.folder)
        val now = files.maxOfOrNull { it.at } ?: 0
        val ids = l.ids
        // The list we know may be behind the one there, if an answer got lost: delete nothing unless they are the same.
        if (files.any { it.path == listPath && it.rev == revFile.readText() }) {
            files.filter { it.path != listPath && it.path.substringAfterLast('/') !in ids && now - it.at > DAY }.forEach { f -> runCatching { remote.delete(f.path) } }
        }
        val sizes = files.associate { it.path.substringAfterLast('/') to it.size }
        val lost = l.entries.values.map { it.now }.filter { sizes[it.id] != crypt.sealedSize(it.size) }.mapTo(HashSet()) { it.id }
        // With something missing, looked at again next time: the hour starts once all is well.
        if (lost.isEmpty()) write(last, clock().toString().encodeToByteArray())
        return lost
    }

    // ------------------------------------------------------------ back

    /** What the cloud has now, whoever wrote it. Null if nothing. */
    fun look(): Listing? = fetch()?.listing

    /** The content of one version, checked while it is written: when this returns, [out] has got exactly what was saved. */
    fun read(v: Version, out: OutputStream) {
        val (_, input) = remote.get("${crypt.folder}/${v.id}") ?: throw Damaged("a file")
        val digest = MessageDigest.getInstance("SHA-256")
        var n = 0L
        val to = DigestOutputStream(out, digest)
        // Tink's errors look the same for a changed file and for a line that fell: the line's own are noted as they pass.
        val raw = Noting(input)
        raw.use {
            try { crypt.decrypt(v.id, raw).use { n = it.copyTo(to) } } catch (_: IOException) { throw raw.error ?: Damaged("a file") }
        }
        if (n != v.size || digest.digest().hex() != v.sum) throw Damaged("a file")
    }

    /**
     * Brings back what is in the backup now (not what was deleted): everything is downloaded into [temp] and checked first, and only then
     * handed to [apply], which puts it in place. After that this install carries the backup on. Null if there is no backup.
     */
    fun restore(temp: File, apply: (Map<String, File>) -> Unit): Listing? {
        val known = fetch() ?: return null
        val made = ArrayList<File>()
        try {
            if (!temp.isDirectory && !temp.mkdirs()) throw IOException("no room for the files")
            val files = LinkedHashMap<String, File>()
            for (e in known.listing.entries.values) if (e.deletedAt == 0L) {
                val f = File(temp, e.now.id)
                made += f
                f.outputStream().use { read(e.now, it); it.fd.sync() }
                files[e.name] = f
            }
            apply(files)
        } finally {
            made.forEach { it.delete() }
        }
        own(known)
        return known.listing
    }

    /** Goes on with the backup that is there without restoring it: what it holds and this phone doesn't is kept 30 days more. */
    fun takeOver() { fetch()?.let(::own) }

    private fun own(k: Known) {
        if (k.listing.writer == me) return remember(k)
        if (!store(k.listing.copy(writer = me, serial = k.listing.serial + 1), k.rev)) throw Changed("the list")
    }

    // ------------------------------------------------------------ the list

    private fun fetch(): Known? {
        val (f, input) = remote.get(listPath) ?: return null
        val sealed = input.use { it.readBytes() }
        val l = Listing.decode(crypt.openList(sealed))
        if (l.app != app) throw Damaged("the list")
        // An older list of ours: someone put it back. Writing over it, or trusting it, could lose what came later.
        local()?.let { if (l.writer == me && it.listing.writer == me && l.serial < it.listing.serial) throw Damaged("the list (it is older than the last one written)") }
        return Known(l, f.rev)
    }

    /** The last list written or read, so a run with nothing new asks nothing of the network. */
    private fun local(): Known? = runCatching { Known(Listing.decode(crypt.openList(cache.readBytes())), revFile.readText()) }.getOrNull()

    private fun remember(k: Known) = remember(k.listing, crypt.sealList(k.listing.encode()), k.rev)
    private fun remember(l: Listing, sealed: ByteArray, rev: String) {
        // Without its rev a list is as good as none: gone first, back last.
        revFile.delete()
        write(cache, sealed)
        write(revFile, rev.encodeToByteArray())
    }

    private fun forget() { revFile.delete(); cache.delete() }

    private fun write(f: File, bytes: ByteArray) {
        dir.mkdirs()
        val part = File(dir, f.name + ".part")
        part.outputStream().use { it.write(bytes); it.fd.sync() }
        if (!part.renameTo(f)) throw IOException("can't write ${f.name}")
    }

    private fun sumOf(input: InputStream): String {
        val d = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(1 shl 16)
        while (true) { val r = input.read(buf); if (r < 0) return d.digest().hex(); d.update(buf, 0, r) }
    }

    private class Noting(input: InputStream) : java.io.FilterInputStream(input) {
        var error: IOException? = null
        override fun read(): Int = noting { super.read() }
        override fun read(b: ByteArray, off: Int, len: Int): Int = noting { super.read(b, off, len) }
        private inline fun noting(f: () -> Int) = try { f() } catch (e: IOException) { error = e; throw e }
    }

    private class NotClosing(private val out: OutputStream) : OutputStream() {
        override fun write(b: Int) = out.write(b)
        override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
        override fun flush() = out.flush()
    }

    private companion object { const val TRIES = 3 }
}

internal const val HOUR = 3_600_000L
