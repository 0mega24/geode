package dev.omega24.geode.module.menu

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Icon
import dev.omega24.geode.ui.components.Face
import dev.omega24.geode.ui.components.PageButton
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/**
 * What stands in the foot of a page: the buttons of the chest in some slots, then ours. They have one order on all
 * pages, and no two of them look alike.
 */
object FootButtons {
    private val NAVIGATION by HypixelValues.pattern("menus.navigation")

    /** What leads through the menus comes first, in this order. Hypixel has one arrow for nearly all of it. */
    private val ORDER = linkedMapOf(
        "Go Back" to null,
        "Close" to null,
        "First Page" to Icon("#..#", "#.##", "###.", "##..", "###.", "#.##", "#..#"),
        "Previous Page" to Icon("...##", "..##.", ".##..", "##...", ".##..", "..##.", "...##"),
        "Next Page" to Icon("##...", ".##..", "..##.", "...##", "..##.", ".##..", "##..."),
        "Last Page" to Icon("#..#", "##.#", ".###", "..##", ".###", "##.#", "#..#"),
        "Scroll Up" to Icon("...#...", "..###..", ".##.##.", "##...##", "#.....#"),
        "Scroll Down" to Icon("#.....#", "##...##", ".##.##.", "..###..", "...#..."),
    )
    private val WORDS = ORDER.keys.toList()

    /** Another picture for one that looks like its neighbour or is only a dot, by the end or the start of its name. */
    private val OTHERS = mapOf(
        "Crystals" to Items.AMETHYST_SHARD,
        "RNG Meter" to Items.RABBIT_FOOT,
        "Pet Slots" to Items.LEAD,
        "Reset" to Items.TNT,
        "visibility" to Items.SPYGLASS,
    )

    fun of(screen: GeodeMenu, slots: List<Int>, own: List<PageButton>): List<PageButton> {
        val theirs = slots.filter { isButton(screen.stack(it)) }.map { slot ->
            val stack = screen.stack(slot)
            PageButton(Face(stack, ORDER[word(stack.plainName)]), stack.plainName, slot = slot)
        }
        val all = theirs.sortedBy { WORDS.indexOf(word(it.title)).takeIf { at -> at >= 0 } ?: WORDS.size } + own
        return all
            .eachAlike { _, button -> other(button)?.let { button.with(it) } ?: button }
            .map { if (it.face.stack.item === Items.STONE_BUTTON) it.with(other(it) ?: it.face.stack) else it }
            .eachAlike { i, button -> button.with(button.face.stack, "${i + 1}") }
    }

    fun isButton(stack: ItemStack) = !stack.isEmpty && !Outfits.isPane(stack) && !GeodeMenu.isFiller(stack)

    private fun word(title: String) = NAVIGATION.matchEntire(title)?.groupValues?.get(1)

    /** All of them, with what [change] makes of those that have the picture of another one. */
    private fun List<PageButton>.eachAlike(change: (Int, PageButton) -> PageButton): List<PageButton> {
        val alike = filter { it.face.sign == null }.groupBy { look(it.face.stack) }
        return map { button ->
            val same = alike[look(button.face.stack)].orEmpty()
            val i = same.indexOf(button)
            if (i < 0 || same.size == 1) button else change(i, button)
        }
    }

    private fun look(stack: ItemStack) = listOf(
        stack.item,
        stack.get(DataComponents.PROFILE),
        stack.get(DataComponents.ITEM_MODEL),
        stack.get(DataComponents.CUSTOM_MODEL_DATA),
    )

    private fun other(button: PageButton) = OTHERS.entries
        .firstOrNull { (words) -> button.title.endsWith(words) || button.title.startsWith("$words ") }
        ?.let { ItemStack(it.value) }

    private fun PageButton.with(stack: ItemStack, mark: String = "") =
        PageButton(Face(stack, face.sign, mark), title, isChosen, click, slot)
}
