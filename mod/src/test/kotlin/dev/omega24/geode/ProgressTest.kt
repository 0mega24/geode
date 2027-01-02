package dev.omega24.geode

import com.google.gson.JsonParser
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.NameLists
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.GoalKind
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.MenuCounts
import dev.omega24.geode.game.MenuCounts.Shown
import dev.omega24.geode.game.Progress
import dev.omega24.geode.game.Slayers
import dev.omega24.geode.game.TabList
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** Menus and lines as recorded, with other numbers; the bestiary and the trophy fish as SkyHanni reads them. */
class ProgressTest {
    private class Entry(val menu: String, val name: String, vararg val lore: String)

    private fun heart(tier: Int, vararg lore: String) = Entry("Heart of the Mountain", "Tier $tier", *lore)

    private val garden = Entry("Desk", "Garden Level XIV", "", "Progress to Level XV: 12.3%", "       1,234/10k")
    private val museum = Entry("Your Museum", "Museum", "Items Donated: 18.9%", "       123/647", "", "Top Items")
    private val essence = Entry("Gold Essence Shop", "Gold Essence Shop", "", "Your Gold Essence: 1,234")
    private val fish = Entry("Trophy Fish", "Blobfish", "Diamond ✖", "Gold ✔ (1)", "Silver ✔ (23)", "Bronze ✔ (1,234)")
    private val spider = arrayOf("Kills: 1,234", "", "Progress to Tier V: 12.3%", "                    9/10")

    @TestFactory
    fun `a menu tells what you have and what comes next`() = table(
        Case(
            "the level of SkyBlock",
            Entry("SkyBlock Leveling", "Your SkyBlock Level Ranking", "Your level: 123"),
            Shown("SkyBlock Level", 123, 124),
        ),
        Case(
            "a level to come",
            Entry("SkyBlock Leveling", "Level 240", "Next Milestone Level"),
            Shown("SkyBlock Level", null, 240),
        ),
        Case("a tier that is done", heart(4, "Rewards", "", "UNLOCKED"), Shown("Heart of the Mountain", 4, null, true)),
        Case("a tier on its way", heart(7, "       12,345/150k"), Shown("Heart of the Mountain", null, 7)),
        Case("a perk of it", Entry("Heart of the Mountain", "Mole", "Level 20", "ENABLED"), null),
        Case("the garden", garden, Shown("Garden Level", 14, 15)),
        Case(
            "a milestone",
            Entry("Bestiary Milestones", "Bestiary Milestone CXXIV", "Reward:", "", "Click to claim!"),
            Shown("Bestiary Milestone", 124, null, true),
        ),
        Case("the museum", museum, Shown("Museum Items", 123, null)),
        Case("a part of it", Entry("Your Museum", "Mining", "Items Donated: 40.8%", "       31/76"), null),
        Case("essence", essence, Shown("Gold Essence", 1_234, null)),
        Case("what its shop sells", Entry("Gold Essence Shop", "Perk", "Your Gold Essence: 1,234"), null),
        Case("a trophy fish, all tiers", fish, Shown("Trophy Blobfish", 1_258, null)),
        Case(
            "a family",
            Entry("Bestiary ➜ Spider's Den", "Cave Spider IV", *spider),
            Shown("Cave Spider Bestiary", 4, 5),
        ),
        Case("a monster of it", Entry("The End ➜ Zealot", "[Lv55] Zealot", "Kills: 1,234"), null),
        Case("a list of families", Entry("Bestiary ➜ Fishing", "Spooky", "Families Found: 50%"), null),
    ) { MenuCounts.read(it.menu, it.name, it.lore.toList()) }

    @TestFactory
    fun `a name that ends like a tier`() = table(
        ("Cave Spider" to "I") gives Shown("Cave Spider Bestiary", 0, 1),
        ("Barbarian Duke X" to "I") gives Shown("Barbarian Duke X Bestiary", 0, 1),
        ("Barbarian Duke X XII" to "XIII") gives Shown("Barbarian Duke X Bestiary", 12, 13),
    ) { (name, next) ->
        Progress.read("Bestiary ➜ Crimson Isle", name, listOf("Kills: 5", "Progress to Tier $next: 5%"))
    }

    @Test
    fun `the item data names the families, also those of a part`() {
        val fish = """{"lake":{"mobs":[{"name":"§aYeti"}]}}"""
        val data = """{"brackets":{"1":[1]},"end":{"mobs":[{"name":"§aZealot"}]},"fish":$fish}"""
        assertEquals(setOf("Zealot", "Yeti"), NameLists.bestiary(JsonParser.parseString(data).asJsonObject))
    }

    @TestFactory
    fun `a line in chat`() = table(
        "                           Flaming Worm XIV ➡ XV" gives ("Flaming Worm Bestiary" to 15L),
        "                                CXXI➡CXXII" gives ("Bestiary Milestone" to 122L),
        "  SKILL LEVEL UP Combat XXXIII➜XXXIV" gives null,
        "[MVP+] Somebody: Zealot I ➡ II" gives null,
        rule = Progress::up,
    )

    @TestFactory
    fun `a trophy fish that you catch`() = table(
        "  TROPHY FISH! You caught Blobfish BRONZE!" gives "Trophy Blobfish",
        "[MVP+] Somebody: TROPHY FISH! You caught Blobfish BRONZE!" gives null,
        rule = Progress::caught,
    )

    @Test
    fun `the tab list has some of them all the time`() {
        val lines = listOf(
            *arrayOf("§b§lArea: §7Garden", " Garden Level: §aXIV §7(12.3%)", ""),
            *arrayOf("§e§lProfile: §aMango", " SB Level: §8[§9123§8] §b45/100 XP", ""),
            *arrayOf("§6§lBestiary:", " Diamond Goblin 12: §b34/50", " Golden Goblin 15: §b§lMAX"),
        )
        val wanted = listOf(
            "SkyBlock Level" to 123L,
            "Garden Level" to 14L,
            "Diamond Goblin Bestiary" to 12L,
            "Golden Goblin Bestiary" to 15L,
        )
        assertEquals(wanted, Progress.shown(TabList.read(lines)))
    }

    @TestFactory
    fun `a level has its own word, and some have an end`() = table(
        "skyblock level 300" gives (Goal("skyblock level", 300) to GoalKind.LEVEL),
        "garden level 15" gives (Goal("garden level", 15) to GoalKind.LEVEL),
        "mining level 60" gives (Goal("mining", 60) to GoalKind.SKILL),
        "20 trophy blobfish" gives (Goal("trophy blobfish", 20) to GoalKind.TROPHY_FISH),
        "1k gold essence" gives (Goal("gold essence", 1_000) to GoalKind.ESSENCE),
    ) { text -> Goals.read(text)?.let { it to it.kind } }

    /** The list under the goals is where a player learns what there is. The bestiary comes with the item data. */
    @Test
    fun `each kind has an example, and that is a goal of it`() {
        val examples by HypixelValues.rows("counts.examples", columns = 2) { (_, example) -> example }
        val kinds = examples.filter { "Bestiary" !in it }.map { Goals.read(it)?.kind }.toSet()
        assertEquals(GoalKind.entries.toSet() - GoalKind.BESTIARY, kinds)
    }

    @Test
    fun `each slayer and each skill has a picture`() {
        val icons by HypixelValues.rows("counts.icons", columns = 2) { (name, _) -> name }
        val names = Slayers.all.map { it.name } + GoalKind.SKILL.names + GoalKind.DUNGEON.names + GoalKind.LEVEL.names
        assertEquals(emptyList(), names - icons.toSet())
    }
}
