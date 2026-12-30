package dev.omega24.geode

import dev.omega24.geode.module.tooltips.Area
import dev.omega24.geode.module.tooltips.Block
import dev.omega24.geode.module.tooltips.Options
import dev.omega24.geode.module.tooltips.Places
import dev.omega24.geode.module.tooltips.Section
import dev.omega24.geode.module.tooltips.Way
import dev.omega24.geode.module.tooltips.When
import dev.omega24.geode.module.tooltips.plain
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

class TooltipWayTest {
    private val blocks = listOf(
        Block(Section.NAME, listOf("§6Sword")),
        Block(Section.STATS, listOf("§7Damage: §c+10")),
        Block(Section.ENCHANTS, listOf("§9Sharpness V")),
        Block(Section.METER, listOf("§7Kills: §610")),
        Block(Section.OTHER, listOf("§8Next at 20"), isApart = false),
        Block(Section.ABILITY, listOf("§6Ability: Beam")),
        Block(Section.TEXT, listOf("§7It is old.")),
        Block(Section.METER, listOf("§8Cooldown: §a5s")),
        Block(Section.RARITY, listOf("§6§lLEGENDARY SWORD")),
    )

    private fun placed(change: Options.() -> Unit) = Places.of(blocks, Way(Options().apply(change), isWhole = true))

    private fun without(area: Area) = placed { whens[area]?.value = When.NEVER.title }

    private fun said(blocks: List<Block>) = blocks.flatMap { it.lines }.joinToString(" | ", transform = ::plain)

    @Test
    fun `each section stands in one place of the order`() =
        assertEquals(Section.entries - Section.NAME, Area.entries.flatMap { it.sections }.sorted())

    @TestFactory
    fun `another order takes along what belongs together, and the name stays on top`() = table(
        Case(
            "the usual one leaves all as Hypixel wrote it",
            emptyList(),
            "Sword | Damage: +10 | Sharpness V | Kills: 10 | Next at 20 | Ability: Beam | It is old. | " +
                "Cooldown: 5s | LEGENDARY SWORD",
        ),
        Case(
            "the rarity first",
            listOf(Area.FOOT, Area.ABILITIES, Area.COUNTERS),
            "Sword | LEGENDARY SWORD | Ability: Beam | Cooldown: 5s | Kills: 10 | Next at 20 | Damage: +10 | " +
                "Sharpness V | It is old.",
        ),
        rule = { first -> said(placed { altOrder = (first + (Area.ORDER - first.toSet())).map { it.id } }) },
    )

    /** A cost and the line below a counter go with what they are about. */
    @TestFactory
    fun `never is never`() = each(Area.entries - setOf(Area.COUNTERS, Area.TEXT, Area.ADVICE)) { area ->
        without(area).find { it.section in area.sections }?.let { "${it.lines}" }
    }

    @TestFactory
    fun `nothing else goes`() = table(
        Area.ABILITIES gives
            "Sword | Damage: +10 | Sharpness V | Kills: 10 | Next at 20 | It is old. | LEGENDARY SWORD",
        Area.COUNTERS gives
            "Sword | Damage: +10 | Sharpness V | Ability: Beam | It is old. | Cooldown: 5s | LEGENDARY SWORD",
        rule = { said(without(it)) },
    )
}
