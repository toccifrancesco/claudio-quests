package dev.claudio.quests.domain

import dev.claudio.quests.data.Quest

/**
 * Where a quest goes when "done quests sink" is on and it's marked done or open again: to the
 * border between the open quests and the done ones, right after the last open quest. Marked done,
 * it sits on top of the quests already done; opened again, it is the last of the open ones. A quest
 * already at the border stays where it is.
 */
object DoneOrder {
    /** [lane] in its current order; [toggled] already carries its new done state. Returns ids in the new order. */
    fun afterToggle(lane: List<Quest>, toggled: Quest): List<Long> {
        val others = lane.filter { it.id != toggled.id }
        val at = others.indexOfLast { !it.done } + 1
        return others.map { it.id }.toMutableList().apply { add(at, toggled.id) }
    }
}
