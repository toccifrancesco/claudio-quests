package dev.claudio.quests

import dev.claudio.quests.data.Quest
import dev.claudio.quests.data.QuestCsv
import dev.claudio.quests.data.QuestType
import dev.claudio.quests.domain.Csv
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class QuestCsvTest {
    private val quests = listOf(
        Quest(1, LocalDate.of(2026, 11, 29).toEpochDay(), QuestType.MAIN, "Dentist, finally", "10:30 — via Roma 3\n\"bring card\"", false, 0, 1000, 2000),
        Quest(2, LocalDate.of(2026, 11, 29).toEpochDay(), QuestType.SIDE, "", "only a body, with, commas", true, 1, 3000, 4000),
        Quest(7, LocalDate.of(2027, 1, 1).toEpochDay(), QuestType.SIDE, "Ünïcødé ✓", "line1\r\nline2", false, 0, 5, 6),
        Quest(9, LocalDate.of(2027, 1, 1).toEpochDay(), QuestType.FACT, "First snow", "", false, 0, 7, 8),
    )

    @Test fun `round trip keeps everything`() {
        val text = QuestCsv.encode(quests)
        assertEquals(quests, QuestCsv.decode(text))
    }

    @Test fun `header comes first`() {
        assertEquals(QuestCsv.HEADER, Csv.parse(QuestCsv.encode(emptyList())).first())
    }

    @Test fun `hand written file with reordered and missing optional columns`() {
        val text = "title,date,type,body\nGym,2026-12-01,side,legs\n"
        val q = QuestCsv.decode(text, now = 42).single()
        assertEquals("Gym", q.title)
        assertEquals(QuestType.SIDE, q.type)
        assertEquals(LocalDate.of(2026, 12, 1), q.date)
        assertEquals(0L, q.id)
        assertEquals(42L, q.createdAt)
    }

    @Test fun `bad rows explain themselves`() {
        assertThrows(QuestCsv.FormatException::class.java) { QuestCsv.decode("date,type,title,body\n29/11/2026,MAIN,a,b\n") }
        assertThrows(QuestCsv.FormatException::class.java) { QuestCsv.decode("date,title\n") }
    }

    @Test fun `csv parser handles quotes, BOM and missing final newline`() {
        assertEquals(
            listOf(listOf("a", "b,c", "d\"e"), listOf("1", "", "x\ny")),
            Csv.parse("﻿a,\"b,c\",\"d\"\"e\"\n1,,\"x\ny\""),
        )
    }
}
