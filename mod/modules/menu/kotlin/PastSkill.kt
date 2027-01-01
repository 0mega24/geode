package dev.omega24.geode.module.menu

import dev.omega24.geode.game.PetInfo
import dev.omega24.geode.game.Skills
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.game.roman
import net.minecraft.world.item.ItemStack

/** A skill that has more than the level in its name says. */
class PastSkill private constructor(private val name: String, private val written: String, real: Skills.SkillLevel) {
    private val level = real.level

    /** How far the next level is. */
    val share = real.percent / 100

    /** Its name with the level as [how] says. */
    fun title(how: String) = name.removeSuffix(written) + PetInfo.level("${roman(written) ?: written}", level, how)

    companion object {
        const val MENU = "Your Skills"
        private val NAME = Regex("""^(\w+) ([IVXL]+|\d+)$""")

        /** Null for one that is not past it, and when the player wants the level of Hypixel. */
        fun of(stack: ItemStack, how: String): PastSkill? {
            if (how == PetInfo.WRITTEN) return null
            val (skill, written) = NAME.find(stack.plainName)?.destructured ?: return null
            val real = Skills.past(skill, roman(written) ?: return null, stack.lore) ?: return null
            return PastSkill(stack.hoverName.coded, written, real)
        }
    }
}
