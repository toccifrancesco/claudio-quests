package dev.claudio.quests

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.claudio.quests.data.QuestDatabase
import dev.claudio.quests.data.QuestRepository
import dev.claudio.quests.data.QuestType
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QuestRepositoryTest {
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext,
        QuestDatabase::class.java,
    ).build()
    private val repo = QuestRepository(db)
    private val day = LocalDate.of(2026, 11, 29)

    @After fun close() = db.close()

    @Test fun reorderConvertAndSearch() = runTest {
        val a = repo.add(day, QuestType.MAIN, "alpha", "")
        val b = repo.add(day, QuestType.MAIN, "beta", "50% off_sale")
        val c = repo.add(day, QuestType.MAIN, "gamma", "")
        val list = repo.day(day).first()
        assertEquals(listOf(a, b, c), list.map { it.id })

        repo.reorder(list, listOf(c, a, b))
        assertEquals(listOf(c, a, b), repo.day(day).first().map { it.id })

        repo.convert(repo.day(day).first().first { it.id == a })
        val after = repo.day(day).first()
        assertEquals(QuestType.SIDE, after.first { it.id == a }.type)

        // LIKE wildcards in the query are matched literally.
        assertEquals(listOf(b), repo.search("50%").first().map { it.id })
        assertEquals(listOf(b), repo.search("off_s").first().map { it.id })
        assertEquals(emptyList<Long>(), repo.search("o_f").first().map { it.id })
    }

    @Test fun movingToAnotherDayAppendsThere() = runTest {
        val other = day.plusDays(3)
        val existing = repo.add(other, QuestType.SIDE, "already there", "")
        val moving = repo.add(day, QuestType.SIDE, "moving", "")
        repo.edit(repo.day(day).first().single(), "moving", "", QuestType.SIDE, other)
        assertEquals(emptyList<Long>(), repo.day(day).first().map { it.id })
        assertEquals(listOf(existing, moving), repo.day(other).first().map { it.id })
    }

    @Test fun withSinkANewOrMovedQuestLandsAboveTheDoneOnes() = runTest {
        val a = repo.add(day, QuestType.MAIN, "open", "")
        val b = repo.add(day, QuestType.MAIN, "done", "")
        repo.toggleDone(repo.day(day).first().first { it.id == b }, sink = true)
        val c = repo.add(day, QuestType.MAIN, "new", "", sink = true)
        assertEquals(listOf(a, c, b), repo.day(day).first().map { it.id })

        val d = repo.add(day, QuestType.SIDE, "converted", "")
        repo.convert(repo.day(day).first().first { it.id == d }, sink = true)
        assertEquals(listOf(a, c, d, b), repo.day(day).first().map { it.id })
    }
}
