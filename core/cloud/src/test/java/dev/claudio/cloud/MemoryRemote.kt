package dev.claudio.cloud

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** A Dropbox in memory, that can fail at any call: before doing the thing, or after doing it with the answer lost. */
class MemoryRemote(var clock: () -> Long) : Remote {
    class Stored(val bytes: ByteArray, val rev: String, val at: Long)
    val files = LinkedHashMap<String, Stored>()
    var calls = 0
    var failAt = -1
    var afterwards = false
    private var revs = 0

    private fun <T> call(f: () -> T): T {
        val fail = ++calls == failAt
        if (fail && !afterwards) throw IOException("offline")
        return f().also { if (fail) throw IOException("the answer got lost") }
    }

    override fun get(path: String): Pair<RemoteFile, InputStream>? = call { files[path]?.let { it.info(path) to ByteArrayInputStream(it.bytes) } }

    override fun put(path: String, size: Long, rev: String?, write: (OutputStream) -> Unit): RemoteFile = call {
        val out = ByteArrayOutputStream().also(write)
        if (out.size().toLong() != size) throw IOException("$path: ${out.size()} bytes, not $size")
        if (files[path]?.rev != rev) throw Changed(path)
        files[path] = Stored(out.toByteArray(), "r${++revs}", clock())
        files[path]!!.info(path)
    }

    override fun list(folder: String) = call { files.filterKeys { it.startsWith("$folder/") }.map { (p, s) -> s.info(p) } }
    override fun delete(path: String) { call { files.remove(path) } }

    private fun Stored.info(path: String) = RemoteFile(path, bytes.size.toLong(), rev, at)
}
