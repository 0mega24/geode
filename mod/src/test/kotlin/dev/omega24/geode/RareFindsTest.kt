package dev.omega24.geode

import dev.omega24.geode.core.plain
import dev.omega24.geode.game.Message
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.module.alerts.RareFinds
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** All lines are from recorded chat, and the rarities are those of the items. */
class RareFindsTest {
    private val finds = RareFinds { RARITIES[it.key] }

    private fun read(line: String, least: String, hover: String? = null): List<String> {
        val text = Component.literal(line)
        if (hover != null) text.withStyle { it.withHoverEvent(HoverEvent.ShowText(Component.literal(hover))) }
        return finds.read(Message(text), least).map { it.plain }
    }

    @TestFactory
    fun `a find is an alert when it is epic or more`() = table(
        "§b§lCOMPACT! §fYou found an §5Enchanted Titanium§f!" gives listOf("COMPACT! Enchanted Titanium"),
        "§b§lCOMPACT! §fYou found an §9Enchanted Mithril§f!" gives emptyList(),
        "§d§lPRISTINE! §fYou found §a\uE010 Flawed Ruby Gemstone §8x11§f!" gives emptyList(),
        "§d§lSOUL! §fYou found a §dFairy Soul§f!" gives emptyList(),
        "§b§lEXTRA! §f+1 North Star" gives emptyList(),
        "§6§lRARE DROP! §5Enchanted Titanium §b(+208% ✯ Magic Find)" gives emptyList(),
        "                          §aStretching Sticks §7(10%)" gives emptyList(),
        "                          §5Enchanted Titanium §7(1%)" gives listOf("TREE GIFT! Enchanted Titanium"),
        "§aSomebody§f: COMPACT! You found an Enchanted Titanium!" gives emptyList(),
    ) { read(it, "epic") }

    @TestFactory
    fun `you choose from which rarity`() = table(
        "off" gives emptyList(),
        "rare" gives listOf("COMPACT! Enchanted Mithril"),
        "legendary" gives emptyList(),
    ) { read("§b§lCOMPACT! §fYou found an §9Enchanted Mithril§f!", it) }

    @Test
    fun `the things of a tree gift stand in its hover`() {
        val hover = "§dForest Essence §8x6\n§3Foraging Experience §8x300\n§5Enchanted Titanium §8x2"
        assertEquals(
            listOf("TREE GIFT! Enchanted Titanium x2"),
            read("                       §e+3 rewards gained! §8(hover)", "epic", hover),
        )
    }

    private companion object {
        val RARITIES = mapOf(
            "Enchanted Titanium" to Rarity.EPIC,
            "Enchanted Mithril" to Rarity.RARE,
            "Flawed Ruby" to Rarity.UNCOMMON,
            "Stretching Stick" to Rarity.UNCOMMON,
            "North Star" to Rarity.SPECIAL,
        )
    }
}
