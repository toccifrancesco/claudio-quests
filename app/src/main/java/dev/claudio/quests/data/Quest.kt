package dev.claudio.quests.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import java.time.LocalDate

enum class QuestType {
    MAIN, SIDE,

    /** Something that is simply true about the day; lives in the bottom drawer. */
    FACT;

    /** The type a swipe converts to. Facts don't convert. */
    val other: QuestType
        get() = when (this) {
            MAIN -> SIDE
            SIDE -> MAIN
            FACT -> FACT
        }
}

@Entity(
    tableName = "quests",
    indices = [Index(value = ["epochDay", "type", "position"])],
)
data class Quest(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** [LocalDate.toEpochDay] of the day the quest belongs to. */
    val epochDay: Long,
    val type: QuestType,
    val title: String,
    val body: String,
    val done: Boolean = false,
    /** Order inside its (day, type) list; lower comes first. Gaps are fine. */
    val position: Int,
    val createdAt: Long,
    val updatedAt: Long,
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(epochDay)
}

/** Per-day counts behind the dashes in the month grid. */
data class DayMarker(
    val epochDay: Long,
    val main: Int,
    val mainDone: Int,
    val side: Int,
    val sideDone: Int,
    val facts: Int,
    val factsDone: Int,
) {
    /**
     * As a day that has come (today or past) counts as cleared: it has something in it, and every
     * main and side quest is done. Facts don't need to be.
     */
    val cleared: Boolean get() = mainDone == main && sideDone == side && main + side + facts > 0

    /**
     * The top dash: main then side, split by how many of each the day has. A color greys
     * out only once all of its quests are done; there is no partial dimming.
     */
    fun questDash(): List<DashPart> = listOf(
        DashPart(QuestType.MAIN, done = mainDone == main, weight = main),
        DashPart(QuestType.SIDE, done = sideDone == side, weight = side),
    ).filter { it.weight > 0 }

    /**
     * The bottom dash: one stretch of the fact color, greyed out once all facts are done or
     * the day has passed. (Quests never dim on their own.)
     */
    fun factDash(past: Boolean): List<DashPart> = listOf(
        DashPart(QuestType.FACT, done = past || factsDone == facts, weight = facts),
    ).filter { it.weight > 0 }
}

/** One stretch of a month-grid dash, sized by [weight] (a count of quests). */
data class DashPart(val type: QuestType, val done: Boolean, val weight: Int)

class Converters {
    @TypeConverter
    fun typeToString(type: QuestType): String = type.name

    @TypeConverter
    fun stringToType(value: String): QuestType = QuestType.valueOf(value)
}
