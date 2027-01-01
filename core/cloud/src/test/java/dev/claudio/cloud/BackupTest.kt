package dev.claudio.cloud

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupTest {
    @get:Rule val tmp = TemporaryFolder()
    private var now = 1_800_000_000_000L
    private val remote = MemoryRemote { now }
    private val key = BackupKey.create()

    private fun phone(name: String, app: String = "quests", over: Remote = remote) = Backup(app, BackupKey.forApp(key, app), over, File(tmp.root, "$name-$app")) { now }
    private fun items(vararg p: Pair<String, String>) = p.map { (n, t) -> Item(n, Kind.Data, t.encodeToByteArray()) }
    private fun Backup.restored(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        restore(File(tmp.root, "restore")) { m -> m.forEach { (n, f) -> out[n] = f.readText() } }
        assertEquals(0, File(tmp.root, "restore").list()?.size ?: 0)
        return out
    }
    private fun Backup.text(v: Version) = ByteArrayOutputStream().also { read(v, it) }.toString()

    @Test fun `what goes up comes back on another phone`() {
        val big = String(CharArray(300_000) { 'a' + it % 26 })
        assertEquals(Outcome.Done(3), phone("a").run(items("quests" to "uno\tdue\nè", "empty" to "", "big %0A\t\n" to big)))
        assertEquals(mapOf("quests" to "uno\tdue\nè", "empty" to "", "big %0A\t\n" to big), phone("b").restored())
    }

    @Test fun `nothing new asks nothing of the network`() {
        val a = phone("a")
        a.run(items("x" to "1"))
        a.run(items("x" to "1"))
        val calls = remote.calls
        assertEquals(Outcome.Done(0), a.run(items("x" to "1")))
        assertEquals(calls, remote.calls)
        // But whoever asks for it, or an hour later, finds out that Dropbox doesn't answer.
        remote.failAt = remote.calls + 1
        assertThrows(IOException::class.java) { a.run(items("x" to "1"), sure = true) }
        now += HOUR
        remote.failAt = remote.calls + 1
        assertThrows(IOException::class.java) { a.run(items("x" to "1")) }
        assertEquals(Outcome.Done(1), a.run(items("x" to "2")))
    }

    @Test fun `a dated file is read again only when it changed`() {
        var opened = 0
        fun item(text: String, at: Long) = Item("f", Kind.Data, text.length.toLong(), at) { opened++; ByteArrayInputStream(text.toByteArray()) }
        val a = phone("a")
        a.run(listOf(item("one", 5)))
        opened = 0
        a.run(listOf(item("one", 5)))
        assertEquals(0, opened)
        assertEquals(Outcome.Done(0), a.run(listOf(item("one", 6))))
        assertEquals(Outcome.Done(1), a.run(listOf(item("two", 7))))
        assertEquals("two", phone("b").restored()["f"])
    }

    @Test fun `nothing readable is in the cloud, and nobody else's key opens it`() {
        phone("a").run(items("secret-name" to "secret-content"))
        phone("a", "solve").run(items("tape" to "1+1"))
        for ((path, f) in remote.files) {
            val all = path + String(f.bytes, Charsets.ISO_8859_1)
            for (w in listOf("secret", "quests", "solve", "tape", "claudio")) assertFalse("$w in $path", w in all)
        }
        assertEquals(2, remote.files.keys.map { it.substringBeforeLast('/') }.toSet().size)
        // Solve's key on Quests' folder, as if the folder's name were known.
        val quests = Crypt(BackupKey.forApp(key, "quests"))
        val solve = Crypt(BackupKey.forApp(key, "solve"))
        assertThrows(Damaged::class.java) { solve.openList(remote.files["${quests.folder}/list"]!!.bytes) }
    }

    @Test fun `any byte changed is noticed`() {
        val a = phone("a")
        a.run(items("x" to "hello"))
        for (path in remote.files.keys.toList()) {
            val f = remote.files[path]!!
            for (i in f.bytes.indices) {
                remote.files[path] = MemoryRemote.Stored(f.bytes.copyOf().also { it[i] = (it[i] + 1).toByte() }, f.rev, f.at)
                assertThrows("$path at $i", Damaged::class.java) { phone("b").restored() }
            }
            for (cut in listOf(0, 1, f.bytes.size / 2, f.bytes.size - 1)) {
                remote.files[path] = MemoryRemote.Stored(f.bytes.copyOf(cut), f.rev, f.at)
                assertThrows("$path cut at $cut", Damaged::class.java) { phone("b").restored() }
            }
            remote.files[path] = f
        }
        assertEquals("hello", phone("b").restored()["x"])
    }

    @Test fun `two files swapped are noticed`() {
        phone("a").run(items("x" to "aaaaa", "y" to "bbbbb"))
        val (p, q) = remote.files.keys.filter { !it.endsWith("/list") }
        val f = remote.files[p]!!
        remote.files[p] = remote.files[q]!!
        remote.files[q] = f
        assertThrows(Damaged::class.java) { phone("b").restored() }
    }

    @Test fun `another phone, or the app installed again, never writes over the backup`() {
        phone("a").run(items("x" to "years of quests"))
        val before = remote.files.mapValues { it.value.rev }
        val b = phone("b")
        val out = b.run(items("x" to "empty"))
        assertTrue(out is Outcome.Another)
        assertEquals(before, remote.files.mapValues { it.value.rev })
        assertTrue(b.run(items("x" to "empty")) is Outcome.Another)
        // Restored, it carries on, and the first phone is the one that has to stop.
        assertEquals("years of quests", b.restored()["x"])
        assertEquals(Outcome.Done(1), b.run(items("x" to "more")))
        assertTrue(phone("a").run(items("x" to "old phone")) is Outcome.Another)
        assertEquals("more", phone("c").restored()["x"])
    }

    @Test fun `taking over keeps what was there for a month`() {
        phone("a").run(items("x" to "old", "y" to "only there"))
        val b = phone("b")
        b.takeOver()
        assertEquals(Outcome.Done(1), b.run(items("x" to "new")))
        val l = b.look()!!
        assertEquals("old", b.text(l.entries["x"]!!.old.single()))
        assertTrue(l.entries["y"]!!.deletedAt > 0)
        assertEquals("only there", b.text(l.entries["y"]!!.now))
        assertEquals(mapOf("x" to "new"), phone("c").restored())
    }

    @Test fun `switched off, a thing goes after thirty days and the rest stays, and back on it returns`() {
        val a = phone("a")
        assertEquals(Outcome.Done(0), a.run(emptyList()))
        assertEquals(0, remote.files.size)
        a.run(items("quests" to "q", "looks" to "l"))
        a.run(items("quests" to "q"))
        val c = phone("a")
        val off = c.look()!!.entries["looks"]!!
        assertEquals("l", c.text(off.now)); assertEquals(now, off.deletedAt)
        now += 31 * DAY
        c.run(items("quests" to "q"))
        assertNull(c.look()!!.entries["looks"])
        c.run(items("quests" to "q", "looks" to "l"))
        assertEquals(mapOf("quests" to "q", "looks" to "l"), phone("d").restored())
    }

    @Test fun `deleted things stay thirty days, then go`() {
        val a = phone("a")
        a.run(items("x" to "1", "y" to "2"))
        a.run(items("x" to "1"))
        now += 29 * DAY
        a.run(items("x" to "1"))
        assertEquals("2", a.text(a.look()!!.entries["y"]!!.now))
        now += 2 * DAY
        a.run(items("x" to "1"))
        assertEquals(setOf("x"), a.look()!!.entries.keys)
        assertEquals(2, remote.files.size)
    }

    @Test fun `a thing that comes back isn't sent twice`() {
        val a = phone("a")
        a.run(items("x" to "1"))
        a.run(items())
        assertEquals(Outcome.Done(0), a.run(items("x" to "1")))
        assertEquals(mapOf("x" to "1"), phone("b").restored())
    }

    @Test fun `of the versions of a day the morning's stays, for thirty days`() {
        val a = phone("a")
        a.run(items("x" to "monday"))
        now += DAY
        for (i in 1..20) { now += 60_000; a.run(items("x" to "tuesday $i")) }
        var l = a.look()!!.entries["x"]!!
        assertEquals("tuesday 20", a.text(l.now))
        assertEquals(listOf("monday"), l.old.map { a.text(it) })
        assertEquals(3, remote.files.size)
        now += DAY
        a.run(items("x" to "wednesday"))
        l = a.look()!!.entries["x"]!!
        assertEquals(listOf("monday", "tuesday 20"), l.old.map { a.text(it) })
        now += 31 * DAY
        a.run(items("x" to "wednesday"))
        assertEquals(0, a.look()!!.entries["x"]!!.old.size)
        assertEquals(2, remote.files.size)
    }

    @Test fun `a file that can't be read, or changes while read, stays as it was`() {
        val a = phone("a")
        a.run(items("x" to "good", "y" to "1"))
        val broken = Item("x", Kind.Data, 9, 3) { throw IOException("gone") }
        assertEquals(Outcome.Done(1, listOf("x")), a.run(listOf(broken) + items("y" to "2")))
        var n = 0
        val moving = Item("x", Kind.Data, 4, 4) { ByteArrayInputStream("new${n++}".toByteArray()) }
        assertEquals(Outcome.Done(0, listOf("x")), a.run(listOf(moving) + items("y" to "2")))
        val growing = Item("x", Kind.Data, 2, 5) { ByteArrayInputStream("grown".toByteArray()) }
        assertEquals(Outcome.Done(0, listOf("x")), a.run(listOf(growing) + items("y" to "2")))
        assertEquals(mapOf("x" to "good", "y" to "2"), phone("b").restored())
    }

    /** Stops the run at every one of its calls, with the thing done or not, and looks at what a new phone would get. */
    @Test fun `stopped anywhere, the backup is the old one or the new one`() {
        val old = mapOf("x" to "1", "y" to "2", "z" to "3")
        val new = mapOf("x" to "1", "y" to "two", "w" to "4")
        for (afterwards in listOf(false, true)) for (first in listOf(true, false)) for (at in 1..12) {
            remote.files.clear()
            val a = Backup("quests", BackupKey.forApp(key, "quests"), remote, tmp.newFolder()) { now }
            if (!first) {
                // "y" already changed today: the next change drops a file too.
                a.run(items("x" to "1", "y" to "0", "z" to "3"))
                a.run(items(*old.toList().toTypedArray()))
            }
            remote.calls = 0; remote.failAt = at; remote.afterwards = afterwards
            val out = runCatching { a.run(items(*new.toList().toTypedArray())) }
            remote.failAt = -1
            val seen = Backup("quests", BackupKey.forApp(key, "quests"), remote, tmp.newFolder()) { now }
            val l = seen.look()
            val got = l?.entries?.values?.filter { it.deletedAt == 0L }?.associate { it.name to seen.text(it.now) }
            val where = "first $first, stopped at $at, done $afterwards"
            assertTrue("$where: $got", got == new || got == if (first) null else old)
            if (out.isSuccess) assertEquals(where, new, got)
            // And the next run puts it right, leaving nothing behind after a day.
            assertTrue(where, a.run(items(*new.toList().toTypedArray())) is Outcome.Done)
            now += 2 * DAY
            a.run(items(*new.toList().toTypedArray()))
            now += 2 * DAY
            a.run(items("x" to "1", "y" to "two", "w" to "5"))
            assertEquals(where, new + ("w" to "5"), seen.look()!!.entries.values.filter { it.deletedAt == 0L }.associate { it.name to seen.text(it.now) })
            now += 2 * DAY
            a.run(items("x" to "1", "y" to "two", "w" to "5"))
            assertEquals(where, a.look()!!.ids.size + 1, remote.files.size)
        }
    }

    @Test fun `files deleted by hand from the cloud go up again`() {
        val a = phone("a")
        a.run(items("x" to "1", "y" to "2"))
        remote.files.keys.first { !it.endsWith("/list") }.let(remote.files::remove)
        now += 2 * DAY
        assertEquals(Outcome.Done(1), a.run(items("x" to "1", "y" to "2")))
        assertEquals(mapOf("x" to "1", "y" to "2"), phone("b").restored())
    }

    @Test fun `the whole folder deleted by hand is made again`() {
        val a = phone("a")
        a.run(items("x" to "1", "y" to "2"))
        remote.files.clear()
        now += 2 * DAY
        assertEquals(Outcome.Done(2), a.run(items("x" to "1", "y" to "2")))
        assertEquals(mapOf("x" to "1", "y" to "2"), phone("b").restored())
    }

    @Test fun `an older list put back is not trusted`() {
        val a = phone("a")
        a.run(items("x" to "1"))
        val path = remote.files.keys.first { it.endsWith("/list") }
        val old = remote.files[path]!!
        a.run(items("x" to "2"))
        remote.files[path] = MemoryRemote.Stored(old.bytes, "other", now)
        assertThrows(Damaged::class.java) { a.run(items("x" to "3")) }
        assertEquals("other", remote.files[path]!!.rev)
    }

    @Test fun `a restore that finds something damaged gives the app nothing`() {
        phone("a").run(items("x" to "1", "y" to "2"))
        val path = remote.files.keys.last { !it.endsWith("/list") }
        remote.files[path] = remote.files[path]!!.let { MemoryRemote.Stored(ByteArray(it.bytes.size), it.rev, it.at) }
        var given = false
        assertThrows(Damaged::class.java) { phone("b").restore(File(tmp.root, "r")) { given = true } }
        assertFalse(given)
        assertEquals(0, File(tmp.root, "r").list()!!.size)
    }

    @Test fun `the key opens with the code only, and is never written over`() {
        val code = Recovery.random()
        val k = KeyFile(remote).create(code)
        assertArrayEquals(k, KeyFile(remote).open(code))
        assertThrows(WrongCode::class.java) { KeyFile(remote).open(Recovery.random()) }
        assertThrows(Changed::class.java) { KeyFile(remote).create(Recovery.random()) }
        assertArrayEquals(k, KeyFile(remote).open(code))
        val sealed = remote.files["/key"]!!
        for (i in sealed.bytes.indices) {
            remote.files["/key"] = MemoryRemote.Stored(sealed.bytes.copyOf().also { it[i] = (it[i] + 1).toByte() }, "r", now)
            assertThrows(IOException::class.java) { KeyFile(remote).open(code) }
        }
    }

    /** RFC 5869, test case 3: no salt and no info. */
    @Test fun `the key derivation is the standard one`() {
        assertEquals("8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d", hkdf(ByteArray(22) { 0x0b }, ByteArray(0), "").hex())
    }
}
