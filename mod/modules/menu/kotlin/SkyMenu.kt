package dev.omega24.geode.module.menu

import dev.omega24.geode.core.readNumber
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GeodeTextures
import dev.omega24.geode.game.Icons
import dev.omega24.geode.game.StorageContents
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LineText
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.head
import dev.omega24.geode.ui.components.line
import dev.omega24.geode.ui.components.sign
import net.minecraft.world.item.ItemStack

/** The one short line on a button, out of the long text of the item. */
object Notes {
    private val AVERAGE by HypixelValues.pattern("items.skill_average")
    private val OF = Regex("""([\d,.]+k?/[\d,.]+k?(?: XP)?)""")
    private val NEXT by HypixelValues.pattern("items.next_event")

    private fun after(lore: List<String>, start: String) =
        lore.firstNotNullOfOrNull { line -> line.trim().takeIf { it.startsWith(start) } }?.removePrefix(start)?.trim()

    fun of(name: String, lore: List<String>): String? = when (name) {
        "Stats & Equipment" -> stats(lore).firstOrNull { it.first == "Health" }?.let { "Health ${it.second}" }
        "Your Skills" -> lore.firstNotNullOfOrNull { AVERAGE.find(it) }?.let { "average ${it.groupValues[1]}" }
        "SkyBlock Leveling" -> lore.firstNotNullOfOrNull { OF.find(it.trim()) }?.value
        "Collections", "Recipe Book" -> lore.firstNotNullOfOrNull { OF.find(it.trim()) }?.value
        "Pets" -> after(lore, "Selected pet:")
        "Personal Bank" -> after(lore, "Interest in:")?.let { "interest in ${it.lowercase()}" }
        "Profile Management" -> after(lore, "Playing on:")
        "Fast Travel" -> if (lore.any { "Right-click to warp home" in it }) "right-click: home" else null
        "Booster Cookie" -> cookie(lore)
        "Calendar and Events" -> event(lore)?.let { (name, time) -> "§6$time §7$name" }
        else -> null
    }

    private val STAT = Regex("""^\W*([A-Z][A-Za-z ]+?) ([\d,.]+%?)$""")

    /** `Crit Damage` and `489%`, as the button for your stats has them. */
    fun stats(lore: List<String>) = lore.mapNotNull { line ->
        STAT.find(line.trim())?.destructured?.let { (name, value) -> name to value.replace(TINY, "$1") }
    }

    /** What no one reads behind a number of three digits. */
    private val TINY = Regex("""^([\d,]{3,})\.\d+""")

    private fun cookie(lore: List<String>): String? {
        after(lore, "Duration:")?.let { return "§a$it" }
        return after(lore, "Status:")?.let { if (it.startsWith("Not")) "§cnot active" else "§a${it.lowercase()}" }
    }

    /** What comes next in the calendar, and in how long. */
    fun event(lore: List<String>): Pair<String, String>? {
        val name = lore.firstNotNullOfOrNull { NEXT.find(it.trim()) }?.groupValues?.get(1) ?: return null
        // Seconds would stand still on the button.
        val time = after(lore, "Starting in:")
            ?.split(' ')
            ?.take(2)
            ?.joinToString(" ")
            .orEmpty()
        return name to time
    }
}

/**
 * A button of the page. [slot] is its name in the menu; where the menu does not have it, [command] opens the page.
 * Hypixel shows the tree of the island that you are on and never the other one.
 */
class Button(val title: String, val slot: String, val command: String)

/** The menu of slot 9 with the line that matters on each button. How they stand is up to the look. */
abstract class SkyMenu(screen: GeodeMenu, protected val found: Map<String, Int>) : PagePlan(screen) {
    override val away = buttons(found.values).filter { screen.stack(it).plainName != CLOSE }
    private val profile = note(PROFILES)?.let { "§7$it" }.orEmpty()
    private val level = lore("SkyBlock Leveling").firstNotNullOfOrNull { LEVEL.find(it) }?.groupValues?.get(1)

    /** Of a text such as `22/100 XP`. */
    private val share = note("SkyBlock Leveling")?.let { WAY.find(it) }?.destructured?.let { (now, next) ->
        ((readNumber(now) ?: return@let null) / (readNumber(next) ?: return@let null)).toFloat()
    }

    protected fun lore(slot: String) = found[slot]?.let { screen.stack(it).lore }.orEmpty()

    private fun note(slot: String) = found[slot]?.let { Notes.of(slot, screen.stack(it).lore) }

    /** Of the button; for pages that the menu of Hypixel does not have, what we know ourselves. */
    private fun note(entry: Button) = when {
        entry.slot == PROFILES -> null // It stands in the head.

        entry == STORAGE -> note(entry.slot) ?: free()
        else -> note(entry.slot)
    }

