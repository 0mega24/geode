package dev.omega24.geode

import com.google.gson.JsonParser
import dev.omega24.geode.data.cropSteps
import dev.omega24.geode.data.levelSteps
import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.game.Capped
import dev.omega24.geode.game.MenuCounts
import dev.omega24.geode.game.Skills
import dev.omega24.geode.game.TrueLevels
import org.junit.jupiter.api.TestFactory
import java.io.File
import kotlin.math.roundToInt
import kotlin.test.AfterTest
import kotlin.test.BeforeTest

/** Menus as they are at the highest level and below it, with made-up amounts; the steps are those of the item data. */
class TrueLevelsTest {
    private class Entry(val menu: String, val name: String, vararg val lore: String) {
        override fun toString() = "$menu: $name, ${lore.last().trim()}"
    }

    private val levels = JsonParser
        .parseString(File("src/gametest/resources/neu.json").readText())
        .asJsonObject
        .let {
            levelSteps(it.getAsJsonObject("constants/leveling.json")) +
                cropSteps(it.getAsJsonObject("constants/garden.json"))
        }

    @BeforeTest
    fun `with item data`() {
        TrueLevels.levels = { levels }
    }

    @AfterTest
    fun `as it came`() {
        TrueLevels.levels = ::emptyMap
    }

    /**
     * The sums are those of the sources that `design/true-levels.md` of the docs names: what the highest level takes,
     * and then one step more, less one.
     */
    @TestFactory
    fun `a level goes on past the last step`() = table(
        ("Mining" to 111_672_425.0) gives 60,
        ("Mining" to AT_70) gives 70,
        ("Mining" to AT_70 + 13_599_999) gives 70,
        ("Mining" to AT_70 + 13_600_000) gives 71,
        ("Runecrafting" to 94_300.0) gives 25,
        ("Runecrafting" to 94_300.0 + 2 * 19_050 - 1) gives 26,
        ("Social" to 272_800.0 + 50_000) gives 26,
        ("Catacombs" to 569_809_639.0) gives 49,
        ("Catacombs" to 569_809_640.0) gives 50,
        ("Catacombs" to 769_809_640.0) gives 51,
        ("Mage" to 569_809_640.0 + 4_600_000_000) gives 73,
        ("Garden Level" to 0.0) gives 1,
        ("Garden Level" to 60_120.0) gives 15,
        ("Garden Level" to 325_396.0) gives 41,
        ("Nether Wart" to 60_655_230.0 + 2_399_999) gives 46,
        ("Nether Wart" to 60_655_230.0 + 2_400_000) gives 47,
    ) { (name, amount) -> TrueLevels.steps(name)!!.at(amount).level }

    @TestFactory
    fun `a level and a share are an amount, and back`() = table(
        ("Mining" to 62) gives (62 to 25),
        ("Mining" to 41) gives (41 to 25),
        ("Catacombs" to 53) gives (53 to 25),
        ("Garden Level" to 20) gives (20 to 25),
    ) { (name, level) ->
        val steps = TrueLevels.steps(name)!!
        steps.at(steps.amount(level, 0.25)).let { it.level to (it.share * 100).roundToInt() }
    }

    /** What the menu says is the level of the game; null where that is the true one. */
    @TestFactory
    fun `a menu tells more than the level it writes`() = table(
        Entry("Your Skills", "Alchemy L", MAX_SKILL, "      55,466,848.8") gives (Capped.SKILL to null),
        Entry("Your Skills", "Mining 60", MAX_SKILL, "     239,732,210.4") gives (Capped.SKILL to 71),
        Entry("Your Skills", "Foraging LIV", "Progress to Level LV: 146.5%", "  8,055,582.9/5.5M") gives
            (Capped.SKILL to 55),
        Entry("Your Skills", "Carpentry 40", "Progress to Level 41: 55%", "  1,264,508.7/2.3M") gives
            (Capped.SKILL to null),
        Entry("Your Skills", "Social XXV", MAX_SKILL, "     400,000") gives (Capped.SKILL to 27),
        Entry("Your Skills", "Mining LX", MAX_SKILL, "") gives null,
        Entry("Dungeoneering", "The Catacombs 50", MAX, "     1,234,567,890.1") gives (Capped.DUNGEON to 53),
        Entry("Dungeoneering", "The Catacombs 10", "Progress to Mastery 11: 79.5%", "   1,501.9/1.9k") gives
            (Capped.DUNGEON to null),
        Entry("Dungeoneering", "Mage L", MAX, "     777,777,777") gives (Capped.DUNGEON to 51),
        Entry("Dungeoneering", "Healer", "Progress to Level 1: 0%", "     0/50") gives (Capped.DUNGEON to null),
        Entry("Desk", "Garden Level XV", "Max level reached!", "     125,396") gives (Capped.GARDEN to 21),
        Entry("Desk", "Garden Level XIV", "Progress to Level XV: 85.2%", "   8,519/10k") gives
            (Capped.GARDEN to null),
        Entry("Crop Milestones", "Nether Wart 46", "Max tier reached!", "Total: 70,000,000") gives
            (Capped.GARDEN to 49),
        Entry("Farming Collections", "Nether Wart 11", "Total: 70,000,000") gives null,
        Entry("Your Skills", "Go Back", "To SkyBlock Menu") gives null,
        Entry("SkyBlock Menu", "Your Skills", "Skill Average: 50") gives null,
    ) { TrueLevels.read(it.menu, it.name, it.lore.toList())?.let { seen -> seen.kind to seen.past?.level } }

    /** A goal may ask for what is past the highest level. */
    @TestFactory
    fun `a goal counts the true level`() = table(
        Entry("Dungeoneering", "The Catacombs 50", MAX, "     1,234,567,890.1") gives
            MenuCounts.Shown("Catacombs", 53, 54),
        Entry("Desk", "Garden Level XV", MAX, "     125,396") gives MenuCounts.Shown("Garden Level", 21, 22),
        Entry("Crop Milestones", "Nether Wart 46", "Max tier reached!", "Total: 70,000,000") gives null,
    ) { MenuCounts.read(it.menu, it.name, it.lore.toList()) }

    /** Runecrafting needs the item data, and has the level of the tab list without it. */
    @TestFactory
    fun `the action bar with a skill of short steps`() = table(
        "+12 Runecrafting (150,000/0)" gives 27,
        "+12 Runecrafting (12.5%)" gives 25,
    ) { Skills.read(ActionBar.read(it).skill!!, 25)?.level }

    private companion object {
        const val MAX_SKILL = "Max Skill level reached!"
        const val MAX = "Max level reached!"
        val AT_70 = 111_672_425.0 + (1..10).sumOf { 7_000_000.0 + 600_000 * it }
    }
}
