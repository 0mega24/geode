package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.plain
import dev.omega24.geode.core.readNumber
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.MenuCounts.Shown

/**
 * What else Hypixel keeps of you: the levels that are no skill, the bestiary, essence, trophy fish, the museum and the
 * fairy souls. The forms of the bestiary and of trophy fish are those of BestiaryApi and TrophyFishManager of SkyHanni
 * (LGPL-2.1).
 */
object Progress {
    /** In its [menu] each step is [word] with a number. [most] is 0 where nobody knows an end. */
    private class Ladder(val name: String, val menu: String, val word: String, val most: Long)

    private val LADDERS by HypixelValues.rows("counts.levels", columns = 4) { (name, menu, word, most) ->
        Ladder(name, menu, word, most.toLong())
    }
    private val MENUS by HypixelValues.rows("counts.progress", columns = 2) { (name, menu) -> name to menu }
    private val ESSENCES by HypixelValues.rows("counts.essences", columns = 1) { it.single() }
    private val FISH by HypixelValues.rows("counts.trophy_fish", columns = 1) { it.single() }
    private val DONE by HypixelValues.pattern("counts.level_done")
    private val NOW by HypixelValues.pattern("counts.level_now")
    private val RANK by HypixelValues.pattern("counts.level_rank")
    private val LEVEL_TAB by HypixelValues.pattern("counts.level_tab")
    private val GARDEN_TAB by HypixelValues.pattern("counts.garden_tab")
    private val MILESTONE_UP by HypixelValues.pattern("counts.milestone_up")
    private val BESTIARY_MENU by HypixelValues.pattern("counts.bestiary_menu")
    private val ENTRY by HypixelValues.pattern("counts.bestiary_entry")
    private val FIRST by HypixelValues.pattern("counts.bestiary_first")
    private val KILLS by HypixelValues.pattern("counts.bestiary_kills")
    private val BESTIARY_TAB by HypixelValues.pattern("counts.bestiary_tab")
    private val BESTIARY_UP by HypixelValues.pattern("counts.bestiary_up")
    private val MUSEUM by HypixelValues.pattern("counts.museum_menu")
    private val OF_ALL by HypixelValues.pattern("counts.collection_next")
    private val ESSENCE_MENU by HypixelValues.pattern("counts.essence_menu")
    private val ESSENCE by HypixelValues.pattern("counts.essence_has")
    private val FISH_MENU by HypixelValues.pattern("counts.trophy_menu")
    private val TIER by HypixelValues.pattern("counts.trophy_tier")
    private val CAUGHT by HypixelValues.pattern("counts.trophy_caught")

    val levels get() = LADDERS.asSequence().map { it.name }
    val others get() = MENUS.asSequence().map { it.first }
    val essences get() = ESSENCES.asSequence()
    val trophies get() = FISH.asSequence().map { TROPHY + it }

    /** Those of the item data, and then each that a menu had since. */
    val bestiary get() = sequence {
        yieldAll(families.map { it + BESTIARY })
        yieldAll(SeenCounts.names.filter { it.endsWith(BESTIARY) })
    }.distinct()
    private val families get() = SkyItems.catalog
        ?.bestiary
        ?.keys
        .orEmpty()

    /** Null for one that has no end that is known. */
    fun most(name: String): Long? = LADDERS.firstOrNull { it.name == name }?.most?.takeIf { it > 0 }

    /** The menu that shows [name]. */
    fun menu(name: String) = LADDERS.firstOrNull { it.name == name }?.menu
        ?: MENUS.firstOrNull { it.first == name }?.second
        ?: if (name in ESSENCES) "$name Shop" else name

    /** Keeps what the chat and the tab list say, as long as [scope] lives. */
    fun follow(scope: Scope) = with(scope) {
        Chats.heard.listen { line ->
            up(line.plain)?.let { (name, level) -> saw(name, level) }
            caught(line.plain)?.let { SeenCounts.raise(it, 1) }
        }
        ScreenTextReader.tabRead.listen { tab -> shown(tab).forEach { (name, level) -> saw(name, level) } }
    }

    /** What nobody knows is no family, such as the level of an attribute. */
    private fun saw(name: String, level: Long) {
        val known = GoalKind.entries.firstOrNull { it.isLevel && it.named(name) != null } ?: return
        SeenCounts.seeAtLeast(known.named(name) ?: name, level)
    }

