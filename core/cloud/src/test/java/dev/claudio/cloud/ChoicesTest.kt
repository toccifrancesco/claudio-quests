package dev.claudio.cloud

import org.junit.Assert.*
import org.junit.Test

class ChoicesTest {
    private val light = Part("a", "A", "") { emptyList() }
    private val vault = Part("v", "V", "", first = false) { emptyList() }

    @Test fun `untouched, each part is as it starts`() {
        assertTrue(Choices().has(light)); assertFalse(Choices().has(vault))
        assertTrue(Choices().with("v", true).has(vault)); assertFalse(Choices().with("a", false).has(light))
    }

    @Test fun `the whole app off keeps the choices for when it is back`() {
        val off = Choices().with("v", true).with(Choices.WHOLE, false)
        assertFalse(off.has(light)); assertFalse(off.has(vault))
        assertTrue(off.with(Choices.WHOLE, true).has(vault))
    }

    @Test fun `written and read`() {
        val all = mapOf("quests" to Choices(false, mapOf("looks" to false, "quests" to true)), "launcher" to Choices(true, mapOf("photos" to false)), "tapes" to Choices())
        assertEquals(all, Choices.decode(Choices.encode(all)))
        assertEquals(emptyMap<String, Choices>(), Choices.decode("nonsense\na\tb\tmaybe\n\n"))
    }
}
