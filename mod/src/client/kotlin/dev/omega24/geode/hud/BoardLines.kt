package dev.omega24.geode.hud

import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.readNumber
import net.minecraft.client.Minecraft

/** Which lines the scoreboard has, in what order and when; the module of its lines asks for it. */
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
        "Party",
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
    val KNOWN = USUAL + BLOCKS

    enum class PowderShown(val word: String) { AVAILABLE("available"), TOTAL("total"), BOTH("available / total") }

    var order = USUAL
    var powder = PowderShown.AVAILABLE
    var hidesInChat = false
    var hidesInDebug = false

    /** How much powder of a kind is in the tree; null until that menu was open. */
    var spent: (String) -> Long? = { null }

    val changed = Signal<Unit>()

    /** Asked in each frame. */
    val isHidden get() = (hidesInChat && ChatBox.isOpen) ||
        (hidesInDebug && Minecraft.getInstance().debugEntries.isOverlayVisible)

    /** The names in [words] as we write them, each once; what nobody knows is left out. */
    fun read(words: List<String>) =
        words.mapNotNull { word -> KNOWN.firstOrNull { it.equals(word, ignoreCase = true) } }.distinct()

    /** [now] is what you have of the powder [kind], such as `99,918`. */
    fun amount(kind: String, now: String): String {
        if (powder == PowderShown.AVAILABLE) return now
        val total = spent(kind)?.let { grouped(it + (readNumber(now)?.toLong() ?: 0)) } ?: "?"
        return if (powder == PowderShown.TOTAL) total else "$now / $total"
    }

    fun reset() {
        order = USUAL
        powder = PowderShown.AVAILABLE
        hidesInChat = false
        hidesInDebug = false
        spent = { null }
        changed.send(Unit)
    }
}
