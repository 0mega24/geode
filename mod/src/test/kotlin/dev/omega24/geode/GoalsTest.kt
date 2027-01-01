package dev.omega24.geode

import com.google.gson.JsonParser
import dev.omega24.geode.data.Catalog
import dev.omega24.geode.data.SkyItem
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.GoalKind
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.Tally
import dev.omega24.geode.module.goal.Pointed
import org.junit.jupiter.api.TestFactory
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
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
        "Talk to Jax" gives (Goal("Talk to Jax", 0) to GoalKind.NOTE),
        "1.2.3 is out" gives (Goal("1.2.3 is out", 0) to GoalKind.NOTE),
        " " gives null,
    ) { Goals.read(it)?.run { this to kind } }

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

    /** The goal, and how many it has after two hearts and three commissions. */
    @TestFactory
    fun `only what came since counts for a goal from now on`() = table(
        Goal("Synthetic Heart", 10, 1.0) gives 3.0,
        Goal("Commissions", 20, 1.0) gives 4.0,
        Goal("Mining Pumpkin", 10, 1.0) gives 1.0,
        Goal("Synthetic Heart", 10) gives null,
    ) { goal ->
        val news = Tally().apply { add("§9Synthetic Heart", 2.0, 0) }
        Goals.counted(goal, news, 3, catalog).got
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
        " Bank: 663M / 620M" gives 1_283_000_000L,
        " Bank: 1,234" gives 1_234L,
        " Interest: 22 Hours (Bank is full!)" gives null,
        rule = Goals::bank,
    )
}
