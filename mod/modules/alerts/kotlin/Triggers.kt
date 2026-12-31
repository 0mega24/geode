package dev.omega24.geode.module.alerts

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Weight

/** What in the chat raises an alert, and what the alert says. The first group of [pattern] is `$1`. */
class Trigger(
    val key: String,
    val title: String,
    pattern: HypixelValues.Live<Regex>,
    private val text: String,
    val weight: Weight = Weight.BIG,
) {
    private val pattern by pattern

    fun read(coded: String, plain: String): String? {
        val found = pattern.find(plain.trim()) ?: return null
        if (text == WHOLE) return coded.trim()
        return found.groupValues.drop(1).foldIndexed(text) { i, out, value -> out.replace("$${i + 1}", value) }
    }

    companion object {
        /** The message itself, with its colours. */
        const val WHOLE = ""
    }
}

/** Texts as recorded, or as in SkyHanni (LGPL-2.1) and Skyblocker (LGPL-3.0) for what was not recorded yet. */
object Triggers {
    val CHAT =
        listOf(
            Trigger(
                "ability",
                "Pickaxe ability ready",
                HypixelValues.pattern("abilities.ready"),
                "§6$1 §aready",
                Weight.SMALL,
            ),
            Trigger(
                "commission",
                "Commission complete",
                HypixelValues.pattern("mining.commission_done"),
                "§a$1 §edone",
            ),
            Trigger(
                "rareDrop",
                "Rare drops",
                HypixelValues.pattern("chat.rare_drop"),
                Trigger.WHOLE,
            ),
            Trigger("miniboss", "Slayer miniboss", HypixelValues.pattern("slayer.miniboss"), "§c$1"),
            Trigger("boss", "Your slayer boss", HypixelValues.pattern("slayer.boss"), "§4$1"),
            Trigger(
                "stash",
                "Inventory full",
                HypixelValues.pattern("chat.inventory_full"),
                "§cInventory full",
            ),
            Trigger(
                "traps",
                "A hunting trap caught something",
                HypixelValues.pattern("hunting.traps_caught"),
                "§a$1 traps caught something",
                Weight.SMALL,
            ),
            Trigger("worm", "Worm or Scatha", HypixelValues.pattern("mining.worm"), "§eA worm is near"),
            Trigger("goblin", "Golden Goblin", HypixelValues.pattern("mining.golden_goblin"), "§6Golden Goblin"),
            Trigger(
                "event",
                "A mining event starts",
                HypixelValues.pattern("mining.event_starts"),
                "§b$1 §estarts soon",
                // The card of the island events counts down to it.
                Weight.OFF,
            ),
            Trigger(
                "expresso",
                "Don Expresso is full",
                HypixelValues.pattern("mining.expresso_full"),
                "§6Don Expresso §eis full",
                Weight.SMALL,
            ),
            Trigger(
                "raffle",
                "The raffle closes",
                HypixelValues.pattern("mining.raffle_closes"),
                "§6Raffle closes in $1s",
                Weight.SMALL,
            ),
            Trigger("mineshaft", "Glacite Mineshaft", HypixelValues.pattern("mining.mineshaft"), "§bMineshaft"),
            Trigger(
                "legendaryCreature",
                "Rare sea creature",
                HypixelValues.pattern("fishing.rare_creature"),
                "§6Rare sea creature",
            ),
            Trigger("firesale", "Fire sale starts", HypixelValues.pattern("chat.fire_sale"), "§cFire sale", Weight.OFF),
        )
}