    /** `Flaming Worm VII ➡ VIII` as Flaming Worm Bestiary and 8. */
    fun up(line: String): Pair<String, Long>? {
        MILESTONE_UP.find(line)?.let { found -> return roman(found.groupValues[1])?.let { MILESTONE to it.toLong() } }
        val (name, level) = BESTIARY_UP.find(line)?.destructured ?: return null
        return roman(level)?.let { name + BESTIARY to it.toLong() }
    }

    /** `TROPHY FISH! You caught Blobfish BRONZE!` as Trophy Blobfish. */
    fun caught(line: String) = CAUGHT
        .find(line)
        ?.groupValues
        ?.get(1)
        ?.let { TROPHY + it }

    fun shown(tab: TabList): List<Pair<String, Long>> {
        val own = tab
            .section("Profile")
            ?.lines
            .orEmpty()
            .firstNotNullOfOrNull { LEVEL_TAB.find(it.plain) }
        val garden = GARDEN_TAB.find(tab.info(GARDEN))?.let { roman(it.groupValues[1]) }
        val families = tab
            .section("Bestiary")
            ?.lines
            .orEmpty()
            .mapNotNull { BESTIARY_TAB.find(it.plain) }
        return listOfNotNull(own?.let { LEVEL to it.groupValues[1].toLong() }, garden?.let { GARDEN to it.toLong() }) +
            families.map { it.groupValues[1] + BESTIARY to it.groupValues[2].toLong() }
    }

    /** As [MenuCounts.read]. */
    fun read(title: String, name: String, lore: List<String>): Shown? {
        val lines = lore.map(String::trim)
        LADDERS.firstOrNull { it.menu == title }?.let { return step(it, name, lines) }
        return when {
            MUSEUM.matches(title) -> museum(name, lines)
            ESSENCE_MENU.matches(title) -> essence(title, name, lines)
            FISH_MENU.matches(title) -> fish(name, lines)
            BESTIARY_MENU.matches(title) && lines.any(KILLS::matches) -> family(name, lines)
            else -> null
        }
    }

    /** A chest shows a few steps of many, so one that is done says only that you have at least that many. */
    private fun step(ladder: Ladder, name: String, lore: List<String>): Shown? {
        lore.firstNotNullOfOrNull(RANK::find)?.let { rank ->
            val level = rank.groupValues[1].toLong()
            return Shown(ladder.name, level, level + 1)
        }
        if (!name.startsWith("${ladder.word} ")) return null
        val level = roman(name.removePrefix("${ladder.word} "))?.toLong() ?: return null
        return when {
            lore.any(DONE::matches) -> Shown(ladder.name, level, null, isLeast = true)
            lore.any(NOW::containsMatchIn) -> Shown(ladder.name, level, level + 1)
            else -> Shown(ladder.name, null, level)
        }
    }

    private fun museum(name: String, lore: List<String>): Shown? {
        if (name != "Museum") return null
        val have = lore.firstNotNullOfOrNull(OF_ALL::find) ?: return null
        return Shown(others.first(), number(have.groupValues[1]), null)
    }

    /** The other things in the shop are what you can buy. */
    private fun essence(title: String, name: String, lore: List<String>): Shown? {
        val have = lore.firstNotNullOfOrNull(ESSENCE::find)?.takeIf { name == title } ?: return null
        return Shown(title.removeSuffix(" Shop"), number(have.groupValues[1]), null)
    }

    /** All tiers together. */
    private fun fish(name: String, lore: List<String>): Shown? {
        val tiers = lore.mapNotNull(TIER::find).ifEmpty { return null }
        if (name !in FISH) return null
        return Shown(TROPHY + name, tiers.sumOf { number(it.groupValues[1]) ?: 0 }, null)
    }

    /** Before the first tier no level stands behind the name, and some names end like a level. */
    private fun family(text: String, lore: List<String>): Shown? {
        val (name, tier) = ENTRY.find(text)?.destructured ?: return null
        val isNew = lore.any(FIRST::containsMatchIn)
        val level = if (isNew) 0 else roman(tier) ?: 0
        return Shown((if (isNew) text else name) + BESTIARY, level.toLong(), level + 1L)
    }

    private fun number(text: String) = readNumber(text)?.toLong()

    const val BESTIARY = " Bestiary"
    const val SOULS = "Fairy Souls"
    private const val TROPHY = "Trophy "
    private const val LEVEL = "SkyBlock Level"
    private const val GARDEN = "Garden Level"
    private const val MILESTONE = "Bestiary Milestone"
}
