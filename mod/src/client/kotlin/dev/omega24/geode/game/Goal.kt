package dev.omega24.geode.game

import com.google.gson.JsonObject
import dev.omega24.geode.core.grouped

/** What a goal counts. Its name tells it, so a goal from before there were kinds has one too. */
enum class GoalKind(
    val title: String,
    /** How many a new goal wants until you write a number. */
    val usual: Long,
    val names: List<String> = emptyList(),
) {
    ITEM("Item", 1),
    COINS("Coins", 1_000_000, listOf("Coins")),
    POWDER("Powder", 100_000, listOf("Mithril", "Gemstone", "Glacite").map { "$it Powder" }),
    COMMISSIONS("Commissions", 10, listOf("Commissions")),
    NOTE("Note", 0),
    ;

    companion object {
        fun of(name: String, amount: Long) =
            if (amount == 0L) NOTE else entries.firstOrNull { it.has(name) } ?: ITEM

        private fun GoalKind.has(name: String) = names.any { it.equals(name, ignoreCase = true) }
    }
}

/**
 * So many of something, by its name. An [amount] of 0 is a text that is only shown. [got] is what came since you made
 * the goal; null counts all that you have. Once [isReached] it stays so, whatever you spend.
 */
data class Goal(val item: String, val amount: Long, val got: Double? = null, val isReached: Boolean = false) {
    val kind get() = GoalKind.of(item, amount)

    override fun toString() = if (amount == 0L) item else "${grouped(amount)} $item"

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
