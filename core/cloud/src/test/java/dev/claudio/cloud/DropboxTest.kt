package dev.claudio.cloud

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URL
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Against fake_dropbox.py, over real connections. */
class DropboxTest {
    @get:Rule val tmp = TemporaryFolder()
    private var server: Process? = null
    private lateinit var base: String
    private val hosts get() = Hosts.at(base)

    @Before fun start() {
        val p = runCatching { ProcessBuilder("python3", "fake_dropbox.py", "0").redirectError(ProcessBuilder.Redirect.to(File("/dev/null"))).start() }.getOrNull()
        assumeTrue("needs python3", p != null)
        server = p
        base = "http://127.0.0.1:" + p!!.inputStream.bufferedReader().readLine().removePrefix("port ")
    }
    @After fun stop() { server?.destroy() }

    private fun mood(what: String) = URL("$base/test/$what").readText()

    private fun approve(s: SignIn) = Regex("FAKE\\w+").find(URL(s.page).readText())!!.value
    private fun signedIn(): DropboxRemote {
        val s = SignIn(hosts)
        val (permission, first) = s.finish(approve(s))
        var t = first
        return DropboxRemote(hosts, { refused -> if (refused == t.value) t = s.refresh(permission); t.value }, {})
    }
    private fun Remote.text(path: String) = get(path)?.second?.use { it.readBytes().decodeToString() }

    @Test fun `signing in takes the page's code and this app's verifier`() {
        val s = SignIn(hosts)
        val code = approve(s)
        assertThrows(SignedOut::class.java) { SignIn(hosts).finish(code) }
        assertThrows(SignedOut::class.java) { s.finish("nonsense") }
        val (permission, token) = s.finish("  " + approve(s) + "\n")
        assertTrue(token.until > System.currentTimeMillis() + 3_600_000)
        assertNotEquals(token.value, s.refresh(permission).value)
        assertThrows(SignedOut::class.java) { s.refresh("nonsense") }
        assertTrue(s.verifier.length in 43..128 && Regex("[0-9a-zA-Z\\-._~]+").matches(s.verifier))
    }

    @Test fun `files go up, come back, are listed and deleted`() {
        val r = signedIn()
        assertNull(r.get("/a/x"))
        assertEquals(emptyList<RemoteFile>(), r.list("/a"))
        r.delete("/a/x")
        val big = ByteArray(9_000_000) { (it * 31 shr 3).toByte() }
        r.put("/a/big", big, null)
        assertArrayEquals(big, r.get("/a/big")!!.second.use { it.readBytes() })
        for (i in 1..7) r.put("/a/$i", "n$i".toByteArray(), null)
        r.put("/a/empty", ByteArray(0), null)
        assertEquals(9, r.list("/a").size)
        val f = r.list("/a").first { it.path == "/a/3" }
        assertEquals(2, f.size)
        assertTrue(kotlin.math.abs(f.at - System.currentTimeMillis()) < 5000)
        r.delete("/a/3")
        assertNull(r.text("/a/3"))
        assertEquals("n4", r.text("/a/4"))
    }

    @Test fun `a file is only written over by who knows it`() {
        val r = signedIn()
        val one = r.put("/k", "1".toByteArray(), null)
        assertThrows(Changed::class.java) { r.put("/k", "2".toByteArray(), null) }
        val two = r.put("/k", "2".toByteArray(), one.rev)
        assertThrows(Changed::class.java) { r.put("/k", "3".toByteArray(), one.rev) }
        r.delete("/k")
        assertThrows(Changed::class.java) { r.put("/k", "3".toByteArray(), two.rev) }
    }

    @Test fun `an expired pass is renewed, a permission taken back is said`() {
        val r = signedIn()
        val big = ByteArray(3_000_000)
        val f = r.put("/k", big, null)
        mood("expire")
        val g = r.put("/k", big, f.rev)
        mood("expire")
        assertEquals(1, r.list("").size)
        mood("expire")
        assertEquals(g.rev, r.get("/k")!!.also { it.second.close() }.first.rev)
        mood("revoke")
        assertThrows(SignedOut::class.java) { r.put("/k", big, g.rev) }
        assertThrows(SignedOut::class.java) { r.list("") }
    }

    @Test fun `busy is waited for, full and offline are said`() {
        val r = signedIn()
        mood("busy")
        val f = r.put("/k", "1".toByteArray(), null)
        mood("full")
        assertThrows(Full::class.java) { r.put("/k", "2".toByteArray(), f.rev) }
        mood("full"); mood("scope")
        assertTrue("permission" in assertThrows(IOException::class.java) { r.list("") }.message!!)
        // Java on the PC hides what a refused upload says; Android doesn't (tried on the emulator). Either way it fails.
        assertThrows(IOException::class.java) { r.put("/k", "2".toByteArray(), f.rev) }
        mood("scope"); mood("offline")
        assertThrows(IOException::class.java) { r.get("/k") }
        assertThrows(IOException::class.java) { r.put("/k", "2".toByteArray(), f.rev) }
        mood("online")
        assertEquals("1", r.text("/k"))
    }

    @Test fun `a whole backup, there and back`() {
        val code = Recovery.random()
        val key = KeyFile(signedIn()).create(code)
        val items = listOf(Item("quests", Kind.Data, "tante cose".toByteArray()), Item("photo", Kind.Data, ByteArray(5_000_000) { it.toByte() }), Item("empty", Kind.Look, ByteArray(0)))
        assertEquals(Outcome.Done(3), Backup("quests", BackupKey.forApp(key, "quests"), signedIn(), tmp.newFolder()).run(items))
        // Another phone: only the code and the sign-in.
        val r = signedIn()
        val b = Backup("quests", BackupKey.forApp(KeyFile(r).open(code)!!, "quests"), r, tmp.newFolder())
        val got = HashMap<String, Int>()
        b.restore(File(tmp.root, "back")) { m -> m.forEach { (n, f) -> got[n] = f.readBytes().contentHashCode() } }
        assertEquals(items.associate { i -> i.name to i.open().readBytes().contentHashCode() }, got)
        assertEquals(Outcome.Done(0), b.run(items))
    }

    @Test fun `the content hash is Dropbox's`() {
        fun hash(b: ByteArray, step: Int) = ContentHash().also { h -> var i = 0; while (i < b.size) { val n = minOf(step, b.size - i); h.update(b, i, n); i += n } }.hex()
        // Empty: the example in Dropbox's own API definition.
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", ContentHash().hex())
        val b = ByteArray(9_000_001) { (it * 7).toByte() }
        val out = ByteArrayOutputStream()
        for (i in b.indices step 4194304) out.write(sha256(b.copyOfRange(i, minOf(i + 4194304, b.size))))
        for (step in listOf(1000, 4194304, 4194305, b.size)) assertEquals(sha256(out.toByteArray()).hex(), hash(b, step))
    }
}
