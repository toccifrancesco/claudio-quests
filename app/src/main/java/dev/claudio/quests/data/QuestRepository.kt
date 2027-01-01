package dev.claudio.quests.data

import androidx.room.withTransaction
import dev.claudio.quests.domain.DoneOrder
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class QuestRepository(
    private val db: QuestDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.questDao()

    fun day(date: LocalDate): Flow<List<Quest>> = dao.observeDay(date.toEpochDay())

    fun markers(from: LocalDate, to: LocalDate): Flow<List<DayMarker>> =
        dao.observeMarkers(from.toEpochDay(), to.toEpochDay())

    fun search(query: String): Flow<List<Quest>> = dao.search("%" + escapeLike(query.trim()) + "%")

    /** Fires (with nothing in it) every time any quest changes. */
    val changes: Flow<Unit> =
        db.invalidationTracker.createFlow("quests", emitInitialState = false).map { }

    /** Adds a quest at the end of its list or, with [sink], at the end of the open ones, above those done. */
    suspend fun add(date: LocalDate, type: QuestType, title: String, body: String, sink: Boolean = false): Long =
        db.withTransaction {
            val now = clock()
            val id = dao.insert(
                Quest(
                    epochDay = date.toEpochDay(),
                    type = type,
                    title = title,
                    body = body,
                    position = dao.maxPosition(date.toEpochDay(), type) + 1,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            if (sink) moveToBorder(id)
            id
        }

    /**
     * Saves new text, type and/or day. Changing type or day moves the quest to the end of
     * its new list or, with [sink], to the border between the open and the done ones ([DoneOrder]).
     */
    suspend fun edit(
        quest: Quest,
        title: String,
        body: String,
        type: QuestType,
        date: LocalDate = quest.date,
        sink: Boolean = false,
    ) = db.withTransaction {
        val current = dao.get(quest.id) ?: return@withTransaction
        val day = date.toEpochDay()
        val moved = type != current.type || day != current.epochDay
        if (!moved && current.title == title && current.body == body) return@withTransaction
        val position = if (moved) dao.maxPosition(day, type) + 1 else current.position
        dao.update(
            current.copy(title = title, body = body, type = type, epochDay = day, position = position, updatedAt = clock()),
        )
        if (moved && sink) moveToBorder(quest.id)
    }

    suspend fun convert(quest: Quest, sink: Boolean = false) {
        if (quest.type != QuestType.FACT) edit(quest, quest.title, quest.body, quest.type.other, sink = sink)
    }

    /** With [sink], the quest also moves: done ones under the others, open ones back above them ([DoneOrder]). */
    suspend fun toggleDone(quest: Quest, sink: Boolean = false) = db.withTransaction {
        val current = dao.get(quest.id) ?: return@withTransaction
        dao.update(current.copy(done = !current.done, updatedAt = clock()))
        if (sink) moveToBorder(quest.id)
    }

    private suspend fun moveToBorder(id: Long) {
        val quest = dao.get(id) ?: return
        val lane = dao.lane(quest.epochDay, quest.type)
        reorder(lane, DoneOrder.atBorder(lane, quest))
    }

    /** Rewrites positions so [orderedIds] appear in that order. */
    suspend fun reorder(quests: List<Quest>, orderedIds: List<Long>) {
        val byId = quests.associateBy { it.id }
        val updated = orderedIds.mapIndexedNotNull { index, id ->
            byId[id]?.takeIf { it.position != index }?.copy(position = index)
        }
        if (updated.isNotEmpty()) dao.updateAll(updated)
    }

    suspend fun delete(quest: Quest) = dao.delete(quest)

    /** Puts back a deleted quest exactly as it was (same id and position). */
    suspend fun restore(quest: Quest) {
        dao.insert(quest)
    }

    suspend fun all(): List<Quest> = dao.all()

    suspend fun count(): Int = dao.count()

    suspend fun replaceAll(quests: List<Quest>) = dao.replaceAll(quests)

    /** Puts a backup's quests next to the ones here ([Keepsake.joined]). */
    suspend fun join(back: List<Quest>) = db.withTransaction { dao.insertAll(Keepsake.joined(dao.all(), back)) }

    private fun escapeLike(s: String): String =
        s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
}
