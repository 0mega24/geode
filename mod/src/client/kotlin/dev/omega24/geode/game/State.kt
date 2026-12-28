package dev.omega24.geode.game

import net.minecraft.world.item.ItemStack

/** What the text of a thing in a menu says about it. The first that fits wins, so what waits for you comes first. */
enum class State(private val pattern: Regex) {
    CLAIM(
        Regex(
            """^(?:Click to claim.*|Click to collect!|.*Quest Complete!""" +
                """|Click to view rewards! \(\d+ unclaimed\))$""",
        ),
    ),
    DONE(
        Regex(
            """^(?:COMPLETED!?|CLAIMED!?|MAXED OUT!.*|MAX LEVEL|Max \w+ (?:level )?reached!|Attribute Maxed!""" +
                """|All rewards claimed!|Total Progress: 100%|You have already claimed .*)$""",
        ),
    ),
    CHOSEN(
        Regex(
            """^(?:SELECTED|EQUIPPED|Currently selected!|Power is selected!""" +
                """|Slot \d+: Equipped|Click to despawn!)$""",
        ),
    ),
    LOCKED(Regex("""^(?:LOCKED|Locked|Warp not unlocked!|Recipe not unlocked!|Not released yet!)$""")),
    NEW(Regex("""^.+ NEW!?$""")),
    ;

    companion object {
        fun of(name: String, lore: List<String>): State? {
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
