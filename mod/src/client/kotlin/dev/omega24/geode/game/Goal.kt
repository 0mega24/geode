package dev.omega24.geode.game

import com.google.gson.JsonObject
import dev.omega24.geode.core.grouped

/**
 * What a goal counts: a family with one source. The name of a goal tells its kind, so one from before there were kinds
 * has one too. What the player can name comes from data.
 */
enum class GoalKind(
    val title: String,
    /** A new goal wants a round number of so many. */
    val usual: Long,
    /** Nothing says how many there were before, so each one counts from the goal on. */
    val isCounted: Boolean = false,
    private val known: () -> List<String> = ::emptyList,
) {
    ITEM("Item", 1),
    COINS("Coins", 1_000_000, known = { listOf("Coins") }),
    POWDER("Powder", 100_000, known = { listOf("Mithril", "Gemstone", "Glacite").map { "$it Powder" } }),
    COMMISSIONS("Commissions", 10, isCounted = true, { listOf("Commissions") }),
    RUNS("Runs", 10, isCounted = true, { listOf(Procs.NUCLEUS_RUNS) }),
    SLAYER("Slayer", 1, known = { Slayers.all.map { it.name } }),
    SLAYER_BOSS("Slayer boss", 10, isCounted = true, { Slayers.all.map { it.boss } }),
    NOTE("Note", 0),
    ;

    val names get() = known()

    /** Its number is a level, and that is written behind the name. */
    val isLevel get() = this == SLAYER

    /** [name] as it is written in the game; null when it is not of this kind. */
    fun named(name: String) = names.firstOrNull { it.equals(name, ignoreCase = true) }

    /** What has [part] in its name. A slayer is also found by its boss, and a boss by its slayer. */
    fun find(part: String) = names.filter { name ->
        val slayer = Slayers.of(name)
        listOfNotNull(name, slayer?.name, slayer?.boss).any { it.contains(part, ignoreCase = true) }
    }

    companion object {
        fun of(name: String, amount: Long) =
            if (amount == 0L) NOTE else entries.firstOrNull { it.named(name) != null } ?: ITEM
    }
}

/**
 * So many of something, by its name. An [amount] of 0 is a text that is only shown. [got] is what came since you made
 * the goal; null counts all that you have. Once [isReached] it stays so, whatever you spend.
 */
data class Goal(val item: String, val amount: Long, val got: Double? = null, val isReached: Boolean = false) {
    val kind get() = GoalKind.of(item, amount)

    override fun toString() = when {
        amount == 0L -> item
        kind.isLevel -> "$item $amount"
        else -> "${grouped(amount)} $item"
    }

    fun json() = JsonObject().apply {
        addProperty("item", item)
        addProperty("amount", amount)
        got?.let { addProperty("got", it) }
        if (isReached) addProperty("reached", true)
    }

    companion object {
        fun read(json: JsonObject) = Goal(
            json["item"].asString,
            json["amount"].asLong,
            json["got"]?.asDouble,
            json["reached"]?.asBoolean == true,
        )
    }
}
