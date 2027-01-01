package dev.claudio.cloud

import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** The recovery code isn't the one this backup was made with. */
class WrongCode : IOException("this isn't the code of this backup")
/** Something in the backup was cut short, swapped or changed. */
class Damaged(what: String) : IOException("$what in the backup is damaged")

/**
 * The backup's key: 256 random bits. In the cloud it exists only in the file "key", sealed under the recovery code, so a new code
 * never means encrypting everything again. The code is 128 random bits already, so nothing slow is needed to stretch it.
 */
object BackupKey {
    private const val MAGIC = 0x434C4B31 // "CLK1"
    private const val HEADER = 4 + 16 + 12

    fun create(): ByteArray = ByteArray(32).also(random::nextBytes)

    fun seal(key: ByteArray, code: ByteArray): ByteArray {
        val salt = ByteArray(16).also(random::nextBytes)
        val nonce = ByteArray(12).also(random::nextBytes)
        val head = ByteBuffer.allocate(HEADER).putInt(MAGIC).put(salt).put(nonce).array()
        return head + gcm(Cipher.ENCRYPT_MODE, under(code, salt), nonce, head).doFinal(key)
    }

    fun open(sealed: ByteArray, code: ByteArray): ByteArray {
        if (sealed.size != HEADER + 32 + 16 || ByteBuffer.wrap(sealed).int != MAGIC) throw Damaged("the key")
        val head = sealed.copyOf(HEADER)
        val cipher = gcm(Cipher.DECRYPT_MODE, under(code, head.copyOfRange(4, 20)), head.copyOfRange(20, HEADER), head)
        return try { cipher.doFinal(sealed, HEADER, sealed.size - HEADER) } catch (_: GeneralSecurityException) { throw WrongCode() }
    }

    private fun under(code: ByteArray, salt: ByteArray) = hkdf(code, salt, "claudio backup recovery 1")

    /** What an app is given: enough for its own part of the backup, useless for the others'. */
    fun forApp(key: ByteArray, app: String): ByteArray = hkdf(key, ByteArray(0), "claudio backup app 1 $app")
}

/** One app's part of the backup: how its things are named and encrypted. [key] comes from [BackupKey.forApp]. */
internal class Crypt(key: ByteArray) {
    private val content = hkdf(key, ByteArray(0), "content")
    private val list = hkdf(key, ByteArray(0), "list")
    /** The app's folder. The same every time, and it says nothing of which app it is. */
    val folder: String = "/" + hkdf(key, ByteArray(0), "folder").copyOf(16).hex()

    private fun streaming() = AesGcmHkdfStreaming(content, "HmacSha256", 32, SEGMENT, 0)

    fun sealedSize(size: Long): Long = streaming().expectedCiphertextSize(size)

    /** [id] is sealed in: a file put in another one's place doesn't open. */
    fun encrypt(id: String, out: OutputStream): OutputStream = streaming().newEncryptingStream(out, id.encodeToByteArray())
    fun decrypt(id: String, input: InputStream): InputStream = streaming().newDecryptingStream(input, id.encodeToByteArray())

    fun sealList(text: ByteArray): ByteArray {
        val nonce = ByteArray(12).also(random::nextBytes)
        return nonce + gcm(Cipher.ENCRYPT_MODE, list, nonce, LIST).doFinal(text)
    }

    fun openList(sealed: ByteArray): ByteArray {
        if (sealed.size < 28) throw Damaged("the list")
        val cipher = gcm(Cipher.DECRYPT_MODE, list, sealed.copyOf(12), LIST)
        return try { cipher.doFinal(sealed, 12, sealed.size - 12) } catch (_: GeneralSecurityException) { throw Damaged("the list") }
    }

    private companion object {
        /** Small: most things are, and only whole segments are held in memory. */
        const val SEGMENT = 1 shl 16
        val LIST = "claudio backup list 1".encodeToByteArray()
    }
}

internal val random = SecureRandom()

private fun gcm(mode: Int, key: ByteArray, nonce: ByteArray, aad: ByteArray): Cipher =
    Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce)); updateAAD(aad) }

/** HKDF-SHA256 (RFC 5869), 32 bytes. */
internal fun hkdf(secret: ByteArray, salt: ByteArray, info: String): ByteArray {
    fun mac(key: ByteArray, data: ByteArray) = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)
    return mac(mac(if (salt.isEmpty()) ByteArray(32) else salt, secret), info.encodeToByteArray() + 1)
}

internal fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
internal fun newId() = ByteArray(16).also(random::nextBytes).hex()
