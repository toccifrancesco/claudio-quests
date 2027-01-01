package dev.claudio.cloud

/**
 * One kind of thing an app can back up, with its own switch: shown both in the launcher and in the app. [items] runs on the backup's
 * own thread, and only while the switch is on. What can't be lost lightly, or is big, starts off with [first] = false.
 */
class Part(val id: String, val title: String, val text: String, val first: Boolean = true, val items: () -> List<Item>)

/** What the user chose for one app. The launcher keeps it. What was never touched is as its [Part] says. */
data class Choices(val whole: Boolean = true, val set: Map<String, Boolean> = emptyMap()) {
    fun wants(id: String, first: Boolean = true) = set[id] ?: first
    fun has(part: Part) = whole && wants(part.id, part.first)
    fun with(id: String, on: Boolean) = if (id == WHOLE) copy(whole = on) else copy(set = set + (id to on))

    companion object {
        /** The switch of the whole app. */
        const val WHOLE = "*"

        /** Every app's choices, for the launcher's own backup. */
        fun encode(all: Map<String, Choices>): String = all.toSortedMap().entries.joinToString("") { (app, c) ->
            (listOf(WHOLE to c.whole) + c.set.toSortedMap().map { it.key to it.value }).joinToString("") { (id, on) -> "$app\t$id\t${if (on) "on" else "off"}\n" }
        }

        fun decode(text: String): Map<String, Choices> {
            val out = HashMap<String, Choices>()
            for (l in text.lines()) {
                val (app, id, on) = l.split('\t').takeIf { it.size == 3 && it[2] in listOf("on", "off") } ?: continue
                out[app] = (out[app] ?: Choices()).with(id, on == "on")
            }
            return out
        }
    }
}

/** What an app's backup page shows, the same in the launcher and in the app. */
data class Panel(val choices: Choices, val at: Long, val trouble: String?)
