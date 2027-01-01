package dev.omega24.geode

import dev.omega24.geode.data.NpcPrices
import dev.omega24.geode.game.Gain
import dev.omega24.geode.game.InventoryChanges
import dev.omega24.geode.game.SackMoves
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.ShardsOnce
import dev.omega24.geode.game.coded
import dev.omega24.geode.module.pickups.BoardGains
import dev.omega24.geode.module.pickups.Lines
import dev.omega24.geode.module.pickups.Purse
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.MutableComponent
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GainsReadTest {
    // As Hypixel sends it: colours by number, not by name.
    private fun part(text: String, color: Int) = Component.literal(text).withColor(color)

    private fun hover(vararg lines: Triple<String, String, String>): MutableComponent =
        Component.literal("Items:\n").withColor(0x55FF55).also { out ->
            for ((count, name, sack) in lines) {
                out.append(part("  $count ", 0x55FF55)).append(part(name, 0xFFFF55)).append(part(" ($sack)", 0x555555))
                out.append("\n")
            }
        }

    private fun MutableComponent.shows(text: Component) = withStyle { it.withHoverEvent(HoverEvent.ShowText(text)) }

    /** Recorded while a compactor was at work. */
    @Test
    fun `only what stays in the sacks counts`() {
        val added = hover(
            Triple("+9", "Enchanted Mithril", "Enchanted Mining Sack"),
            Triple("+1,440", "Mithril", "Mining Sack"),
            Triple("+82", "Titanium", "Mining Sack"),
        )
        val removed = hover(Triple("-1,440", "Mithril", "Mining Sack"), Triple("-60", "Titanium", "Mining Sack"))
        val message = part("[Sacks] ", 0xFFAA00)
            .append(part("+1,531", 0x55FF55).shows(added))
            .append(part(" items", 0xFFFF55).shows(added))
            .append(part("-1,500", 0xFF5555).shows(removed))
        assertEquals(
            listOf(
                Gain("§fEnchanted Mithril", 9, Gain.ChangeSource.SACKS),
                Gain("§fTitanium", 22, Gain.ChangeSource.SACKS),
            ),
            InventoryChanges.sacks(message),
        )
        assertEquals("§6[Sacks] §a+1,531§e items§c-1,500", message.coded)
    }

    /** The times are in ms, and the line sums up what came since 1000. */
    @TestFactory
    fun `a line adds only what a menu did not show yet`() = table(
        null gives 50L,
        Sacks.Look(900, 20) gives 50L,
        Sacks.Look(1500, 20) gives 30L,
        // You took more out than came in.
        Sacks.Look(1500, -10) gives 60L,
        Sacks.Look(1500, null) gives 0L,
    ) { look: Sacks.Look? -> Sacks.rest(50, look, 1000) }

    @Test
    fun `a long list of the sacks does not name all`() {
        val short = hover(Triple("+9", "Mithril", "Mining Sack"))
        val long = hover(Triple("+9", "Mithril", "Mining Sack")).append(part("  and 12 other items", 0x55FF55))
        assertEquals(
            listOf(false, true),
            listOf(short, long).map {
                InventoryChanges.isCut(part("[Sacks] ", 0xFFAA00).append(part("+9", 0x55FF55).shows(it)))
            },
        )
    }

    /** Recorded on 28 December 2026: the compactors of the sacks pressed most of 30 seconds of mining. */
    private val mined = part("[Sacks] ", 0xFFAA00)
        .append(
            part("+13,994", 0x55FF55).shows(
                hover(
                    Triple("+2,254", "Coal", "Mining Sack, Lava Fishing Sack, Mining Sack"),
                    Triple("+1", "Concentrated Stone", "Enchanted Mining Sack"),
                    Triple("+440", "Emerald", "Mining Sack, Mining Sack"),
                    Triple("+15", "Enchanted Coal", "Enchanted Mining Sack"),
                    Triple("+2", "Enchanted Emerald", "Enchanted Mining Sack"),
                    Triple("+23", "Enchanted Hard Stone", "Enchanted Mining Sack"),
                    Triple("+1", "Enchanted Iron Ingot", "Enchanted Mining Sack"),
                    Triple("+10,753", "Hard Stone", "Mining Sack"),
                    Triple("+93", "Iron Ingot", "Mining Sack, Mining Sack"),
                    Triple("+33", "Sludge Juice", "Crystal Hollows Sack"),
                    Triple("+11", "Flawed Amethyst Gemstone", "Gemstones Sack"),
                    Triple("+336", "Rough Amethyst Gemstone", "Gemstones Sack"),
                    Triple("+32", "Rough Ruby Gemstone", "Gemstones Sack"),
                ),
            ),
        ).append(
            part("-13,984", 0xFF5555).shows(
                hover(
                    Triple("-2,240", "Coal", "Mining Sack, Lava Fishing Sack, Mining Sack"),
                    Triple("-320", "Emerald", "Mining Sack, Mining Sack"),
                    Triple("-576", "Enchanted Hard Stone", "Enchanted Mining Sack"),
                    Triple("-10,368", "Hard Stone", "Mining Sack"),
                    Triple("-160", "Iron Ingot", "Mining Sack, Mining Sack"),
                    Triple("-320", "Rough Amethyst Gemstone", "Gemstones Sack"),
                ),
            ),
        )

    /** What is made of what, by name, as the recipes have it. */
    private val makes = mapOf(
        "Hard Stone" to listOf("Enchanted Hard Stone"),
        "Enchanted Hard Stone" to listOf("Concentrated Stone"),
        "Iron Ingot" to listOf("Enchanted Iron Ingot", "Iron Block"),
        "Iron Block" to listOf("Iron Ingot"),
    )

    @Test
    fun `what a compactor turned into something else is not lost`() {
        val gains = InventoryChanges.turned(InventoryChanges.sacks(mined)) { makes[it].orEmpty() }
        assertEquals(
            listOf("Enchanted Hard Stone" to -553, "Iron Ingot" to -67),
            gains.filter { it.isTurned }.map { it.plainName to it.count },
        )
        assertEquals(11, gains.count { it.count > 0 && !it.isTurned })
        // Nothing came in for it, or only what both could be made of.
        val taken = listOf("Iron Ingot", "Iron Block").map { Gain(it, -9, Gain.ChangeSource.INVENTORY) }
        assertEquals(taken, InventoryChanges.turned(taken) { makes[it].orEmpty() })
    }

    @Test
    fun `the pickups say how many lines are left out`() {
        val lines = Lines({ 3 }, { 4_000 })
        val gains = InventoryChanges.turned(InventoryChanges.sacks(mined)) { makes[it].orEmpty() }
        // One message, so the largest matter most, although each comes a little later than the one before.
        gains.forEachIndexed { i, gain -> lines.add(gain, 1_000L + i) }
        assertEquals(listOf("§fEmerald", "§fHard Stone", "§fSludge Juice"), lines.shown.map { it.name })
        assertEquals(8, lines.more)
        // One that is left out comes back in sight when more of it comes, and all go after their time.
        lines.add(Gain("§fCoal", 6, Gain.ChangeSource.SACKS), 2_000)
        assertTrue(lines.shown.any { it.name == "§fCoal" && it.count == 20 })
        lines.expire(5_001)
        assertEquals(listOf("§fCoal") to 0, lines.shown.map { it.name } to lines.more)
    }

    @Test
    fun `what was picked up and then pressed counts once, as the result`() {
        val lines = Lines({ 3 }, { 4_000 })
        lines.add(Gain("§fHard Stone", 170, Gain.ChangeSource.INVENTORY), 1_000)
        val pressed = listOf(
            Gain("§fHard Stone", -160, Gain.ChangeSource.INVENTORY),
            Gain("§aEnchanted Hard Stone", 1, Gain.ChangeSource.INVENTORY),
        )
        InventoryChanges.turned(pressed) { makes[it].orEmpty() }.forEach { lines.add(it, 1_100) }
        assertEquals(
            listOf("§fHard Stone" to 10, "§aEnchanted Hard Stone" to 1),
            lines.shown.map { it.name to it.count },
        )
        lines.add(Gain("§fHard Stone", -10, Gain.ChangeSource.INVENTORY, isTurned = true), 1_200)
        assertEquals(listOf("§aEnchanted Hard Stone"), lines.shown.map { it.name })
    }

    /** The lines of the sidebar are in `data/values/sidebar.json`. */
    @Test
    fun `the purse tells which coins came and went`() {
        val purse = Purse()
        assertEquals(null, purse.read("123,456,779"))
        assertEquals(Gain(Purse.COINS, 10, Gain.ChangeSource.INVENTORY), purse.read("123,456,789"))
        assertEquals(null, purse.read("123,456,789"))
        assertEquals(-456_789, purse.read("123,000,000")?.count)
        // What you carried somewhere else is not lost here.
        purse.forget()
        assertEquals(null, purse.read("5"))
    }

    @Test
    fun `the scoreboard tells for a while what came and went`() {
        val gains = BoardGains { 4_000 }
        for (line in listOf("Purse: 1,000", "Bits: 50", "Motes: 7", "Mithril: 9")) gains.read(line, 0)
        assertEquals(emptyMap(), gains.shown(0))
        gains.read("Purse: 1,005 (+5)", 1_000)
        gains.read("Bits: 20", 1_000)
        gains.read("Mithril: 10", 1_000)
        assertEquals(mapOf("Purse" to "§a+5", "Bits" to "§c-30"), gains.shown(1_000))
        // It adds up, and the piggy bank has the same coins.
        gains.read("Piggy: 26,005", 3_000)
        gains.read("Piggy: 26,005", 4_000)
        assertEquals(mapOf("Purse" to "§a+25k"), gains.shown(5_001))
        assertEquals(emptyMap(), gains.shown(7_001))
        gains.read("Motes: 8", 9_000)
        gains.read("Purse: 26,006", 9_000)
        assertEquals(mapOf("Motes" to "§a+1", "Purse" to "§a+1"), gains.shown(9_000))
        gains.clear()
        gains.read("Purse: 3", 9_100)
        assertEquals(emptyMap(), gains.shown(9_100))
    }

    @Test
    fun `a line says whether the last of it went to a sack`() {
        val lines = Lines({ 30 }, { 4_000 })
        lines.add(Gain("§fCoal", 6, Gain.ChangeSource.INVENTORY), 1_000)
        val before = lines.version
        lines.add(Gain("§fCoal", 60, Gain.ChangeSource.SACKS), 2_000)
        assertEquals(listOf(66 to true), lines.shown.map { it.count to it.isSacked })
        assertTrue(lines.version != before)
    }

    @Test
    fun `a colour without a code becomes the nearest`() {
        assertEquals("§aalmost green", part("almost green", 0x50F050).coded)
    }

    @Test
    fun `reads the prices of NPCs by name`() {
        val json = """{"items": [{"id": "MITHRIL_ORE", "name": "Mithril", "npc_sell_price": 8},
            {"id": "A", "name": "%%green%%Odd §cOne", "npc_sell_price": 2.5}, {"id": "B", "name": "Free"}]}"""
        assertEquals(mapOf("mithril" to 8.0, "odd one" to 2.5), NpcPrices.read(json))
    }

    /** What happened at which second before one message, which comes at second 100. */
    private class Before(val menu: Pair<String, Long>? = null, val line: Pair<String, Long>? = null)

    @TestFactory
    fun `what you moved or crafted yourself is neither gain nor loss`() = table(
        Case("mined", Before(), listOf("Enchanted Mithril 3", "Mithril -480", "Titanium 5")),
        Case("the menu is open", Before(menu = "Mining Sack" to 100), emptyList()),
        Case("9 s after the menu", Before(menu = "Sack of Sacks" to 91), emptyList()),
        Case(
            "10 s after the menu",
            Before(menu = "Mining Sack" to 90),
            listOf("Enchanted Mithril 3", "Mithril -480", "Titanium 5"),
        ),
        Case(
            "another menu",
            Before(menu = "Ender Chest (1/9)" to 100),
            listOf("Enchanted Mithril 3", "Mithril -480", "Titanium 5"),
        ),
        Case("crafted", Before(line = "You Supercrafted Enchanted Mithril x3!" to 71), listOf("Titanium 5")),
        Case(
            "crafted too long ago",
            Before(line = "You Supercrafted Enchanted Mithril x3!" to 70),
            listOf("Enchanted Mithril 3", "Mithril -480", "Titanium 5"),
        ),
        Case(
            "crafted something else",
            Before(line = "You Supercrafted Enchanted Ender Pearl!" to 99),
            listOf("Enchanted Mithril 3", "Mithril -480", "Titanium 5"),
        ),
    ) { before ->
        val moves = SackMoves()
        before.menu?.let { (title, at) -> moves.menu(title, at * 1000) }
        before.line?.let { (line, at) -> moves.chat(line, at * 1000) }
        val message = listOf("Enchanted Mithril" to 3, "Mithril" to -480, "Titanium" to 5)
            .map { (name, count) -> Gain("§f$name", count, Gain.ChangeSource.SACKS) }
        moves
            .mark(message, 100_000) { if (it == "Enchanted Mithril") setOf("Mithril") else emptySet() }
            .filterNot { it.isMoved }
            .map { "${it.plainName} ${it.count}" }
    }

    @Test
    fun `a craft counts for one message only`() {
        val moves = SackMoves()
        val gain = listOf(Gain("§fEnchanted Mithril", 3, Gain.ChangeSource.SACKS))
        moves.chat("You Supercrafted Enchanted Mithril x3!", 1_000)
        assertEquals(listOf(true, false), List(2) { moves.mark(gain, 2_000) { emptySet() }.single().isMoved })
    }

    /** The lines that SkyHanni is tested with, with another name for the other player. */
    @TestFactory
    fun `a shard counts when the chat tells of it`() = table(
        "You caught x2 Bal Shards!" gives "§6Bal Shard 2",
        "You caught an Invisibug Shard!" gives "§fInvisibug Shard 1",
        "\uE025 GREAT CATCH! You caught Giant Water Bug Shard x3!" gives "§fGiant Water Bug Shard 3",
        "\uE025 GOOD CATCH! You caught an a Shinyfish Shard!" gives "§fShinyfish Shard 1",
        "LOOT SHARE You received 2 Mossybit Shards for assisting Stranger!" gives "§fMossybit Shard 2",
        "LOOT SHARE! You received an Areita Shard from Stranger catching an Areita!" gives "§fAreita Shard 1",
        "CHARM! You charmed the Slug and received 1 Keeled Slug Shard!" gives "§fKeeled Slug Shard 1",
        "CAPTURE! You found Hideyho, and as a reward he gave you 4x Hideyho Shard!" gives "§fHideyho Shard 4",
        "FLOOR DROP! You found Litterbug Shard on the ground!" gives "§fLitterbug Shard 1",
        "SHARD! Your contribution earned you the End Stone Protector Shard!" gives "§fEnd Stone Protector Shard 1",
        "You have been given a Bal!" gives "§6Bal Shard 1",
        "You have been given a cookie!" gives null,
        "You sent 6 Voracious Spider Shards to your Hunting Box." gives null,
        "Stranger: You caught x2 Bal Shards!" gives null,
    ) { line ->
        InventoryChanges.shard(line) { name -> "§6$name".takeIf { name == "Bal Shard" } }?.let {
            "${it.name} ${it.count}"
        }
    }

    /** `chat 2` is a line about two of them, `bag 2` is two more in the inventory; the last number is the time. */
    @TestFactory
    fun `a shard that also comes through the inventory counts once`() = table(
        listOf("chat 2 0", "bag 2 100") gives 2,
        listOf("bag 2 0", "chat 2 100") gives 2,
        listOf("chat 2 0", "bag 3 100") gives 3,
        listOf("chat 1 0", "bag 1 100", "bag 1 200") gives 2,
        listOf("chat 1 0", "chat 1 100") gives 2,
        listOf("chat 1 0", "bag 1 5000") gives 2,
        listOf("bag 2 0", "bag -2 100") gives 0,
    ) { steps ->
        val once = ShardsOnce()
        steps.sumOf { step ->
            val (from, count, time) = step.split(' ')
            val source = if (from == "chat") Gain.ChangeSource.SHARDS else Gain.ChangeSource.INVENTORY
            once.read(Gain("§fBal Shard", count.toInt(), source), time.toLong())?.count ?: 0
        }
    }

    /** Recorded lore. */
    @TestFactory
    fun `a book goes by what is in it`() = table(
        listOf("§8Combinable in Anvil", "", "§9Looting VI", "§7Grants §b+20 Magic Find§7.") gives "§9Looting VI",
        listOf("§8Combinable in Anvil", "", "§d§lFlowstate I", "§7Consecutive blocks") gives "§d§lFlowstate I",
        listOf("§7Something else") gives null,
        rule = InventoryChanges::enchantment,
    )
}
