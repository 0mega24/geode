package dev.omega24.geode.module.goal

import dev.omega24.geode.core.readNumber
import dev.omega24.geode.core.withoutSign
import dev.omega24.geode.data.Catalog
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.GoalKind
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.Slayers
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.game.skyId
import net.minecraft.world.item.ItemStack

/** What a thing in a menu stands for as a goal. The price of a perk is an idea of NotEnoughUpdates. */
object Pointed {
    private val PRICE by HypixelValues.pattern("items.price")

    /**
     * Takes the goal away when it is there, and says in the chat which one it was. Null for a thing that is no goal. Another
     * price for the same powder is a new goal, not the end of the old one.
     */
    fun turn(stack: ItemStack): String? {
        val lore = stack.lore.takeIf { stack.skyId.isEmpty() }.orEmpty()
        val (name, amount) = price(lore)
            ?: level(lore)
            ?: (name(stack) ?: return null) to null
        val old = Goals.find(name)
        if (old != null && (amount == null || amount == old.amount)) {
            Goals.remove(old)
            return "§7Removed goal: §f$old"
        }
        val new = Goal(name, amount ?: Goals.start(name, GoalKind.ITEM))
        Goals.add(new)
        return "§aAdded goal: §f$new"
    }

    /** What a perk costs, if that is something that goals count. */
    fun price(lore: List<String>): Pair<String, Long>? = lore.firstNotNullOfOrNull { line ->
        val (count, coin) = PRICE.find(line.trim())?.destructured ?: return@firstNotNullOfOrNull null
        val name = GoalKind.entries.flatMap { it.names }.firstOrNull { it.equals(coin, ignoreCase = true) }
        name?.let { it to (readNumber(count)?.toLong() ?: 0) }
    }

    /** The next level of a slayer; null for one that has them all. */
    fun level(lore: List<String>): Pair<String, Long>? =
        Slayers
            .menuLevel(lore)
            ?.let { (name, now) -> Goal(name, now + 1) }
            ?.takeIf(Goals::canReach)
            ?.run { item to amount }

    /** An item, or what only has its name, such as one that the museum does not have yet. */
    private fun name(stack: ItemStack): String? {
        val catalog = SkyItems.catalog ?: return stack.plainName.withoutSign.takeIf { stack.skyId.isNotEmpty() }
        val id = SkyItems.id(stack).ifEmpty { catalog.idOf(stack.plainName) ?: return null }
        return name(catalog, id) ?: stack.plainName.withoutSign.takeIf { stack.skyId.isNotEmpty() }
    }

    private fun name(catalog: Catalog, id: String) = catalog.items[id]?.let(catalog::nameOf)
}
