package dev.omega24.geode.module.outline

import dev.omega24.geode.core.log
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.FilledMenu
import dev.omega24.geode.game.TabList
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plain
import dev.omega24.geode.game.skyId
import dev.omega24.geode.game.uuid
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack

/**
 * Your Sweep with the axe in your hand. The tab list has it, but Hypixel cuts a full list off. Then the last total
 * counts that this island told: in the menu of your stats, or in chat with Sweep Details on.
 */
class Sweep {
    /** [rest] is all but the axe, so it stays right when you take another one. */
    private class Seen(val rest: Double, val armor: List<String>)

    private var seen: Seen? = null
    private var isOff = false
    private var waited = 0
    private val told = HashSet<String>()

    /** Another world: what was seen there says nothing here. */
    fun forget() {
        seen = null
        isOff = false
        waited = 0
    }

    /** The menu of your stats. A line through a stat says that it does nothing on this island. */
    fun menu(menu: FilledMenu, axe: ItemStack, armor: List<ItemStack>) {
        if (!STATS.matches(menu.title)) return
        val line = menu.slots
            .asSequence()
            .flatMap { it.get(DataComponents.LORE)?.lines().orEmpty() }
            .firstOrNull { MENU.containsMatchIn(it.plain) } ?: return
        isOff = line.toFlatList().any { it.style.isStrikethrough }
        if (isOff) seen = null else keep(MENU.find(line.plain), axe, armor)
    }

    fun chat(line: String, axe: ItemStack, armor: List<ItemStack>) = keep(CHAT.find(line), axe, armor)

    private fun keep(found: MatchResult?, axe: ItemStack, armor: List<ItemStack>) {
        val whole = found?.number() ?: return
        isOff = false
        seen = Seen(whole - of(axe), ids(armor))
    }

    /** Null when nobody told it. */
    fun now(tab: TabList, axe: ItemStack, armor: List<ItemStack>): Double? {
        val lines = tab.sections.asSequence().flatMap { it.lines }
        lines.firstNotNullOfOrNull { TAB.find(it.replace(CODES, ""))?.number() }?.let { return it }
        val last = seen ?: return null
        return if (last.armor == ids(armor)) last.rest + of(axe) else null
    }

    private fun ids(armor: List<ItemStack>) = armor.map { it.uuid.ifEmpty { it.skyId } }

    /** Says once on each island why nothing is lit. The tab list comes late, so not at once. */
    fun missing() {
        val island = Boards.place.island
        if (island.isEmpty() || ++waited < PATIENCE || !told.add(island)) return
        val why = if (isOff) "Sweep does nothing here" else "Sweep is not known. §fOpen /stats"
        log.info("No logs lit on {}: {}", island, why.replace(CODES, ""))
        Chats.tell("§7No logs lit: $why")
    }

    companion object {
        private val TAB by HypixelValues.pattern("tab_list.sweep")
        private val STATS by HypixelValues.pattern("menus.stats")
        private val MENU by HypixelValues.pattern("menus.sweep")
        private val CHAT by HypixelValues.pattern("chat.sweep")
        private val ITEM by HypixelValues.pattern("items.sweep")
        private val AXE by HypixelValues.pattern("items.axe")
        private val CODES = Regex("§.")

        /** Ticks with a log in front of you. */
        private const val PATIENCE = 40

        /** By name, because their lore has no Sweep; that they use yours is from SweepOverlay of Skyblocker (LGPL-3.0). */
        private val PLAIN = setOf("ROOKIE_AXE", "PROMISING_AXE", "SWEET_AXE", "EFFICIENT_AXE")

        private fun MatchResult.number() = groupValues[1].replace(",", "").toDoubleOrNull()

        /** What the axe itself adds. */
        private fun of(axe: ItemStack) =
            axe.takeIf(::isAxe)?.lore?.firstNotNullOfOrNull { ITEM.find(it)?.number() } ?: 0.0

        fun isAxe(stack: ItemStack) = stack.skyId in PLAIN || isAxe(stack.lore)

        /** The kind stands in the last line. */
        private fun isAxe(lore: List<String>) =
            AXE.containsMatchIn(lore.lastOrNull().orEmpty()) && lore.any(ITEM::containsMatchIn)
    }
}
