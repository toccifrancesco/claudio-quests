package dev.claudio.cloud

import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpRetryException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.Instant
import java.util.Base64
import org.json.JSONObject

/** Where Dropbox answers. Only tests use another. */
data class Hosts(val www: String, val api: String, val content: String) {
    companion object {
        val DROPBOX = Hosts("https://www.dropbox.com", "https://api.dropboxapi.com", "https://content.dropboxapi.com")
        fun at(base: String) = Hosts(base, base, base)
    }
}

/** The user took the permission back, or it never was: only signing in again helps. */
class SignedOut : IOException("Dropbox doesn't let Claudio in any more: sign in again")
class Full : IOException("Your Dropbox is full")

/** Gives the short-lived pass. [refused] is one that Dropbox just turned down: a new one is needed. Blocks, may use the network. */
fun interface Access { fun token(refused: String?): String }

class Token(val value: String, val until: Long)

/**
 * Signing in, with PKCE: the app holds no secret, only a random [verifier] made for this one time. The user approves on Dropbox's
 * own page, which shows a code to bring back here. The lasting permission it gives stays with the launcher.
 */
class SignIn(private val hosts: Hosts, val verifier: String = newVerifier(), private val clock: () -> Long = System::currentTimeMillis) {
    val page: String get() = "${hosts.www}/oauth2/authorize?client_id=$DROPBOX_APP_KEY&response_type=code&token_access_type=offline" +
        "&code_challenge_method=S256&code_challenge=" + url64(sha256(verifier.encodeToByteArray()))

    /** The lasting permission and a first pass, for the code the page showed. [SignedOut] if the code is wrong or too old. */
    fun finish(code: String): Pair<String, Token> {
        val o = ask("grant_type" to "authorization_code", "code" to code.trim(), "client_id" to DROPBOX_APP_KEY, "code_verifier" to verifier)
        return o.getString("refresh_token") to token(o)
    }

    fun refresh(permission: String): Token = token(ask("grant_type" to "refresh_token", "refresh_token" to permission, "client_id" to DROPBOX_APP_KEY))

    /** Gives the permission back. */
    fun revoke(token: String) {
        open("${hosts.api}/2/auth/token/revoke").run {
            setRequestProperty("Authorization", "Bearer $token")
            setFixedLengthStreamingMode(0); outputStream.close()
            responseCode; disconnect()
        }
    }

    private fun token(o: JSONObject) = Token(o.getString("access_token"), clock() + o.optLong("expires_in", 3600) * 1000)

    private fun ask(vararg form: Pair<String, String>): JSONObject {
        val body = form.joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v, "UTF-8") }.encodeToByteArray()
        val c = open("${hosts.api}/oauth2/token")
        try {
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
            val status = c.status()
            if (status == 200) return JSONObject(c.inputStream.use { it.readBytes().decodeToString() })
            // 400 invalid_grant: the code or the permission are no good. Anything else is Dropbox's trouble, and passes.
            if (status in 400..401 && "invalid_grant" in c.said()) throw SignedOut()
            throw IOException("Dropbox answered $status")
        } finally { c.disconnect() }
    }

    companion object {
        private fun url64(b: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
        private fun newVerifier() = url64(ByteArray(48).also(random::nextBytes))
    }
}

/** The app's own folder on Dropbox. */
class DropboxRemote(private val hosts: Hosts, private val access: Access, private val sleep: (Long) -> Unit = Thread::sleep) : Remote {

    override fun get(path: String): Pair<RemoteFile, InputStream>? = asking { token ->
        val c = open("${hosts.content}/2/files/download")
        var kept = false
        try {
            c.head(token, JSONObject().put("path", path))
            c.setFixedLengthStreamingMode(0); c.outputStream.close()
            when (c.status()) {
                200 -> {
                    val f = file(JSONObject(c.getHeaderField("Dropbox-API-Result") ?: throw IOException("Dropbox sent no description of the file")))
                    kept = true
                    f to object : FilterInputStream(c.inputStream) { override fun close() { super.close(); c.disconnect() } }
                }
                409 -> { val s = c.said(); if ("not_found" in s) null else throw IOException("Dropbox: ${summary(s)}") }
                else -> c.fail()
            }
        } finally { if (!kept) c.disconnect() }
    }

