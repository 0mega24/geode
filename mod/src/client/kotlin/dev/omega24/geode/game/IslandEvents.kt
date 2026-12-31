package dev.omega24.geode.game

import dev.omega24.geode.data.HypixelValues
import net.minecraft.network.chat.Component
import java.util.IdentityHashMap

/**
 * An event of an island, such as a raffle. [name] has its colour; [left] and [startsIn] are times to show, and
 * [zone] is empty for one that is everywhere.
 */
data class Happening(val name: String, val left: String = "", val zone: String = "", val startsIn: String = "")

/** Reads events from where Hypixel tells of them: the boss bar, the tab list and the chat. */
object IslandEvents {
    private val EVERYWHERE by HypixelValues.pattern("events.bar_everywhere")
    private val IN_ZONE by HypixelValues.pattern("events.bar_zone")
    private val LAST by HypixelValues.pattern("events.bar_last")
    private val STARTS by HypixelValues.pattern("mining.event_starts")
    private val IDLE by HypixelValues.pattern("events.none")
    private val CODES = Regex("§.")
    private val SMALL = setOf("with", "the", "of", "in")

    /** The game asks in every frame, and a bar gets a new text only once a second. */
    private val read = IdentityHashMap<Component, Happening?>()
    private const val MOST = 32

    /** Null for a bar that is not about an event. */
    fun bar(text: Component): Happening? {
        if (read.size > MOST) read.clear()
        return if (text in read) read[text] else bar(text.coded).also { read[text] = it }
    }

    fun bar(coded: String): Happening? {
        val plain = coded.replace(CODES, "").trim()
        EVERYWHERE.find(plain)?.destructured?.let { (name, time) -> return Happening(named(name, coded), clock(time)) }
        IN_ZONE.find(plain)?.destructured?.let { (name, zone, time) ->
            return Happening(named(name, coded), clock(time), words(zone))
        }
        return LAST.find(plain)?.let { Happening(named(it.groupValues[1], coded), "now") }
    }

    /** The mining event of the island; the bar knows more about it, but is not always there. */
    fun mining(tab: TabList): Happening? = tab.section("Mining Event")?.let { section ->
        // `Ends in` stands at the left edge, so the tab list takes it for a heading of its own.
        of(section.value, tab.section("Ends in")?.value, tab.section("Starts in")?.value)
    }

    /** The one of the calendar, such as a festival. */
    fun season(tab: TabList): Happening? = tab.section("Event")?.let { of(it.value, it["Ends In"], it["Starts In"]) }

    private fun of(name: String, ends: String?, starts: String?) = Happening(
        name,
        ends?.replace(CODES, "").orEmpty(),
        startsIn = starts?.replace(CODES, "").orEmpty(),
    ).takeIf { name.isNotBlank() && !IDLE.containsMatchIn(name.replace(CODES, "")) }

    /** The event that a line of the chat announces, and in how many seconds it starts. */
    fun announced(message: Message): Pair<String, Int>? =
        STARTS.find(message.plain)?.destructured?.let { (name, seconds) ->
            named(name, message.coded) to seconds.toInt()
        }

    private operator fun TabList.Section.get(name: String) =
        lines.map(TabList::split).firstOrNull { it.first.replace(CODES, "").trim() == name }?.second

    /** [name] in the colour that it has in [coded]. */
    private fun named(name: String, coded: String): String {
        val before = coded.substringBefore(name)
        val color = CODES.findAll(before).lastOrNull { it.value[1].lowercaseChar() in "0123456789abcdef" }
        return color?.value?.lowercase().orEmpty() + words(name)
    }

    /** `GONE WITH THE WIND` as `Gone with the Wind`; what is not loud stays. */
    private fun words(name: String) = if (name.any(Char::isLowerCase)) {
        name
    } else {
        name.lowercase().split(' ').joinToString(" ") {
            if (it in SMALL) it else it.replaceFirstChar(Char::uppercase)
        }
    }

    /** `02:43` as `2:43`. */
    private fun clock(time: String) = if (time.length > 4) time.removePrefix("0") else time
}
