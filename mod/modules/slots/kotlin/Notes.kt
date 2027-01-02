package dev.omega24.geode.module.slots

import dev.omega24.geode.core.readNumber
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.LevelWay
import dev.omega24.geode.game.TrueLevels
import dev.omega24.geode.game.hidden
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.game.roman
import dev.omega24.geode.game.short
import dev.omega24.geode.game.skyId
import net.minecraft.world.item.ItemStack
import java.util.Locale

/** A short text on an item. [isDone] is for what cannot go higher. */
data class Note(val text: String, val isDone: Boolean = false, val isLow: Boolean = true)

/** What stands on which item, after the slot text of Skyblocker (LGPL-3.0). The first rule that fits wins. */
object Notes {
    private class Rule(val menu: Regex?, val read: (ItemStack) -> Note?)

    private fun rule(menu: String? = null, read: (ItemStack) -> Note?) = Rule(menu?.let(::Regex), read)

    fun of(menu: String, stack: ItemStack): Note? =
        past(menu, stack)
            ?: RULES.firstNotNullOfOrNull { if (it.menu?.containsMatchIn(menu) == false) null else it.read(stack) }

    /** A level past the highest one. There is no room for both. */
    private fun past(menu: String, stack: ItemStack): Note? {
        val seen = TrueLevels.read(menu, stack)?.takeIf { TrueLevels.way(it.kind) != LevelWay.WRITTEN }
        return seen?.past?.let { Note("${it.level}", seen.isMost) }
    }

    private val PET by HypixelValues.pattern("items.pet_or_equip")
    private val TIER = Regex("""^[\w '-]+ ([IVXLCDM]+|\d+)(?: ✯)?$""")
    private val PERK by HypixelValues.pattern("items.perk_note")
    private val ESSENCE by HypixelValues.pattern("items.essence")
    private val SPEED by HypixelValues.pattern("items.speed_cap")
    private val BONUS by HypixelValues.pattern("items.bonus")

    /** `3,776` would lie over the next slot. */
    private fun brief(number: String) =
        readNumber(number)?.takeIf { it >= 1000 }?.let { value ->
            if (value < 10_000) "%.1fk".format(Locale.ROOT, value / 1000).replace(".0k", "k") else short(value)
        } ?: number

    private val CLASS = Regex("""^\[Lvl (\d+)]""")

    private fun level(text: String, isDone: Boolean = false) =
        TIER.find(text)?.let { roman(it.groupValues[1]) }?.let { Note("$it", isDone) }

    private fun pet(text: String): Note? {
        val (level, name) = PET.find(text)?.destructured ?: return null
        val most = if ("Dragon" in name && "Ender Dragon" !in name) "200" else "100"
        return if (level == most) null else Note(level, isLow = false)
    }

    private val RULES = listOf(
        rule("""(?:Bestiary|Fishing) ➜""") { stack ->
            level(stack.plainName, stack.lore.any { "Overall Progress: 100%" in it })
        },
        rule("""^\w+ Collections?""") { stack ->
            if (stack.lore.none { "Progress to " in it || "Collected: " in it }) {
                null
            } else {
                level(stack.plainName, stack.lore.none { "Progress to " in it })
            }
        },
        rule("^Crop Milestones") { stack ->
            level(stack.plainName, stack.lore.any { "Max tier reached!" in it })
        },
        rule("^Your Skills") { stack ->
            if (stack.plainName == "Dungeoneering") {
                null
            } else {
                level(stack.plainName, stack.lore.any { "Max Skill level reached!" in it })
            }
        },
        rule("^Dungeoneering") { level(it.plainName) },
        rule("^(?:Dungeon Classes|Ready Up)") { stack ->
            CLASS.find(stack.plainName)?.let { Note(it.groupValues[1]) }
        },
        rule("^Heart of the (?:Mountain|Forest)$") { stack ->
            stack.lore
                .firstOrNull()
                ?.let(PERK::find)
                ?.let { Note(it.groupValues[1], it.groupValues[2].isEmpty()) }
        },
        rule("Essence") { stack ->
            stack.lore.firstNotNullOfOrNull(ESSENCE::find)?.let {
                readNumber(it.groupValues[1])?.let { count -> Note(short(count)) }
            }
        },
        rule("Choose Pet$") { stack ->
            if ("Except if:" in stack.lore) null else stack.lore.firstNotNullOfOrNull { pet(it) }
        },
        rule { stack -> if (stack.skyId == "PET" || "[Lvl" in stack.plainName) pet(stack.plainName) else null },
        rule { stack -> if (" Minion " in stack.plainName) level(stack.plainName)?.copy(isLow = false) else null },
        rule { stack ->
            val levels = if (stack.skyId == "ENCHANTED_BOOK") stack.hidden?.getCompoundOrEmpty("enchantments") else null
            // Several enchants have no one level.
            levels?.keySet()?.singleOrNull()?.let { Note("${levels.getIntOr(it, 0)}") }
        },
        rule { stack ->
            stack.hidden
                ?.getIntOr("potion_level", 0)
                ?.takeIf { it > 0 }
                ?.let { Note("$it") }
        },
        rule { stack ->
            stack.hidden
                ?.getIntOr("new_years_cake", 0)
                ?.takeIf { it > 0 }
                ?.let { Note("$it") }
        },
        rule { stack ->
            if (stack.skyId != "PREHISTORIC_EGG") return@rule null
            Note(brief("${stack.hidden?.getIntOr("blocks_walked", 0) ?: 0}"))
        },
        rule { stack ->
            if (stack.skyId != "RANCHERS_BOOTS") return@rule null
            stack.lore.firstNotNullOfOrNull(SPEED::find)?.let {
                Note(it.groupValues[2].ifEmpty { it.groupValues[1] })
            }
        },
        rule { stack -> stack.lore.firstNotNullOfOrNull(BONUS::find)?.let { Note(brief(it.groupValues[1])) } },
    )
}
