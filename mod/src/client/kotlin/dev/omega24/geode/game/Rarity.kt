package dev.omega24.geode.game

import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack

/** The rarity of a SkyBlock item. Hypixel writes it in the last lines of the lore. */
enum class Rarity(val color: Int) {
    COMMON(0xC8C8CD),
    UNCOMMON(0x5AE65A),
    RARE(0x5A6EFF),
    EPIC(0xBE50FF),
    LEGENDARY(0xFFB032),
    MYTHIC(0xFF82F0),
    DIVINE(0x54DCEC),
    SPECIAL(0xFF5050),
    ULTIMATE(0xE0525C),
    ;

    companion object {
        private val LINE = Regex("""^(?:a )?(?:SHINY )?(?:VERY )?(${entries.joinToString("|")})\b""")

        fun of(stack: ItemStack) = stack
            .get(DataComponents.LORE)
            ?.lines()
            ?.asReversed()
            ?.firstNotNullOfOrNull { read(it.plain) }

        fun read(line: String) = LINE.find(line.trim())?.let { valueOf(it.groupValues[1]) }
    }
}
