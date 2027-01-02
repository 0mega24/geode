package dev.omega24.geode

import dev.omega24.geode.core.unbroken
import org.junit.jupiter.api.TestFactory

/** As Hypixel writes it, each line in quotes, and how it reads on a card of ours. */
class SentencesTest {
    @TestFactory
    fun `a sentence is whole again, and a list stays a list`() = table(
        "§7Every SkyBlock day, you receive a|§7random buff while on any §6Mining|§6Island§7." gives
            "§7Every SkyBlock day, you receive a §7random buff while on any §6Mining §6Island§7.",
        "Possible Buffs| ■ Gain +15% more Powder|while mining.| ■ -20% Pickaxe|Ability cooldowns." gives
            "Possible Buffs| ■ Gain +15% more Powder while mining.| ■ -20% Pickaxe Ability cooldowns.",
        "Grants +6 Fishing Speed and|+1.2 Sea Creature Chance" gives
            "Grants +6 Fishing Speed and +1.2 Sea Creature Chance",
        "Rewards|+3 Token of the Mountain|+1 Forge Slot" gives "Rewards|+3 Token of the Mountain|+1 Forge Slot",
        "Cost|1 Token of the Mountain||Requires Old-School" gives "Cost|1 Token of the Mountain||Requires Old-School",
        "ENABLED|Right-click to disable!|Left-click to upgrade!" gives
            "ENABLED|Right-click to disable!|Left-click to upgrade!",
        "Glacite Walker Slayer|Slay 50 Glacite Walkers." gives "Glacite Walker Slayer|Slay 50 Glacite Walkers.",
        "Mithril: +5,000 Mithril Powder|Glacite: +5,000 Glacite Powder" gives
            "Mithril: +5,000 Mithril Powder|Glacite: +5,000 Glacite Powder",
        "  Jade ✖ Not Found|  Amber ✖ Not Found" gives "  Jade ✖ Not Found|  Amber ✖ Not Found",
    ) { unbroken(it.split('|')).joinToString("|") }
}
