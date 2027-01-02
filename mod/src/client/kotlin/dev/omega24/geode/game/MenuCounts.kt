package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.readNumber
import dev.omega24.geode.data.HypixelValues

/**
 * What the menus of Hypixel say of the things that it counts for you, each under the name of a goal. How a collection is
 * written is after CollectionApi of SkyHanni (LGPL-2.1).
 */
object MenuCounts {
    /**
     * [count] is null where the menu has only rounded parts of it, or what you do not have yet. [next] is what one works
     * for from there. With [isLeast] you can have more.
     */
    data class Shown(val name: String, val count: Long?, val next: Long?, val isLeast: Boolean = false)

    private val SKILLS by HypixelValues.pattern("counts.skills_menu")
    private val DUNGEONS by HypixelValues.pattern("counts.dungeons_menu")
    private val CLASSES by HypixelValues.rows("counts.dungeon_levels", columns = 1) { it.single() }
    private val NAME_LEVEL by HypixelValues.pattern("counts.name_level")
    private val SLAYERS by HypixelValues.pattern("slayer.menu")
    private val COLLECTIONS by HypixelValues.rows("counts.collections", columns = 1) { "${it.single()}$COLLECTION" }
    private val COLLECTION_MENU by HypixelValues.pattern("counts.collection_menu")
    private val COLLECTION_NAME by HypixelValues.pattern("counts.collection_name")
    private val TOTAL by HypixelValues.pattern("counts.collection_total")
    private val NEXT by HypixelValues.pattern("counts.collection_next")

    /** The Catacombs and the classes. */
    val dungeonLevels get() = CLASSES

    /** Those that came with Geode, and then each that a menu had since. */
    val collections get() = sequence {
        yieldAll(COLLECTIONS)
        yieldAll(SeenCounts.names.filter { it.endsWith(COLLECTION) })
    }.distinct()

    fun follow(scope: Scope) = with(scope) {
        Menus.filled.listen { menu ->
            for (stack in menu.slots) {
                val shown = read(menu.title, stack.plainName, stack.lore) ?: continue
                val count = shown.count ?: continue
                if (shown.isLeast) SeenCounts.seeAtLeast(shown.name, count) else SeenCounts.see(shown.name, count)
            }
        }
    }

    /** An entry with this [name] in the menu [title]; null when it is nothing that is counted. */
    fun read(title: String, name: String, lore: List<String>): Shown? =
        past(title, name, lore) ?: written(title, name, lore)

    /** What is past the highest level of the game counts too. */
    private fun past(title: String, name: String, lore: List<String>): Shown? {
        val seen = TrueLevels.read(title, name, lore)?.takeIf { GoalKind.of(it.name, 1).isLevel } ?: return null
        return upFrom(seen.name, seen.past?.level ?: return null)
    }

    private fun written(title: String, name: String, lore: List<String>): Shown? = when {
        SKILLS.matches(title) -> {
            level(name, Skills.names)?.let { (skill, level) ->
                upFrom(skill, level)
            }
        }

        DUNGEONS.matches(title) -> {
            level(name, CLASSES)?.let { (part, level) -> upFrom(part, level) }
        }

        SLAYERS.matches(title) -> {
            Slayers.menuLevel(lore)?.let { (slayer, level) -> upFrom(slayer, level.toInt()) }
        }

        COLLECTION_MENU.matches(title) -> {
            collection(title, lore.map(String::trim))
        }

        else -> {
            Progress.read(title, name, lore)
        }
    }

    private fun upFrom(name: String, level: Int) = Shown(name, level.toLong(), level + 1L)

    /** One that you never did has no level behind its name. */
    private fun level(text: String, known: List<String>): Pair<String, Int>? {
        val (name, level) = NAME_LEVEL.find(text)?.destructured ?: return null
        return if (name in known) name to (roman(level) ?: 0) else null
    }

    /** In the list of a skill, or a step in the menu of one collection, which has the name of the menu. */
    private fun collection(title: String, lore: List<String>): Shown? {
        val head = lore.takeWhile(String::isNotEmpty).joinToString(" ")
        val name = COLLECTION_NAME.find(head)?.let { it.groupValues[1] + COLLECTION }
        val (have, next) = lore.firstNotNullOfOrNull(NEXT::find)?.destructured
            ?: return name?.let { Shown(it, lore.firstNotNullOfOrNull(TOTAL::find)?.let(::total), null) }
        return Shown(name ?: title, number(have), number(next))
    }

    private fun total(found: MatchResult) = number(found.groupValues[1])

    private fun number(text: String) = readNumber(text)?.toLong()

    const val COLLECTION = " Collection"
}
