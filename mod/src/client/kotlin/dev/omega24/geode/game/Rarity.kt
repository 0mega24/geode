package dev.omega24.geode.game

import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack

/** The rarity of a SkyBlock item. Hypixel writes it in the last lines of the lore, in [code] if we know that. */
enum class Rarity(val color: Int, val code: String?) {
    COMMON(0xC8C8CD, "§f"),
    UNCOMMON(0x5AE65A, "§a"),
    RARE(0x5A6EFF, "§9"),
    EPIC(0xBE50FF, "§5"),
    LEGENDARY(0xFFB032, "§6"),
    MYTHIC(0xFF82F0, "§d"),
    DIVINE(0x54DCEC, "§b"),
    SPECIAL(0xFF5050, "§c"),
    ULTIMATE(0xE0525C, null),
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
