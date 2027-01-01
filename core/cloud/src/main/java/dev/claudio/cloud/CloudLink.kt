package dev.claudio.cloud

import android.content.Context
import android.net.Uri
import android.os.Bundle
import java.io.IOException

/**
 * How the apps of the suite ask the launcher for the backup. The launcher keeps the sign-in and the backup's key; an app gets a key
 * for its own part only, and Dropbox's pass of a few hours. The provider answers only apps signed with the same key.
 */
class CloudLink(private val context: Context) {
    class Pass(val key: ByteArray, val token: String, val hosts: Hosts)

    /** Null with the backup off, or without the launcher. Blocks, and may take a few seconds: the launcher may need a new pass itself. */
    fun ask(refused: String? = null): Pass? {
        val b = try {
            context.contentResolver.call(PROVIDER, PASS, refused, null)
        } catch (_: IllegalArgumentException) { null } catch (_: SecurityException) { null } ?: return null
        b.getString(TROUBLE)?.let { throw IOException(it) }
        if (!b.getBoolean(ON)) return null
        return Pass(b.getByteArray(KEY)!!, b.getString(TOKEN)!!, Hosts(b.getString(WWW)!!, b.getString(API)!!, b.getString(CONTENT)!!))
    }

    /** Says what the app can back up, changes one choice if asked, and gives what the launcher keeps. Null with the backup off. No network. */
    fun panel(parts: List<Part>, change: Pair<String, Boolean>? = null): Panel? {
        val b = Bundle().apply {
            putStringArray(IDS, parts.map { it.id }.toTypedArray()); putStringArray(TITLES, parts.map { it.title }.toTypedArray())
            putStringArray(TEXTS, parts.map { it.text }.toTypedArray()); putBooleanArray(FIRST, parts.map { it.first }.toBooleanArray())
            if (change != null) { putString(CHANGE, change.first); putBoolean(ON, change.second) }
        }
        val r = try { context.contentResolver.call(PROVIDER, PANEL, null, b) } catch (_: IllegalArgumentException) { null } catch (_: SecurityException) { null }
        if (r == null || !r.getBoolean(ON)) return null
        return Panel(Choices.decode(r.getString(CHOICES).orEmpty())[MINE] ?: Choices(), r.getLong(AT), r.getString(TROUBLE))
    }

    /** How it went, for the launcher's page. */
    fun tell(savedAt: Long, trouble: String?) {
        runCatching { context.contentResolver.call(PROVIDER, TELL, null, Bundle().apply { putLong(AT, savedAt); putString(TROUBLE, trouble) }) }
    }

    fun remote(pass: Pass): Remote = DropboxRemote(pass.hosts, { refused -> if (refused == null) pass.token else ask(refused)?.token ?: throw SignedOut() })

    companion object {
        const val AUTHORITY = "dev.claudio.launcher.cloud"
        val PROVIDER: Uri get() = Uri.parse("content://$AUTHORITY")
        const val PASS = "pass"
        const val TELL = "tell"
        const val PANEL = "panel"
        const val ON = "on"
        const val IDS = "ids"
        const val TITLES = "titles"
        const val TEXTS = "texts"
        const val FIRST = "first"
        const val CHANGE = "change"
        const val CHOICES = "choices"
        /** The asking app's name in what it gets back. */
        const val MINE = "mine"
        const val KEY = "key"
        const val TOKEN = "token"
        const val WWW = "www"
        const val API = "api"
        const val CONTENT = "content"
        const val AT = "at"
        const val TROUBLE = "trouble"
    }
}
