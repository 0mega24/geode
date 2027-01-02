package dev.omega24.geode

import com.google.gson.JsonParser
import dev.omega24.geode.data.Catalog
import dev.omega24.geode.data.SkyItem
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.GoalKind
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.Procs
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.Tally
import dev.omega24.geode.module.goal.Pointed
import org.junit.jupiter.api.TestFactory
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

class GoalsTest {
    private val catalog = run {
        fun item(id: String, name: String) = id to SkyItem(id, name, emptyList(), "", 0, "")
        val items = mapOf(
            item("SYNTHETIC_HEART", "§9Synthetic Heart"),
            item("FLAWLESS_RUBY_GEM", "§5\uE010 Flawless Ruby Gemstone"),
            item("BAL;4", "§7[Lvl {LVL}] §6Bal"),
            item("MINING_PUMPKIN", "§9Mining Pumpkin"),
        )
        Catalog(items, emptyMap(), emptyList())
    }

    @TestFactory
    fun `what you write is read as a goal`() = table(
        "80 Flawless Ruby" gives (Goal("Flawless Ruby", 80) to GoalKind.ITEM),
        "1,000 synthetic heart" gives (Goal("synthetic heart", 1000) to GoalKind.ITEM),
        "2.5m coins" gives (Goal("coins", 2_500_000) to GoalKind.COINS),
        "100k mithril powder" gives (Goal("mithril powder", 100_000) to GoalKind.POWDER),
        "20 Commissions" gives (Goal("Commissions", 20) to GoalKind.COMMISSIONS),
        "25 nucleus runs" gives (Goal("nucleus runs", 25) to GoalKind.RUNS),
        "wolf slayer 7" gives (Goal("wolf slayer", 7) to GoalKind.SLAYER),
        "Wolf Slayer level 7" gives (Goal("Wolf Slayer", 7) to GoalKind.SLAYER),
        "7 wolf slayer" gives (Goal("wolf slayer", 7) to GoalKind.SLAYER),
        "25 wolf slayer" gives (Goal("Sven Packmaster", 25) to GoalKind.SLAYER_BOSS),
        "6 vampire slayer" gives (Goal("Riftstalker Bloodfiend", 6) to GoalKind.SLAYER_BOSS),
        "100 sven packmaster" gives (Goal("sven packmaster", 100) to GoalKind.SLAYER_BOSS),
        "mining 60" gives (Goal("mining", 60) to GoalKind.SKILL),
        "Combat skill 40" gives (Goal("Combat", 40) to GoalKind.SKILL),
        "catacombs 30" gives (Goal("catacombs", 30) to GoalKind.DUNGEON),
        "cobblestone collection 100k" gives (Goal("cobblestone collection", 100_000) to GoalKind.COLLECTION),
        "1.5m coal collection" gives (Goal("coal collection", 1_500_000) to GoalKind.COLLECTION),
        "10 catacombs floor 7" gives (Goal("catacombs floor 7", 10) to GoalKind.RUNS),
        "5 infernal kuudra" gives (Goal("infernal kuudra", 5) to GoalKind.RUNS),
        "mining 0" gives (Goal("mining 0", 0) to GoalKind.NOTE),
        "Beat floor 7" gives (Goal("Beat floor 7", 0) to GoalKind.NOTE),
        "wolf slayer" gives (Goal("wolf slayer", 0) to GoalKind.NOTE),
        "Talk to Jax" gives (Goal("Talk to Jax", 0) to GoalKind.NOTE),
        "1.2.3 is out" gives (Goal("1.2.3 is out", 0) to GoalKind.NOTE),
        " " gives null,
    ) { Goals.read(it)?.run { this to kind } }

    /** What - and + make of it. */
    @TestFactory
    fun `a goal goes by levels or by round numbers, and not past its last level`() = table(
        Goal("Coins", 5_000_000) gives (4_000_000L to 6_000_000L),
        Goal("Coins", 5_500_000) gives (5_000_000L to 6_000_000L),
        Goal("Commissions", 10) gives (1L to 20L),
        Goal("Mining", 59) gives (58L to 60L),
        Goal("Wolf Slayer", 9) gives (8L to 9L),
        Goal("Wolf Slayer", 1) gives (1L to 2L),
        Goal("Sven Packmaster", 10) gives (1L to 20L),
    ) { Goals.less(it) to Goals.more(it) }

    @TestFactory
    fun `a goal has the name of its item, and a note keeps its words`() = table(
        Goal("synthetic heart", 1000) gives "Synthetic Heart",
        Goal("flawless ruby", 80) gives "Flawless Ruby Gemstone",
        Goal("bal", 1) gives "Bal Pet",
        Goal("gemstone powder", 5) gives "Gemstone Powder",
        Goal("pumpkin", 3) gives "pumpkin",
        Goal("nothing like this", 3) gives "nothing like this",
        Goal("synthetic heart", 0) gives "Synthetic Heart",
        Goal("synthetic", 0) gives "synthetic",
    ) { Goals.named(it, catalog).item }

