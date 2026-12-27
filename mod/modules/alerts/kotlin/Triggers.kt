package dev.omega24.geode.module.alerts

import dev.omega24.geode.game.Weight

/** What in the chat raises an alert, and what the alert says. The first group of [pattern] is `$1`. */
class Trigger(
    val key: String,
    val title: String,
    pattern: String,
    private val text: String,
    val weight: Weight = Weight.BIG,
) {
    private val pattern = Regex(pattern)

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
            Trigger("ability", "Pickaxe ability ready", """^(.+) is now available!$""", "§6$1 §aready", Weight.SMALL),
            Trigger("commission", "Commission complete", """^(.+) Commission Complete!""", "§a$1 §edone"),
            Trigger(
                "rareDrop",
                "Rare drops",
                """^(?:RARE|VERY RARE|CRAZY RARE|INSANE|PRAY TO RNGESUS) DROP! """,
                Trigger.WHOLE,
            ),
            Trigger("miniboss", "Slayer miniboss", """^MINIBOSS! An? (.+) spawned!$""", "§c$1"),
            Trigger("boss", "Your slayer boss", """^SLAYER BOSS! The \W*(.+) spawned!$""", "§4$1"),
            Trigger(
                "stash",
                "Inventory full",
                """^One or more items didn't fit in your inventory""",
                "§cInventory full",
            ),
            Trigger(
                "traps",
                "A hunting trap caught something",
                """^HUNT - (\d+) of your Hunting Traps caught""",
                "§a$1 traps caught something",
                Weight.SMALL,
            ),
            Trigger("worm", "Worm or Scatha", """^You hear the sound of something approaching""", "§eA worm is near"),
            Trigger("goblin", "Golden Goblin", """^A Golden Goblin has spawned!$""", "§6Golden Goblin"),
            Trigger(
                "event",
                "A mining event starts",
                """The (.+) event starts in \d+ seconds!""",
                "§b$1 §estarts soon",
                Weight.SMALL,
            ),
            Trigger(
                "expresso",
                "Don Expresso is full",
                """^\[NPC] Don Expresso: I DON'T FEEL SO GOOD""",
                "§6Don Expresso §eis full",
                Weight.SMALL,
            ),
            Trigger(
                "raffle",
                "The raffle closes",
                """^RAFFLE CLOSING! in (\d+) seconds""",
                "§6Raffle closes in $1s",
                Weight.SMALL,
            ),
            Trigger("mineshaft", "Glacite Mineshaft", """^WOW! You found a Glacite Mineshaft portal!""", "§bMineshaft"),
            Trigger(
                "legendaryCreature",
                "Rare sea creature",
                """^(?:The Sea Emperor arises from the depths\.*|What is this creature!\?|Hide no longer, a Great White Shark .+|WOAH! A Plhlegblast appeared\.|Thunder .+|Lord Jawbus .+)$""",
                "§6Rare sea creature",
            ),
            Trigger("firesale", "Fire sale starts", """FIRE SALE""", "§cFire sale", Weight.OFF),
        )
}
