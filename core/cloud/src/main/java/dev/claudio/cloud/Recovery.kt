package dev.claudio.cloud

import java.security.MessageDigest
import java.security.SecureRandom

/** The word lists of BIP-39, the ones Bitcoin wallets use. In each, the first four letters are enough to tell a word. */
enum class WordList(private val file: String) {
    English("english.txt"), Italian("italian.txt");

    val words: List<String> by lazy {
        WordList::class.java.getResourceAsStream("/dev/claudio/cloud/$file")!!.use { it.readBytes().decodeToString() }.trim().lines().also { check(it.size == 2048) }
    }
    internal val places: Map<String, Int> by lazy { words.withIndex().associate { (i, w) -> w to i } }
}

/**
 * The recovery code: 128 random bits written as 12 words. The last word also holds a checksum, so a slip in copying shows.
 * Made with dice, it depends on the dice alone: the rolls as text ("4162…"), SHA-256, the first 16 bytes, as SeedSigner and
 * Coldcard do. The same rolls give the same words in any tool that follows them.
 */
object Recovery {
    const val WORDS = 12
    /** Fifty rolls of a die are worth 129 bits. */
    const val ROLLS = 50
    private const val BYTES = 16

    fun fromRolls(rolls: String): ByteArray {
        require(rolls.length == ROLLS && rolls.all { it in '1'..'6' })
        return sha256(rolls.encodeToByteArray()).copyOf(BYTES)
    }

    fun random(): ByteArray = ByteArray(BYTES).also(SecureRandom()::nextBytes)

    /**
     * True for rolls that a die gives less than once in many thousands of tries: one number far too often, or a short pattern over
     * and over. They come from tapping at random, or from a loaded die.
     */
    fun suspicious(rolls: String): Boolean {
        if (rolls.length < ROLLS) return false
        if (('1'..'6').any { face -> rolls.count { it == face } >= 22 }) return true
        return (1..12).any { p -> (p until rolls.length).all { rolls[it] == rolls[it - p] } }
    }

    fun words(code: ByteArray, list: WordList): List<String> {
        require(code.size == BYTES)
        val all = code + sha256(code)[0]
        // 128 bits and the first 4 of the checksum: 12 groups of 11.
        return (0 until WORDS).map { w ->
            var n = 0
            for (b in w * 11 until w * 11 + 11) n = n shl 1 or (all[b / 8].toInt() shr (7 - b % 8) and 1)
            list.words[n]
        }
    }

    /** The code behind the words, in whichever list has them all. Null if one is unknown or the checksum is wrong. */
    fun read(words: List<String>): ByteArray? {
        if (words.size != WORDS) return null
        for (list in WordList.entries) {
            val n = words.map { list.places[it.trim().lowercase()] ?: -1 }
            if (-1 in n) continue
            val all = ByteArray(BYTES + 1)
            n.forEachIndexed { w, value ->
                for (b in 0 until 11) if (value shr (10 - b) and 1 == 1) (w * 11 + b).let { all[it / 8] = (all[it / 8].toInt() or (0x80 shr it % 8)).toByte() }
            }
            val code = all.copyOf(BYTES)
            if (sha256(code)[0].toInt() and 0xF0 == all[BYTES].toInt() and 0xF0) return code
        }
        return null
    }
}

internal fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)
