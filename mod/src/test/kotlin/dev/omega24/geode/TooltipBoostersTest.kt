package dev.omega24.geode

import dev.omega24.geode.core.plain
import dev.omega24.geode.module.tooltips.Boosters
import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Item
import dev.omega24.geode.module.tooltips.Line
import dev.omega24.geode.module.tooltips.Options
import dev.omega24.geode.module.tooltips.Writer
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.StringTag
import org.junit.jupiter.api.TestFactory

class TooltipBoostersTest {
    private val writer = Writer(Enchants.load()) { null }
    private val options = Options()

    private fun item(type: String, vararg lore: String, tiers: Map<String, Int> = emptyMap()) =
        TooltipItems.item("§9Thing", *lore, "", "§9§lRARE $type", id = "A_$type").apply {
            if (tiers.isEmpty()) return@apply
            data.put("booster_tiers", CompoundTag().apply { tiers.forEach { (key, tier) -> putInt(key, tier) } })
        }

    /** From before there were tiers. */
    private fun old(type: String, booster: String) = item(type).apply {
        data.put("boosters", ListTag().apply { add(StringTag.valueOf(booster)) })
    }

    @TestFactory
    fun `each booster says what it gives, first of all what the item says`() = table(
        Case(
            "three on an axe",
            item("AXE", "§7Sweep: §2+33 §2(+7)", "§7Boosters: §f४§8/§aꕮ§8/§a⸙"),
            listOf("Damage §f+5%", "Sweep §a+7", "Foraging Wisdom §a+3"),
        ),
        Case("less on a belt", item("BELT", "§7Boosters: §f४"), listOf("Damage §f+1%")),
        Case(
            "one that nobody knows keeps its sign",
            item("AXE", "§7Sweep: §2+3", "§7Boosters: §fꆤ"),
            listOf("ꆤ §fꆤ"),
        ),
        rule = { item ->
            val count = writer
                .write(item, options)
                .short
                .filterIsInstance<Line.Count>()
                .single()
            count.gives.map { "${it.name} ${it.number}" }
        },
    )

    private val boosters = "§7Boosters: §f⎋§8/§aꕮ"
    private val axe = item("AXE", "§7Sweep: §2+3", boosters)

    @TestFactory
    fun `with Alt and with Shift there are only slots`() = each(
        listOf(
            "Alt" to writer.write(axe, options).whole,
            "Shift" to writer.write(axe, options, writer.advice(axe, options), isAdvice = true).short,
        ),
        { it.first },
    ) { (_, lines) ->
        val gems = lines.filterIsInstance<Line.Gems>().single()
        val items = gems.slots.map(Boosters::item)
        val others = (lines - gems).flatMap { it.texts }.filter { "ooster" in it }
        "$items, ${gems.texts}, $others".takeIf {
            items != listOf("FORAGING_FORTUNE_BOOSTER", "SWEEP_BOOSTER_UNCOMMON") ||
                gems.texts != listOf(boosters) || others.isNotEmpty()
        }
    }

    private val all = listOf("sweep", "foraging_fortune", "foraging_wisdom", "hunting_wisdom").associateWith { 1 }

    @TestFactory
    fun `Shift says what is missing and what the next tier gives`() = table(
        Case(
            "four of five",
            item("AXE", tiers = all),
            listOf(
                "Missing: ४ Fighting +5%",
                "Next tier: ꕮ Sweep +5 → +10, ⎋ Foraging Fortune +10 → +20, " +
                    "⸙ Foraging Wisdom +2 → +3, ☯ Hunting Wisdom +2 → +3",
            ),
        ),
        Case("a belt can be for something else", item("BELT"), emptyList()),
        Case("a sword has none", item("SWORD", tiers = mapOf("sweep" to 1)), emptyList()),
        rule = ::advice,
    ) + table(
        Case("a list of names is the first tier", old("AXE", "sweep"), listOf("Missing", "Next tier")),
        Case("an axe is always for foraging", item("AXE"), listOf("Missing")),
        rule = { item -> advice(item).map { it.substringBefore(':') } },
    ) + table(
        Case("a list of names", old("AXE", "sweep"), "Next tier: ꕮ Sweep +5 → +10"),
        rule = { item -> advice(item)[1] },
    )

    private fun advice(item: Item) = writer.advice(item, options).flatMap { it.lines }.map(String::plain)

    @TestFactory
    fun `a booster says what it gives on each kind of gear`() = table(
        "SWEEP_BOOSTER_UNCOMMON" gives listOf("On axes: +10", "On armor: +5", "On equipment: +2"),
        "BOOSTER_COOKIE" gives emptyList(),
        rule = { Boosters.gives(it).map(String::plain) },
    )
}
