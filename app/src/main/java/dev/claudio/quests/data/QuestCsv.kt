package dev.claudio.quests.data

import dev.claudio.quests.domain.Csv
import java.time.LocalDate

/** Backup format. Dates are always ISO here, whatever the display setting. */
object QuestCsv {
    val HEADER = listOf("id", "date", "type", "position", "done", "title", "body", "created_at", "updated_at")

    fun encode(quests: List<Quest>): String = Csv.write(
        listOf(HEADER) + quests.map { q ->
            listOf(
                q.id.toString(),
                q.date.toString(),
                q.type.name,
                q.position.toString(),
                q.done.toString(),
                q.title,
                q.body,
                q.createdAt.toString(),
                q.updatedAt.toString(),
            )
        },
    )

    class FormatException(message: String) : Exception(message)

    /**
     * Columns are found by header name, so hand-edited files with reordered or missing
     * optional columns still load. Required: date, type, title, body.
     */
    fun decode(text: String, now: Long = System.currentTimeMillis()): List<Quest> {
        val rows = Csv.parse(text)
        if (rows.isEmpty()) throw FormatException("The file is empty")
        val header = rows.first().map { it.trim().lowercase() }
        fun col(name: String) = header.indexOf(name)
        val iDate = col("date"); val iType = col("type"); val iTitle = col("title"); val iBody = col("body")
        if (iDate < 0 || iType < 0 || iTitle < 0 || iBody < 0) {
            throw FormatException("Missing columns: need at least date, type, title, body")
        }
        val iId = col("id"); val iPos = col("position"); val iDone = col("done")
        val iCreated = col("created_at"); val iUpdated = col("updated_at")

        val usedIds = HashSet<Long>()
        return rows.drop(1).mapIndexed { index, row ->
            val line = index + 2
            fun get(i: Int): String? = if (i >= 0 && i < row.size) row[i] else null
            val date = get(iDate)?.trim()?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: throw FormatException("Line $line: bad date \"${get(iDate)}\" (expected YYYY-MM-DD)")
            val type = get(iType)?.trim()?.uppercase()?.let { t -> QuestType.entries.firstOrNull { it.name == t } }
                ?: throw FormatException("Line $line: bad type \"${get(iType)}\" (expected MAIN, SIDE or FACT)")
            val id = get(iId)?.trim()?.toLongOrNull()?.takeIf { it > 0 && usedIds.add(it) } ?: 0L
            Quest(
                id = id,
                epochDay = date.toEpochDay(),
                type = type,
                title = get(iTitle).orEmpty(),
                body = get(iBody).orEmpty(),
                done = get(iDone)?.trim()?.lowercase() in setOf("true", "1", "yes", "x"),
                position = get(iPos)?.trim()?.toIntOrNull() ?: index,
                createdAt = get(iCreated)?.trim()?.toLongOrNull() ?: now,
                updatedAt = get(iUpdated)?.trim()?.toLongOrNull() ?: now,
            )
        }
    }
}