    private fun free() = StorageContents.shelves
        .filter { it.at == null }
        .takeIf { it.isNotEmpty() }
        ?.let { pages -> "${pages.sumOf { it.free }} free" }

    private fun picture(entry: Button): ItemStack {
        val own = Icons.of(entry.command)
        return found[entry.slot]?.takeIf { !GeodeTextures.has(own) }?.let(screen::stack) ?: own
    }

    /** What a click does where the menu has no slot for it. */
    private fun send(entry: Button): (() -> Unit)? =
        if (entry.slot in found) null else ({ Chats.send(entry.command) })

    protected fun StyledComponents.head(): Box {
        val level = level ?: return headline(TITLE, profile)
        return head(TITLE, profile, share ?: 0f, "§bLevel $level", Theme.aqua)
    }

    protected fun StyledComponents.buttons(title: String, entries: List<Button>, isBelow: Boolean = false) =
        list(title, entries.map { line(it, isBelow) })

    private fun StyledComponents.line(entry: Button, isBelow: Boolean) = line(
        picture(entry),
        LineText(entry.title, note = note(entry)?.let { "§7$it" }.orEmpty(), isBelow = isBelow),
        press = Press(slot = found[entry.slot], click = send(entry)),
    )

    /** All buttons as lines in four groups. */
    protected fun StyledComponents.listed() = lists(GROUPS.size, true).or(lists(GROUPS.size / 2, false))

    private fun StyledComponents.lists(wide: Int, isBelow: Boolean) =
        groups(head(), grid(GROUPS.map { (title, entries) -> buttons(title, entries, isBelow) }, wide, Space.APART))

    protected fun StyledComponents.signs(entries: List<Button>) =
        grid(entries.map { sign(picture(it), it.title, found[it.slot], send(it)) }, SIGNS)

    companion object {
        private const val TITLE = "SkyBlock"
        private const val PROFILES = "Profile Management"
        private const val CLOSE = "Close"
        private const val SIGNS = 7

        /** With fewer than these the menu is not the one that we know. */
        private const val LEAST = 8
        private val LEVEL by HypixelValues.pattern("items.skyblock_level")
        private val WAY = Regex("""([\d,.]+)/([\d,.]+)""")

        val STATS = Button("Stats", "Stats & Equipment", "/stats")
        val TRAVEL = Button("Fast travel", "Fast Travel", "/warp")
        val YOU = listOf(
            Button("Skills", "Your Skills", "/skills"),
            Button("Leveling", "SkyBlock Leveling", "/levels"),
            Button("HotM", "Heart of the Mountain", "/hotm"),
            Button("HotF", "Heart of the Forest", "/hotf"),
        )
        private val STORAGE = Button("Storage", "Storage", "/storage")
        val ITEMS = listOf(
            STORAGE,
            Button("Bags", "Your Bags", "/bags"),
            Button("Pets", "Pets", "/pets"),
            Button("Loadouts", "Loadouts", "/loadouts"),
            Button("Crafting", "Crafting Table", "/craft"),
        )
        val PROGRESS = listOf(
            Button("Collections", "Collections", "/collection"),
            Button("Recipes", "Recipe Book", "/recipes"),
        )
        val MORE = listOf(
            Button("Quests", "Quests & Chapters", "/quests"),
            Button("Calendar", "Calendar and Events", "/calendar"),
            Button("Garden", "", "/desk"),
            Button("Bank", "Personal Bank", "/bank"),
            Button("Profiles", PROFILES, "/profiles"),
            Button("Cookie", "Booster Cookie", "/boostercookie"),
            Button("Settings", "Settings", "/viewsettings"),
        )
        private val NAMES =
            (listOf(STATS, TRAVEL) + YOU + ITEMS + PROGRESS + MORE).map { it.slot }.filter(String::isNotEmpty)
        private val GROUPS = listOf(
            "You" to listOf(STATS) + YOU,
            "Items" to ITEMS,
            "Progress" to PROGRESS + MORE.take(3),
            "Account" to listOf(TRAVEL) + MORE.drop(3),
        )

        /** The look that you chose, or null when this is not the menu that we know. */
        fun of(screen: GeodeMenu, look: String): SkyMenu? {
            val found = (0 until screen.size).associateBy { screen.stack(it).plainName }.filterKeys { it in NAMES }
            if (screen.name != "SkyBlock Menu" || found.size < LEAST) return null
            return when (look) {
                "you" -> SkyYou(screen, found)
                "map" -> SkyMap(screen, found)
                "list" -> SkyList(screen, found)
                else -> SkyChest(screen, found)
            }
        }
    }
}
