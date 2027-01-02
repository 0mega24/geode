package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.log
import dev.omega24.geode.data.HypixelValues

/** The `Wolf Slayer` with its boss and its highest level. */
class Slayer(val name: String, val boss: String, val most: Long)

/**
 * Your slayer levels and the bosses you have slain. The lines are those of SlayerManager of Skyblocker (LGPL-3.0) and
 * SlayerApi of SkyHanni (LGPL-2.1), the highest levels from the NotEnoughUpdates data.
 */
object Slayers {
    private val KINDS by HypixelValues.rows("slayer.kinds", columns = 3) { (kind, boss, most) ->
        Slayer("$kind Slayer", boss, most.toLong())
    }
    private val MENU by HypixelValues.pattern("slayer.menu")
    private val MENU_LEVEL by HypixelValues.pattern("slayer.menu_level")
    private val COMPLETE by HypixelValues.pattern("slayer.complete")
    private val LEVEL by HypixelValues.pattern("slayer.level")

    val all get() = KINDS

    /** A quest is complete, and the line that says for which slayer comes next. */
    private var isComplete = false

    /** By its own name or by that of its boss. */
    fun of(name: String) = all.firstOrNull { it.name.equals(name, true) || it.boss.equals(name, true) }

    /** Calls [count] with the boss of each quest that you complete, and keeps your levels, as long as [scope] lives. */
    fun follow(scope: Scope, count: (String) -> Unit) = with(scope) {
        Chats.heard.listen { message ->
            slain(message.plain)?.let(count)
            level(message.plain)?.let { (name, level) -> SeenCounts.see(name, level) }
        }
        Menus.filled.listen { menu ->
            if (!MENU.matches(menu.title)) return@listen
            menu.slots.mapNotNull { menuLevel(it.lore) }.forEach { (name, level) -> SeenCounts.see(name, level) }
        }
    }

    /** The boss, once for each quest: it can be slain long before you claim it, and both are said. */
    fun slain(line: String): String? {
        if (COMPLETE.matches(line)) {
            if (isComplete) log.warn("A slayer quest was complete, and no line said which one")
            isComplete = true
            return null
        }
        val (name, _) = level(line)?.takeIf { isComplete } ?: return null
        isComplete = false
        return of(name)?.boss
    }

    /** `Wolf Slayer` and 7, of a line in chat. */
    fun level(line: String) = LEVEL.find(line)?.let(::pair)

    /** The same of an entry in the menu of Maddox. */
    fun menuLevel(lore: List<String>) = lore.firstNotNullOfOrNull(MENU_LEVEL::find)?.let(::pair)

    private fun pair(found: MatchResult) = found.groupValues.let { it[1] to it[2].toLong() }
}
