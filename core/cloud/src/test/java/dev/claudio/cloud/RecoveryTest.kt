package dev.claudio.cloud

import org.junit.Assert.*
import org.junit.Test

class RecoveryTest {
    /** The published test vectors of BIP-39 (trezor/python-mnemonic), the ones with 12 words. */
    private val vectors = listOf(
        "00000000000000000000000000000000" to "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about",
        "7f7f7f7f7f7f7f7f7f7f7f7f7f7f7f7f" to "legal winner thank year wave sausage worth useful legal winner thank yellow",
        "80808080808080808080808080808080" to "letter advice cage absurd amount doctor acoustic avoid letter advice cage above",
        "ffffffffffffffffffffffffffffffff" to "zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo wrong",
        "9e885d952ad362caeb4efe34a8e91bd2" to "ozone drill grab fiber curtain grace pudding thank cruise elder eight picnic",
        "c0ba5a8e914111210f2bd131f3d5e08d" to "scheme spot photo card baby mountain device kick cradle pact join borrow",
        "23db8160a31d3e0dca3688ed941adbf3" to "cat swing flag economy stadium alone churn speed unique patch report train",
        "f30f8c1da665478f49b001d94c5fc452" to "vessel ladder alter error federal sibling chat ability sun glass valve picture",
    )

    private fun bytes(hex: String) = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test fun `the words are the ones of the standard`() = vectors.forEach { (hex, words) ->
        assertEquals(words, Recovery.words(bytes(hex), WordList.English).joinToString(" "))
        assertEquals(hex, Recovery.read(words.split(" "))!!.hex())
    }

    @Test fun `both languages say the same code`() = repeat(500) {
        val code = Recovery.random()
        for (l in WordList.entries) assertArrayEquals(code, Recovery.read(Recovery.words(code, l)))
    }

    @Test fun `the lists are the official ones, and four letters tell the words apart`() {
        val sums = mapOf(
            WordList.English to "2f5eed53a4727b4bf8880d8f3f199efc90e58503646d9ff8eff3a2ed3b24dbda",
            WordList.Italian to "d392c49fdb700a24cd1fceb237c1f65dcc128f6b34a8aacb58b59384b5c648c2",
        )
        for ((l, sum) in sums) {
            assertEquals(sum, sha256((l.words.joinToString("\n") + "\n").encodeToByteArray()).hex())
            assertEquals(2048, l.words.map { it.take(4) }.toSet().size)
        }
    }

    @Test fun `a slip in copying is noticed`() {
        var missed = 0
        repeat(400) {
            val words = Recovery.words(Recovery.random(), WordList.Italian).toMutableList()
            words[it % 12] = WordList.Italian.words.random()
            val code = Recovery.read(words)
            if (code != null) missed++
        }
        // 4 bits of checksum: one slip in 16 gets through here, and is then refused by the backup's key.
        assertTrue("$missed", missed < 60)
        assertNull(Recovery.read(List(12) { "zzz" }))
        assertNull(Recovery.read(List(11) { "abandon" }))
    }

    @Test fun `the dice alone make the code`() {
        val rolls = "41625364152636451263541263546123645123645162534162"
        assertArrayEquals(Recovery.fromRolls(rolls), Recovery.fromRolls(rolls))
        assertArrayEquals(java.security.MessageDigest.getInstance("SHA-256").digest(rolls.toByteArray()).copyOf(16), Recovery.fromRolls(rolls))
        assertThrows(IllegalArgumentException::class.java) { Recovery.fromRolls(rolls.dropLast(1)) }
        assertThrows(IllegalArgumentException::class.java) { Recovery.fromRolls(rolls.dropLast(1) + "7") }
    }

    @Test fun `rolls no die gives are noticed, real ones are not`() {
        assertTrue(Recovery.suspicious("1".repeat(50)))
        assertTrue(Recovery.suspicious("123456".repeat(9).take(50)))
        assertTrue(Recovery.suspicious("6".repeat(25) + "1234512345123451234512345"))
        val r = java.util.Random(7)
        assertEquals(0, (1..20_000).count { Recovery.suspicious((1..50).joinToString("") { "${r.nextInt(6) + 1}" }) })
    }
}
