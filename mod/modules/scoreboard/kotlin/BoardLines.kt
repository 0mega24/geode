package dev.omega24.geode.module.scoreboard

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.readNumber

/** What the scoreboard can say. The names are what a player sees in the list and what stands in their file. */
object BoardLines {
    const val ISLAND = "island"
    const val AREA = "area"
    const val DATE = "date"
    const val PURSE = "purse"
    const val BITS = "bits"
    const val INFO = "island info"
    const val POWDER = "powder"
    const val COMMISSIONS = "commissions"
    const val QUESTS = "quests"
    const val SECTIONS = "island sections"

    /** What stands there, from the top, until you choose. */
    val USUAL = listOf(ISLAND, AREA, DATE, PURSE, BITS, INFO, POWDER, COMMISSIONS, QUESTS, SECTIONS)

    /** What only Geode adds. [PARTY] is the block of the tab list where that has one. */
    const val BITS_LEFT = "bits left"
    const val MAYOR = "mayor"
    const val POWER = "power"
    const val PARTY = "Party"

    /** Blocks of the tab list that can stand there on every island, with the headings of Hypixel. */
    private val BLOCKS = listOf(
        "Active Effects",
        "Bestiary",
        "Collection",
        "Composter",
        "Crop Milestones",
        "Crystals",
        "Daily Quests",
        "Dragon",
        "Dungeons",
        "Election",
        "Essence",
        "Event",
        "Event Trackers",
        "Faction Quests",
        "Fire Sales",
        "Forest Whispers",
        "Forges",
        "Frozen Corpses",
        "Jacob's Contest",
        "Mining Event",
        "Minions",
        "Moonglade Beacon",
        PARTY,
        "Pest Traps",
        "Pests",
        "Pet",
        "Pickaxe Ability",
        "Pity",
        "Profile",
        "Salts",
        "Shard Traps",
        "Skills",
        "Slayer",
        "Starborn Temple",
        "Stats",
        "Timers",
        "Trapper",
        "Trophy Fish",
        "Visitors",
    )
    val LIST = ListSetting("Add a line", known = USUAL + listOf(BITS_LEFT, MAYOR, POWER) + BLOCKS)

    /** How much powder of a kind it says. */
    const val AVAILABLE = "available"
    const val TOTAL = "total"
    const val BOTH = "available / total"
    val AMOUNTS = Kind.Choice(listOf(AVAILABLE, TOTAL, BOTH))

    /** What can be open in front of it. */
    const val CHAT = "chat"
    const val DEBUG = "F3"
    val BEHIND = ListSetting("Add one", known = listOf(CHAT, DEBUG))
    val SIDES = mapOf("left" to 0f, "middle" to 0.5f, "right" to 1f)

    private val COLOR = Regex("&(?=[0-9a-fk-or])")

    /** [text] with its colors, such as `&6`; any other `&` stays. */
    fun colored(text: String) = text.replace(COLOR, "§")

    /** In a title or footer: your own head, and colors that fade for what comes behind it. */
    const val HEAD = "{head}"
    const val FADE = "&z"

    /** What a click on a line runs. */
    val COMMANDS = mapOf(
        ISLAND to "/warp",
        AREA to "/warp",
        DATE to "/calendar",
        PURSE to "/bank",
        BITS to "/boostercookie",
        BITS_LEFT to "/boostercookie",
        POWDER to "/hotm",
        MAYOR to "/calendar",
        POWER to "/bags",
        PARTY to "/party list",
        "Election" to "/calendar",
        "Event" to "/calendar",
        "Jacob's Contest" to "/calendar",
        "Collection" to "/collection",
        "Pet" to "/pets",
        "Profile" to "/profiles",
        "Skills" to "/skills",
        "Stats" to "/stats",
    )

    /** The names in [words] as we write them, each once; what nobody knows is left out. */
    fun read(words: String) =
        LIST.split(words).mapNotNull { one -> LIST.known.firstOrNull { it.equals(one, ignoreCase = true) } }.distinct()

    /** [now] is what you have, such as `99,918`, and [spent] what is in the tree; null when that is not known. */
    fun amount(kind: String, now: String, spent: Long?): String {
        if (kind == AVAILABLE) return now
        val total = spent?.let { grouped(it + (readNumber(now)?.toLong() ?: 0)) } ?: "?"
        return if (kind == TOTAL) total else "$now / $total"
    }
}
