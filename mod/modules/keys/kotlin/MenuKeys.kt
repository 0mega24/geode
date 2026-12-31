package dev.omega24.geode.module.keys

import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.MenuKey
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.OwnSlots
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.item.ItemStack

/**
 * Keys in the menus of pets, sets and loadouts. After PetKeybinds and its like of Odin (BSD-3). The game never gets them
 * there, also when there is nothing to do: it would swap what is under the mouse.
 */
internal fun Scope.menuKeys(picks: () -> String, pages: () -> String, off: () -> String) {
    Menus.key.listen { press ->
        val list = Rack.entries.firstOrNull { it.title.containsMatchIn(press.menu) } ?: return@listen
        val screen = Minecraft.getInstance().gui.screen()
        val items = (screen as? AbstractContainerScreen<*>)
            ?.menu
            ?.slots
            .orEmpty()
            .take(54)
            .map { it.item }
        val (pick, turn, bare) = listOf(picks, pages, off).map { it().toKeys() }
        if (press.key !in pick + turn + bare) return@listen
        press.isUsed = true
        list.slot(press, items, (screen as? OwnSlots)?.order, pick, turn, bare)?.let(Menus::click)
    }
}

private fun String.toKeys() = split(' ').filter(String::isNotEmpty).map { Binds.keys(it).first }

private enum class Rack(title: HypixelValues.Live<Regex>, val before: Int, val next: Int, val slots: List<Int>) {
    PETS(HypixelValues.pattern("menus.pets"), 45, 53, (10..43).toList()),
    SETS(HypixelValues.pattern("menus.sets"), 45, 53, (36..44).toList()),
    LOADOUTS(HypixelValues.pattern("menus.loadouts"), 17, 44, listOf(0, 9, 18, 27).flatMap { (14 + it)..(16 + it) }),
    ;

    val title by title

    /** The slot that the key stands for. What you wear already stays on: a second press would take it off. */
    fun slot(
        press: MenuKey,
        items: List<ItemStack>,
        order: List<Int>?,
        picks: List<String>,
        pages: List<String>,
        off: List<String>,
    ): Int? {
        fun isWorn(slot: Int) = items[slot].let { MenuItemState.of(it.plainName, it.lore) } == MenuItemState.CHOSEN
        val choices = if (this == PETS) slots.filter { "[Lvl " in items[it].plainName } else slots
        return when (press.key) {
            in picks -> (order ?: choices).getOrNull(picks.indexOf(press.key))?.takeUnless(::isWorn)
            in off -> choices.firstOrNull(::isWorn)
            in pages -> (if (press.key == pages.first()) before else next).takeIf { "Page" in items[it].plainName }
            else -> null
        }
    }
}
