package dev.omega24.geode

import dev.omega24.geode.data.NpcPrices
import dev.omega24.geode.game.Gain
import dev.omega24.geode.game.Gains
import dev.omega24.geode.game.coded
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.MutableComponent
import kotlin.test.Test
import kotlin.test.assertEquals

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
                Gain("§fEnchanted Mithril", 9, Gain.Source.SACKS),
                Gain("§fTitanium", 22, Gain.Source.SACKS),
            ),
            Gains.sacks(message),
        )
        assertEquals("§6[Sacks] §a+1,531§e items§c-1,500", message.coded)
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
