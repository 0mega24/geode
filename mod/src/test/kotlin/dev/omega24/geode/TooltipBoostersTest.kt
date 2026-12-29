package dev.omega24.geode

import dev.omega24.geode.module.tooltips.Boosters
import dev.omega24.geode.module.tooltips.Choices
import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Item
import dev.omega24.geode.module.tooltips.Line
import dev.omega24.geode.module.tooltips.Look
import dev.omega24.geode.module.tooltips.Reader
import dev.omega24.geode.module.tooltips.View
import dev.omega24.geode.module.tooltips.Writer
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.StringTag
import kotlin.test.Test
import kotlin.test.assertEquals

class TooltipBoostersTest {
    private val writer = Writer(Enchants.load()) { null }
    private val choices = Choices(Look.DESIGNS.getValue("geode"))

    private fun item(type: String, id: String, lore: List<String>, vararg tiers: Pair<String, Int>) = Item(
        listOf("§9Thing") + lore + listOf("", "§9§lRARE $type"),
        CompoundTag().apply {
            putString("id", id)
            if (tiers.isNotEmpty()) {
                put("booster_tiers", CompoundTag().apply { tiers.forEach { (key, tier) -> putInt(key, tier) } })
            }
        },
    )

    private fun counts(item: Item) = writer
        .write(item, choices)
        .short
        .filterIsInstance<Line.Count>()
        .single()
        .gives
        .map { "${it.name} ${it.number}" }

    private fun advice(item: Item) = writer.advice(item, choices).flatMap { it.lines }.map(Reader::plain)

    @Test
    fun `each booster says what it gives, first of all what the item says`() {
        val lore = listOf("§7Sweep: §2+33 §2(+7)", "§7Boosters: §f४§8/§aꕮ§8/§a⸙")
        assertEquals(listOf("Damage §f+5%", "Sweep §a+7", "Foraging Wisdom §a+3"), counts(item("AXE", "AN_AXE", lore)))
        assertEquals("Damage §f+1%", counts(item("BELT", "A_BELT", lore))[0])
    }

    @Test
    fun `one that nobody knows keeps its sign`() {
        assertEquals(listOf("ꆤ §fꆤ"), counts(item("AXE", "AN_AXE", listOf("§7Sweep: §2+3", "§7Boosters: §fꆤ"))))
    }

    @Test
    fun `with Alt and with Shift there are only slots`() {
        val line = "§7Boosters: §f⎋§8/§aꕮ"
        val axe = item("AXE", "AN_AXE", listOf("§7Sweep: §2+3", line))
        val advice = writer.write(axe, choices, writer.advice(axe, choices), isAdvice = true)
        for (lines in listOf(writer.write(axe, choices).whole, advice.short)) {
            val gems = lines.filterIsInstance<Line.Gems>().single()
            assertEquals(listOf(line), View.text(listOf(gems)))
            assertEquals(listOf("FORAGING_FORTUNE_BOOSTER", "SWEEP_BOOSTER_UNCOMMON"), gems.slots.map(Boosters::item))
            assertEquals(emptyList(), View.text(lines - gems).filter { "ooster" in it })
        }
    }

    @Test
    fun `Shift says what is missing and what the next tier gives`() {
        val all = listOf("sweep", "foraging_fortune", "foraging_wisdom", "hunting_wisdom").map { it to 1 }
        assertEquals(
            listOf(
                "Missing: ४ Fighting +5%",
                "Next tier: ꕮ Sweep +5 → +10, ⎋ Foraging Fortune +10 → +20, " +
                    "⸙ Foraging Wisdom +2 → +3, ☯ Hunting Wisdom +2 → +3",
            ),
            advice(item("AXE", "AN_AXE", emptyList(), *all.toTypedArray())),
        )
        val old = item("AXE", "AN_AXE", emptyList())
        old.data.put("boosters", ListTag().apply { add(StringTag.valueOf("sweep")) })
        assertEquals("Next tier: ꕮ Sweep +5 → +10", advice(old)[1])
        // All axes are for foraging, but not all belts.
        assertEquals(1, advice(item("AXE", "AN_AXE", emptyList())).size)
        assertEquals(emptyList(), advice(item("BELT", "A_BELT", emptyList())))
        assertEquals(emptyList(), advice(item("SWORD", "A_SWORD", emptyList(), "sweep" to 1)))
    }

    @Test
    fun `a booster says what it gives on each kind of gear`() {
        assertEquals(
            listOf("On axes: +10", "On armor: +5", "On equipment: +2"),
            Boosters.gives("SWEEP_BOOSTER_UNCOMMON").map(Reader::plain),
        )
        assertEquals(emptyList(), Boosters.gives("BOOSTER_COOKIE"))
    }
}