    /** As the file was before there were kinds, and as the next start reads it. */
    @Test
    fun `the goals of an older version are all there, in their order, for their profile`() {
        val folder = createTempDirectory("geode")
        folder.resolve("Mango").createDirectories().resolve("goals.json").writeText(
            """{"goals":[{"item":"synthetic heart","amount":1000},{"item":"Talk to Jax","amount":0}]}""",
        )
        var playing = "Mango"

        fun goals(file: ProfileFile) = file.json.getAsJsonArray("goals")?.map { Goal.read(it.asJsonObject) }
        val old = listOf(Goal("synthetic heart", 1000), Goal("Talk to Jax", 0))
        val file = ProfileFile("goals.json", { folder }) { playing }
        assertEquals(old, goals(file))
        playing = "Apple"
        assertEquals(null, goals(file))
        playing = "Mango"
        val new = listOf(Goal("Commissions", 20, 3.0), old[0].copy(isReached = true))
        file.change { add("goals", JsonParser.parseString(new.map { it.json() }.toString())) }
        assertEquals(new, goals(ProfileFile("goals.json", { folder }) { playing }))
    }

    /** Each second asks for all of them, so a name is looked for once, also when no item has it. */
    @Test
    fun `a goal that is no item is searched once, and a note never`() {
        var reads = 0
        val all = object : Map<String, SkyItem> by catalog.items {
            override val values get() = catalog.items.values.also { reads++ }
        }
        val counting = Catalog(all, emptyMap(), emptyList())
        val notes = List(40) { Goal("Talk to Jax $it", 0) }
        reads = 0

        fun minute(goals: List<Goal>) = repeat(60) {
            goals.forEach { Goals.counted(Goals.named(it, counting), Tally(), counting) }
        }
        minute(notes)
        assertEquals(1, reads, "only the names are read")
        minute(notes + Goal("nothing like this", 3, 0.0))
        assertEquals(2, reads, "and one search")
    }

    @Test
    fun `what changes all the time is written when it is saved, or for the profile that you leave`() {
        val folder = createTempDirectory("geode")
        var playing = "Mango"
        val file = ProfileFile("goals.json", { folder }) { playing }

        fun purse(coins: Int) = file.keep { addProperty("Purse", coins) }

        fun written() = folder.resolve("Mango/goals.json").takeIf { it.exists() }?.readText()
        repeat(100, ::purse)
        assertEquals(null, written(), "not with each coin")
        assertEquals(99, file.json["Purse"].asInt)
        file.save()
        assertEquals("""{"Purse":99}""", written())
        folder.resolve("Mango/goals.json").deleteExisting()
        file.save()
        assertEquals(null, written(), "nothing is new")
        purse(7)
        playing = "Apple"
        assertEquals(0, file.json.size())
        assertEquals("""{"Purse":7}""", written())
        assertEquals(listOf("Mango"), folder.listDirectoryEntries().map { it.name })
        playing = "Mango"
        purse(8)
        ProfileFile.readAgain()
        assertEquals(7, file.json["Purse"].asInt, "what came in wins")
    }

    /** The goal, and how many it has after two hearts, three commissions, a nucleus run and a wolf. */
    @TestFactory
    fun `only what came since counts for a goal from now on`() = table(
        Goal("Synthetic Heart", 10, 1.0) gives 3.0,
        Goal("Commissions", 20, 1.0) gives 4.0,
        Goal("nucleus runs", 25, 4.0) gives 5.0,
        Goal("nucleus runs", 25) gives 1.0,
        Goal("Sven Packmaster", 25, 4.0) gives 5.0,
        Goal("Revenant Horror", 25, 4.0) gives 4.0,
        Goal("Mining Pumpkin", 10, 1.0) gives 1.0,
        Goal("Synthetic Heart", 10) gives null,
    ) { goal ->
        val news = Tally().apply {
            add("§9Synthetic Heart", 2.0, 0)
            add("Commissions", 3.0, 0)
            add(Procs.NUCLEUS_RUNS, 1.0, 0)
            add("Sven Packmaster", 1.0, 0)
        }
        Goals.counted(goal, news, catalog).got
    }

    /** What stands in the search beside each name. A pet with the same word is an item, not one of these. */
    @TestFactory
    fun `a slayer is found by its name and by its boss`() = table(
        "wolf" gives listOf("Wolf Slayer" to "Slayer", "Sven Packmaster" to "Slayer boss"),
        "sven" gives listOf("Wolf Slayer" to "Slayer", "Sven Packmaster" to "Slayer boss"),
        "nucleus" gives listOf("Nucleus runs" to "Runs"),
        "floor 7" gives listOf("Catacombs Floor 7" to "Runs", "Master Mode Floor 7" to "Runs"),
        "gemstone p" gives listOf("Gemstone Powder" to "Powder"),
    ) { part ->
        (GoalKind.entries - GoalKind.COLLECTION - GoalKind.BESTIARY).flatMap { kind ->
            kind.find(part).map { it to kind.title }
        }
    }

    /** The text of a perk in the tree, as Hypixel writes it. */
    @TestFactory
    fun `the price of a perk is a goal`() = table(
        listOf("Level 21/200", "", "Cost", "123,456 Mithril Powder") gives ("Mithril Powder" to 123_456L),
        listOf("Cost", "5,000 Glacite Powder") gives ("Glacite Powder" to 5_000L),
        listOf("Cost", "1 Token of the Mountain") gives null,
        listOf("Grants +5 Mining Speed") gives null,
        rule = Pointed::price,
    )

    @TestFactory
    fun `the bank of the tab list is what all have and your own`() = table(
        " Bank: 63M / 20M" gives 83_000_000L,
        " Bank: 1,234" gives 1_234L,
        " Interest: 22 Hours (Bank is full!)" gives null,
        rule = Goals::bank,
    )
}