    override fun put(path: String, size: Long, rev: String?, write: (OutputStream) -> Unit): RemoteFile {
        // Dropbox takes at most 150 MB in one go.
        if (size > 150_000_000) throw IOException("Too big for now")
        val o = asking { token ->
            val c = open("${hosts.content}/2/files/upload")
            try {
                val mode = if (rev == null) "add" else JSONObject().put(".tag", "update").put("update", rev)
                // strict: a file that isn't the one we know is always a conflict, also when it is gone.
                c.head(token, JSONObject().put("path", path).put("mode", mode).put("autorename", false).put("mute", true).put("strict_conflict", true))
                c.setFixedLengthStreamingMode(size)
                val hash = ContentHash()
                // What goes wrong while the answer is already there (a refused pass) is told by the answer.
                val broken = try {
                    val out = object : FilterOutputStream(c.outputStream) {
                        override fun write(b: Int) { out.write(b); hash.update(byteArrayOf(b.toByte()), 0, 1) }
                        override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); hash.update(b, off, len) }
                    }
                    write(out); out.close(); null
                } catch (e: java.net.SocketException) { e }
                when (runCatching { c.status() }.getOrElse { throw broken ?: it }) {
                    200 -> JSONObject(c.inputStream.use { it.readBytes().decodeToString() }).also {
                        if (it.getString("content_hash") != hash.hex() || it.getLong("size") != size) throw IOException("What arrived on Dropbox isn't what was sent")
                    }
                    409 -> {
                        val s = c.said()
                        when {
                            "conflict" in s -> throw Changed(path)
                            "insufficient_space" in s -> throw Full()
                            "too_many_write_operations" in s -> throw Later(1)
                            else -> throw IOException("Dropbox: ${summary(s)}")
                        }
                    }
                    else -> c.fail()
                }
            } finally { c.disconnect() }
        }
        return file(o)
    }

    override fun list(folder: String): List<RemoteFile> {
        val out = ArrayList<RemoteFile>()
        var page = rpc("/2/files/list_folder", JSONObject().put("path", folder).put("limit", 2000)) ?: return out
        while (true) {
            val e = page.getJSONArray("entries")
            for (i in 0 until e.length()) e.getJSONObject(i).let { if (it.optString(".tag") == "file") out += file(it) }
            if (!page.optBoolean("has_more")) return out
            page = rpc("/2/files/list_folder/continue", JSONObject().put("cursor", page.getString("cursor"))) ?: throw IOException("Dropbox lost the list halfway")
        }
    }

    override fun delete(path: String) { rpc("/2/files/delete_v2", JSONObject().put("path", path)) }

    /** Null if what it is about isn't there. */
    private fun rpc(call: String, arg: JSONObject): JSONObject? = asking { token ->
        val body = arg.toString().encodeToByteArray()
        val c = open(hosts.api + call)
        try {
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body) }
            when (c.status()) {
                200 -> JSONObject(c.inputStream.use { it.readBytes().decodeToString() })
                409 -> { val s = c.said(); if ("not_found" in s) null else if ("too_many_write_operations" in s) throw Later(1) else throw IOException("Dropbox: ${summary(s)}") }
                else -> c.fail()
            }
        } finally { c.disconnect() }
    }

    private class Later(val seconds: Long) : IOException("Dropbox is busy: later")
    private class Refused : IOException("refused")

    /** Once more with a new pass if this one is refused; a few times more, a little later, if Dropbox says so. */
    private fun <T> asking(f: (String) -> T): T {
        var token = access.token(null)
        var renewed = false
        var waits = 0
        while (true) {
            try { return f(token) } catch (e: Refused) {
                if (renewed) throw SignedOut()
                renewed = true
                token = access.token(token)
            } catch (e: Later) {
                if (++waits > 3 || e.seconds > 30) throw e
                sleep(e.seconds.coerceAtLeast(1) * 1000 * waits)
            }
        }
    }

    private fun HttpURLConnection.head(token: String, arg: JSONObject) {
        setRequestProperty("Authorization", "Bearer $token")
        // Ours are all plain letters: nothing in it needs escaping for a header.
        setRequestProperty("Dropbox-API-Arg", arg.toString())
        setRequestProperty("Content-Type", "application/octet-stream")
    }

    private fun HttpURLConnection.fail(): Nothing = when (val s = status()) {
        // A missing scope is a tick that lacks in Dropbox's console: a new pass wouldn't have it either.
        401 -> throw if ("missing_scope" in said()) IOException("Claudio's Dropbox app lacks a permission: turn it on in Dropbox's console, then sign in again") else Refused()
        429, 500, 502, 503 -> throw Later(getHeaderField("Retry-After")?.toLongOrNull() ?: 2)
        else -> throw IOException("Dropbox answered $s: ${summary(said())}")
    }

    private fun file(o: JSONObject) = RemoteFile(o.optString("path_lower"), o.getLong("size"), o.getString("rev"), Instant.parse(o.getString("server_modified")).toEpochMilli())
    private fun summary(s: String) = runCatching { JSONObject(s).getString("error_summary") }.getOrDefault(s.take(80))
}

/** Dropbox's own checksum: the SHA-256 of the SHA-256s of every 4 MB. */
internal class ContentHash {
    private val all = MessageDigest.getInstance("SHA-256")
    private val block = MessageDigest.getInstance("SHA-256")
    private var n = 0

    fun update(b: ByteArray, off: Int, len: Int) {
        var at = off
        var left = len
        while (left > 0) {
            val k = minOf(left, BLOCK - n)
            block.update(b, at, k)
            n += k; at += k; left -= k
            if (n == BLOCK) { all.update(block.digest()); n = 0 }
        }
    }

    fun hex(): String { if (n > 0) { all.update(block.digest()); n = 0 }; return all.digest().hex() }

    private companion object { const val BLOCK = 4 * 1024 * 1024 }
}

private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
    requestMethod = "POST"; doOutput = true; connectTimeout = 15_000; readTimeout = 60_000; instanceFollowRedirects = false; useCaches = false
}

/** A streamed upload turned down with 401 is an exception for Java, not an answer. */
private fun HttpURLConnection.status(): Int = try { responseCode } catch (e: HttpRetryException) { e.responseCode() }
private fun HttpURLConnection.said(): String = runCatching { errorStream?.use { it.readBytes().decodeToString() } }.getOrNull().orEmpty()
