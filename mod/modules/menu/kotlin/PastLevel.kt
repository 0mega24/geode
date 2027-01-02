package dev.omega24.geode.module.menu

import dev.omega24.geode.game.LevelWay
import dev.omega24.geode.game.TrueLevels
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.roman
import net.minecraft.world.item.ItemStack

/** A skill, a class, the garden or a crop that has more than the level in its name says: its [title] with both. */
class PastLevel private constructor(val title: String, val share: Float) {
    companion object {
        /** Null for one that is not past it, and when the player wants the level of Hypixel. */
        fun of(menu: String, stack: ItemStack): PastLevel? {
            val seen = TrueLevels.read(menu, stack) ?: return null
            val how = TrueLevels.way(seen.kind)
            val past = seen.past?.takeIf { how != LevelWay.WRITTEN } ?: return null
            val level = LevelWay.write("${roman(seen.written) ?: seen.written}", past.level, how)
            return PastLevel(stack.hoverName.coded.removeSuffix(seen.written) + level, past.share)
        }
    }
}
