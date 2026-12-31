package dev.omega24.geode.game

import dev.omega24.geode.data.HypixelValues
import net.minecraft.world.item.ItemStack

/** What the text of a thing in a menu says about it. The first that fits wins, so what waits for you comes first. */
enum class MenuItemState(pattern: HypixelValues.Live<Regex>) {
    CLAIM(HypixelValues.pattern("items.claim")),
    DONE(HypixelValues.pattern("items.done")),
    CHOSEN(HypixelValues.pattern("items.chosen")),
    LOCKED(HypixelValues.pattern("items.locked")),
    NEW(HypixelValues.pattern("items.new")),
    ;

    private val pattern by pattern

    companion object {
        fun of(name: String, lore: List<String>): MenuItemState? {
            // The button of the pets tells that the pet you chose has its last level; the button itself is not done.
            if (lore.any { it.trim().startsWith("Selected pet:") }) return null
            val lines = lore.map(String::trim)
            return entries.firstOrNull { state ->
                // The wardrobe says it in the name: `Slot 7: Equipped`.
                val isInName = (state == NEW || state == CHOSEN) && state.pattern.matches(name)
                isInName || (state != NEW && lines.any(state.pattern::matches))
            }
        }

        fun of(stack: ItemStack) = of(stack.plainName, stack.lore)
    }
}
