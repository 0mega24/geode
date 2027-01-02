package dev.omega24.geode

import dev.omega24.geode.game.AsWritten
import dev.omega24.geode.game.RomanLevels
import dev.omega24.geode.game.Skills
import dev.omega24.geode.game.TextReplacements
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import org.junit.jupiter.api.TestFactory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RomanLevelsTest {
    private class Skill(val name: String, val level: Int, vararg val lore: String) {
        override fun toString() = "$name $level, ${lore.last().trim()}"
    }

    @AfterTest
    fun `as it came`() {
        RomanLevels.isNumber = false
    }

    @TestFactory
    fun `a level is a number, and what is no level stays`() = table(
        "§aMining LX" gives "§aMining 60",
        "Level XXXIV Rewards:" gives "Level 34 Rewards:",
        "§9Efficiency X§9, §9Ender Slayer §6VII§9," gives "§9Efficiency 10§9, §9Ender Slayer §67§9,",
        "Absorption IV (3:00)" gives "Absorption 4 (3:00)",
        "Consume to gain Speed I for 60s." gives "Consume to gain Speed 1 for 60s.",
        "from Tier XI to Tier XII." gives "from Tier 11 to Tier 12.",
        "§eSlimeball §8VII➜§eVIII" gives "§eSlimeball §87➜§e8",
        "Inkling III ➡ IV" gives "Inkling 3 ➡ 4",
        "§8CXIX§8➡§e§eCXXIV" gives "§8119§8➡§e§e124",
        "✧ As I see it, yes." gives "✧ As I see it, yes.",
        " - Barbarian Duke X (III)" gives " - Barbarian Duke X (3)",
        "Euclid's Wheat Sickle Mk. III" gives "Euclid's Wheat Sickle Mk. 3",
        "Garden Level: XIV (78.9%)" gives "Garden Level: 14 (78.9%)",
        "Thought I heard something..." gives "Thought I heard something...",
        "X Rift-Transferable X" gives "X Rift-Transferable X",
        "Abiphone XII Mega" gives "Abiphone XII Mega",
    ) {
        RomanLevels.isNumber = true
        RomanLevels.inNumbers(it)
    }

    /** All of the item data of NotEnoughUpdates with a numeral in the name, as of 1 January 2027. */
    @Test
    fun `of all items only these keep a numeral, which is a name there`() {
        RomanLevels.isNumber = true
        val numeral = Regex("(?<![\\w'’.-])[IVXLC]+(?![\\w'’.-])")
        val all = javaClass
            .getResource("/roman-names.txt")!!
            .readText()
            .trim()
            .lines()
        val kept = all.filter { numeral.containsMatchIn(RomanLevels.inNumbers(it)) }
        val names = Regex("Abiphone|AquaMaster|Barbarian Duke|Jasper Drill|Goldsworth|^X$|^X PEDESTAL$")
        assertTrue(all.size > 1300, "only ${all.size} names")
        assertEquals(emptyList(), kept.filterNot(names::containsMatchIn))
    }

    @TestFactory
    fun `what is drawn has numbers in the colours of the letters, and words of a player stay`() = table(
        "§aMining §6LX §7of" gives "|green|Mining |gold|60 |gray|of",
        "Inventory of Village" gives "Inventory of Village",
    ) { coded ->
        RomanLevels.isNumber = true
        val text = Component.literal(coded).visualOrderText
        assertEquals(seen(text), seen(TextReplacements.change(AsWritten(text))))
        seen(TextReplacements.change(text))
    }

    private fun seen(text: FormattedCharSequence) = buildString {
        var last = Style.EMPTY
        text.accept { _, style, code ->
            if (style != last) append("|${style.color}|")
            last = style
            appendCodePoint(code)
            true
        }
    }

    /** The menu has all the experience at the highest level, as SkyHanni reads it, and below that what is past a level. */
    @TestFactory
    fun `a skill with more than its level says`() = table(
        Skill("Alchemy", 50, "Max Skill level reached!", "      55,466,848.8") gives null,
        Skill("Mining", 60, "Max Skill level reached!", "     239,732,210.4") gives 71,
        Skill("Foraging", 54, "Progress to Level LV: 146.5%", "     8,055,582.9/5.5M") gives 55,
        Skill("Carpentry", 40, "Progress to Level XLI: 55%", "     1,264,508.7/2.3M") gives null,
        Skill("Social", 25, "Max Skill level reached!", "     900,000,000") gives null,
        Skill("Mining", 60, "Max Skill level reached!", "") gives null,
    ) { Skills.past(it.name, it.level, it.lore.toList())?.level }
}
