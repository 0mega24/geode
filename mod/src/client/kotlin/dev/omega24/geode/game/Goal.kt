package dev.omega24.geode.game

import com.google.gson.JsonObject
import dev.omega24.geode.core.grouped

/** Where the number of a goal comes from. */
enum class GoalSource {
    ITEMS,
    COINS,
    POWDER,

    /** Each one is counted as it happens. Nothing says how many there were before, so it goes from the goal on. */
    EVENTS,

    /** Hypixel shows it now and then, in a menu or a line: [SeenCounts]. */
    SEEN,
    NONE,
}

/**
 * What a goal counts: a family with one source. The name of a goal tells its kind, so one from before there were kinds
 * has one too. What the player can name comes from data.
 */
enum class GoalKind(
    val title: String,
    val source: GoalSource,
    /** A new goal wants a round number of so many. */
    val usual: Long,
    /** The menu that shows it; empty when it has the name of the goal. */
    val menu: String = "",
    /** Its number is a level, and that is written behind the name. */
    val isLevel: Boolean = false,
    private val known: () -> Sequence<String> = ::emptySequence,
) {
    ITEM("Item", GoalSource.ITEMS, 1),
    COINS("Coins", GoalSource.COINS, 1_000_000, known = { sequenceOf("Coins") }),
    POWDER("Powder", GoalSource.POWDER, 100_000, known = {
        sequenceOf("Mithril", "Gemstone", "Glacite").map { "$it Powder" }
    }),
    COMMISSIONS("Commissions", GoalSource.EVENTS, 10, known = { sequenceOf("Commissions") }),
    RUNS("Runs", GoalSource.EVENTS, 10, known = { sequenceOf(Procs.NUCLEUS_RUNS) + DungeonRuns.names }),
    SKILL("Skill", GoalSource.SEEN, 1, "the Skills menu", isLevel = true, { Skills.names.asSequence() }),
    DUNGEON(
        "Dungeon level",
        GoalSource.SEEN,
        1,
        "Dungeoneering",
        isLevel = true,
        { MenuCounts.dungeonLevels.asSequence() },
    ),
    SLAYER(
        "Slayer",
        GoalSource.SEEN,
        1,
        "the Slayer menu",
        isLevel = true,
        { Slayers.all.asSequence().map { it.name } },
    ),
    SLAYER_BOSS("Slayer boss", GoalSource.EVENTS, 10, known = { Slayers.all.asSequence().map { it.boss } }),
    LEVEL("Level", GoalSource.SEEN, 1, isLevel = true, known = { Progress.levels }),
    PROGRESS("Progress", GoalSource.SEEN, 10, known = { Progress.others }),
    ESSENCE("Essence", GoalSource.SEEN, 1_000, known = { Progress.essences }),
    TROPHY_FISH("Trophy fish", GoalSource.SEEN, 10, "the Trophy Fish menu", known = { Progress.trophies }),
    BESTIARY("Bestiary", GoalSource.SEEN, 1, "its page in the Bestiary", isLevel = true, { Progress.bestiary }),
    COLLECTION("Collection", GoalSource.SEEN, 10_000, known = { MenuCounts.collections }),
    NOTE("Note", GoalSource.NONE, 0),
    ;

    val names get() = known()

    /**
     * [name] as it is written in the game; null when it is not of this kind. Of some kinds there are many, and all have
     * one word, so no other name is looked for among them.
     */
    fun named(name: String): String? {
        if (!name.endsWith(WORDS[this].orEmpty(), ignoreCase = true)) return null
        return names.firstOrNull { it.equals(name, ignoreCase = true) }
    }

    /** What has [part] in its name. A slayer is also found by its boss, and a boss by its slayer. */
    fun find(part: String): List<String> = names
        .filter { name ->
            val slayer = Slayers.of(name)
            listOfNotNull(name, slayer?.name, slayer?.boss).any { it.contains(part, ignoreCase = true) }
        }.toList()

    companion object {
        private val WORDS = mapOf(COLLECTION to MenuCounts.COLLECTION, BESTIARY to Progress.BESTIARY)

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
