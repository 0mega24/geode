package dev.omega24.geode

import dev.omega24.geode.game.RomanLevels
import dev.omega24.geode.game.Skills
import org.junit.jupiter.api.TestFactory
import kotlin.test.AfterTest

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
        " - Barbarian Duke X (III)" gives " - Barbarian Duke X (III)",
        "X Rift-Transferable X" gives "X Rift-Transferable X",
        "Abiphone XII Mega" gives "Abiphone XII Mega",
    ) {
        RomanLevels.isNumber = true
        RomanLevels.inNumbers(it)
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
