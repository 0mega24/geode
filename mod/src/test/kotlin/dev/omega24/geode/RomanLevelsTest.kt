package dev.omega24.geode

import dev.omega24.geode.game.RomanLevels
import org.junit.jupiter.api.TestFactory
import kotlin.test.AfterTest

class RomanLevelsTest {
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
}
