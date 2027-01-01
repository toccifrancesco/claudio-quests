package dev.claudio.quests.data

import dev.claudio.quests.domain.DateStyle

/** How the backup's things come next to the ones already here, without losing any. */
object Keepsake {
    /**
     * What to write so that both are here: quests only in [back], and those changed there after they were here. The same quest is one
     * with the same id, made at the same moment. A new one whose id is taken gets another (0), and comes last, after the ids are settled.
     */
    fun joined(here: List<Quest>, back: List<Quest>): List<Quest> {
        val mine = here.associateBy { it.id }
        return back.mapNotNull { b ->
            val h = mine[b.id]
            when {
                h == null -> b
                h.createdAt != b.createdAt -> if (here.any { it.copy(id = 0) == b.copy(id = 0) }) null else b.copy(id = 0)
                b.updatedAt > h.updatedAt -> b
                else -> null
            }
        }.sortedBy { it.id == 0L }
    }

    fun encode(s: QuestsSettings): String =
        "main=${s.mainColor}\nside=${s.sideColor}\nfact=${s.factColor}\ndate=${s.dateStyle.name}\nsink=${s.sinkDone}\n"

    /** The backup's choices, where [here] is still as it came out of the box. */
    fun joined(here: QuestsSettings, text: String): QuestsSettings {
        val m = text.lines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
        val new = QuestsSettings()
        return QuestsSettings(
            mainColor = if (here.mainColor != new.mainColor) here.mainColor else m["main"]?.toLongOrNull() ?: here.mainColor,
            sideColor = if (here.sideColor != new.sideColor) here.sideColor else m["side"]?.toLongOrNull() ?: here.sideColor,
            factColor = if (here.factColor != new.factColor) here.factColor else m["fact"]?.toLongOrNull() ?: here.factColor,
            dateStyle = if (here.dateStyle != new.dateStyle) here.dateStyle else DateStyle.fromName(m["date"]),
            sinkDone = if (here.sinkDone != new.sinkDone) here.sinkDone else m["sink"]?.toBooleanStrictOrNull() ?: here.sinkDone,
        )
    }
}
