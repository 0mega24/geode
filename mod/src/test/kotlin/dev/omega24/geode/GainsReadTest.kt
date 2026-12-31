package dev.omega24.geode

import dev.omega24.geode.data.NpcPrices
import dev.omega24.geode.game.Gain
import dev.omega24.geode.game.InventoryChanges
import dev.omega24.geode.game.coded
import dev.omega24.geode.module.pickups.Lines
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.MutableComponent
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
}
