package dev.omega24.geode.game

import com.google.gson.JsonObject

/** Something that is due at a time. The part of [id] before the dot says what kind it is, such as `forge.1`. */
data class Due(
    val id: String,
    val name: String,
    val at: Long,
    val command: String? = null,
    val isTold: Boolean = false,
) {
    val kind get() = id.substringBefore('.')
}

/** Everything that is due, from all modules, for the profile that you play on. It stays when the game closes. */
object Countdowns {
    private val file = ProfileFile("due.json")
    private var read: JsonObject? = null
    private val list = LinkedHashMap<String, Due>()

    val all: List<Due> get() = load().values.sortedBy { it.at }

    fun find(id: String) = load()[id]

    /** The same thing at another time counts as new. */
    fun put(due: Due) {
        if (load()[due.id] == due) return
        list[due.id] = due
        save(due)
    }

    fun remove(id: String) {
        if (load().remove(id) != null) file.change { remove(id) }
    }

    /** Those that are due now, each of them once. [lead] is how long before its time you want to hear of it. */
    fun take(now: Long, lead: (Due) -> Long): List<Due> {
        val due = load().values.filter { !it.isTold && it.at - lead(it) <= now }
        for (one in due) put(one.copy(isTold = true))
        return due
    }

    private fun load(): MutableMap<String, Due> {
        val json = file.json
        if (json !== read) {
            read = json
            list.clear()
            for ((id, value) in json.entrySet()) {
                val one = value as? JsonObject ?: continue
                val name = one["name"]?.asString ?: continue
                val at = one["at"]?.asLong ?: continue
                list[id] = Due(id, name, at, one["command"]?.asString, one["told"]?.asBoolean == true)
            }
        }
        return list
    }

    private fun save(due: Due) = file.change {
        add(
            due.id,
            JsonObject().apply {
                addProperty("name", due.name)
                addProperty("at", due.at)
                due.command?.let { addProperty("command", it) }
                if (due.isTold) addProperty("told", true)
            },
        )
    }
}

/** Times as Hypixel writes them: `1d 4h`, `3h`, `2m 5s`. */
object Times {
    private val PART = Regex("""(\d+) ?([dhms])""")
    private val ALL = Regex("""(?:\d+ ?[dhms]\s*)+""")
    private val UNITS = linkedMapOf("d" to 86_400_000L, "h" to 3_600_000L, "m" to 60_000L, "s" to 1000L)

    fun read(text: String): Long? = parts(text)?.sumOf { (count, unit) -> count * unit }

    /** The smallest unit that is written: `3h` can be up to an hour more. */
    fun step(text: String): Long = parts(text)?.last()?.second ?: 0

    private fun parts(text: String) = text.trim().lowercase().takeIf(ALL::matches)?.let { all ->
        PART.findAll(all).map { it.groupValues[1].toLong() to UNITS.getValue(it.groupValues[2]) }.toList()
    }

    /** The two largest units. */
    fun write(ms: Long): String {
        var rest = maxOf(ms, 0)
        val parts = UNITS.map { (name, unit) -> (rest / unit).also { rest %= unit } to name }
        return parts
            .dropWhile { it.first == 0L }
            .take(2)
            .filter { it.first > 0 }
            .joinToString(" ") { "${it.first}${it.second}" }
            .ifEmpty { "0s" }
    }

    /** `5m` or `2h 5m`: a time that goes on in steps of a minute. */
    fun minutes(ms: Long): String {
        val minutes = ms / UNITS.getValue("m")
        return if (minutes < 60) "${minutes}m" else "${minutes / 60}h ${minutes % 60}m"
    }
}
