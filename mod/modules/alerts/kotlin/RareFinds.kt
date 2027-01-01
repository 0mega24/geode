package dev.omega24.geode.module.alerts

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Message
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.hud.Thing

/**
 * What you got by luck in another way than a drop, such as an Enchanted Titanium from Compact, Pristine or a tree gift.
 * How rare it is stands in [rarity] and not in its colour: a Fairy Soul has that of a mythic item. Things that are
 * SPECIAL are not rare, they only stand beside the others.
 */
class RareFinds(private val rarity: (Thing) -> Rarity? = ::known) {
    /** An alert for each thing in this line that is at least as rare as [least]. */
    fun read(message: Message, least: String): List<String> {
        val lowest = Rarity.entries.find { it.name.lowercase() == least } ?: return emptyList()
        val (head, things) = find(message) ?: return emptyList()
        return things
            .filter { thing -> rarity(thing)?.let { it in lowest..Rarity.DIVINE } == true }
            .map { "$head! ${it.text}" }
    }

    private fun find(message: Message): Pair<String, List<Thing>>? {
        val coded = message.coded
        val plain = message.plain
        if (DROP in plain) return null
        REWARD.find(plain)?.destructured?.let { (word, found, gained) ->
            val things = Thing.all(coded, found + gained) ?: return null
            return coded.substringBefore(word.first()) + word to things
        }
        if (BONUS in plain) return Thing.read(coded.substringBeforeLast("("))?.let { GIFT to listOf(it) }
        if (GAINED !in plain) return null
        return GIFT to message.hover
            .orEmpty()
            .lines()
            .mapNotNull(Thing::read)
    }

    companion object {
        val LEAST = Kind.Choice(listOf("off", "rare", "epic", "legendary", "mythic"))
        private const val GIFT = "§2TREE GIFT"
        private val DROP by HypixelValues.pattern("chat.rare_drop")
        private val REWARD by HypixelValues.pattern("chat.reward")
        private val BONUS by HypixelValues.pattern("chat.gift_bonus")
        private val GAINED by HypixelValues.pattern("chat.gift_gained")

        private fun known(thing: Thing): Rarity? {
            val catalog = SkyItems.catalog ?: return null
            val id = listOf(thing.name, thing.key, "${thing.name} Gemstone").firstNotNullOfOrNull(catalog::idOf)
            return catalog.items[id ?: return null]?.rarity
        }
    }
}
