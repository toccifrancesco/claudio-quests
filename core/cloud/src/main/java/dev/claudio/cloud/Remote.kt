package dev.claudio.cloud

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** [rev] changes every time the file is written. [at] is the other side's clock. */
data class RemoteFile(val path: String, val size: Long, val rev: String, val at: Long)

/** The file isn't as it was thought to be: someone else wrote it meanwhile. */
class Changed(path: String) : IOException("$path was changed by someone else")

/** Where the backup goes. Everything blocks, and throws [IOException] when it can't. Paths start with a slash. */
interface Remote {
    /** Null if there is no such file. The caller closes the stream. */
    fun get(path: String): Pair<RemoteFile, InputStream>?

    /**
     * Writes a file whole or not at all: exactly [size] bytes, checked on the other side before this returns. It takes the place of the
     * version [rev]; with null there must be none yet. Otherwise [Changed].
     */
    fun put(path: String, size: Long, rev: String?, write: (OutputStream) -> Unit): RemoteFile

    /** The files in a folder; empty if there is no such folder. */
    fun list(folder: String): List<RemoteFile>

    /** Fine if it's already gone. */
    fun delete(path: String)
}

fun Remote.put(path: String, bytes: ByteArray, rev: String?): RemoteFile = put(path, bytes.size.toLong(), rev) { it.write(bytes) }

/** The file with the backup's key, the first thing written and the first one needed. */
class KeyFile(private val remote: Remote) {
    fun exists(): Boolean = remote.get(PATH)?.also { it.second.close() } != null

    /** The file as it is: sealed, so it may be kept anywhere. Null if there is no backup. */
    fun sealed(): ByteArray? = remote.get(PATH)?.second?.use { it.readBytes() }

    /** Puts a sealed key back where it went missing: without it the recovery code opens nothing. */
    fun putBack(sealed: ByteArray) { remote.put(PATH, sealed, null) }

    /** Starts a backup where there is none. [Changed] if there is one already: its key is never overwritten. */
    fun create(code: ByteArray): ByteArray = BackupKey.create().also { remote.put(PATH, BackupKey.seal(it, code), null) }

    /** Null if there is no backup, [WrongCode] if the code is another one's. */
    fun open(code: ByteArray): ByteArray? = remote.get(PATH)?.second?.use { BackupKey.open(it.readBytes(), code) }

    private companion object { const val PATH = "/key" }
}

/** What went wrong, in words for the user. */
fun said(e: Exception): String = when {
    e is java.net.UnknownHostException || e is java.net.SocketException || e is java.net.SocketTimeoutException || e is javax.net.ssl.SSLException -> "No connection"
    e is IOException && e.message.orEmpty().startsWith("unexpected end of stream") -> "No connection"
    e is IOException -> e.message ?: "No connection"
    else -> "Something went wrong"
}
