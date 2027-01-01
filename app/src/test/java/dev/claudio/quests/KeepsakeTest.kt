package dev.claudio.quests

import dev.claudio.quests.data.Keepsake
import dev.claudio.quests.data.Quest
import dev.claudio.quests.data.QuestCsv
import dev.claudio.quests.data.QuestType
import dev.claudio.quests.data.QuestsSettings
import dev.claudio.quests.domain.DateStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class KeepsakeTest {
    private fun q(id: Long, title: String, made: Long = id * 10, changed: Long = made, day: Long = 20_000) =
        Quest(id, day, QuestType.MAIN, title, "", false, 0, made, changed)

    @Test fun `an empty phone gets everything as it was`() {
        val back = listOf(q(1, "a"), q(7, "b"))
        assertEquals(back, Keepsake.joined(emptyList(), back))
        assertEquals(back, Keepsake.joined(emptyList(), QuestCsv.decode(QuestCsv.encode(back))))
    }

    @Test fun `the newer version of the same quest stays`() {
        val here = listOf(q(1, "here, newer", 10, 50), q(2, "here, older", 20, 20), q(3, "same"))
        val back = listOf(q(1, "back", 10, 40), q(2, "back, newer", 20, 60), q(3, "same"))
        assertEquals(listOf(back[1]), Keepsake.joined(here, back))
    }

    @Test fun `another quest with the same id gets its own, after the others`() {
        val here = listOf(q(1, "mine", 999))
        val back = listOf(q(1, "theirs"), q(2, "free"))
        assertEquals(listOf(back[1], back[0].copy(id = 0)), Keepsake.joined(here, back))
    }

    @Test fun `bringing them in twice adds nothing`() {
        val back = listOf(q(1, "theirs"), q(2, "free"))
        val here = listOf(q(1, "mine", 999), q(2, "free"), q(3, "theirs", 10))
        assertEquals(emptyList<Quest>(), Keepsake.joined(here, back))
    }

    @Test fun `settings come back only where nothing was chosen here`() {
        val back = QuestsSettings(mainColor = 0xFF112233, dateStyle = DateStyle.ISO, sinkDone = false)
        assertEquals(back, Keepsake.joined(QuestsSettings(), Keepsake.encode(back)))
        val here = QuestsSettings(mainColor = 0xFFABCDEF)
        assertEquals(back.copy(mainColor = 0xFFABCDEF), Keepsake.joined(here, Keepsake.encode(back)))
        assertEquals(here, Keepsake.joined(here, "nonsense\nmain=x\nsink=maybe"))
    }
}
