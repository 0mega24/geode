package dev.omega24.geode

import dev.omega24.geode.data.NamedSpot
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.TabList
import dev.omega24.geode.module.flowstate.Streak
import dev.omega24.geode.module.glacite.Cold
import dev.omega24.geode.module.glacite.Corpse
import dev.omega24.geode.module.glacite.Shaft
import dev.omega24.geode.module.glacite.Stay
import dev.omega24.geode.module.luck.Chance
import dev.omega24.geode.module.outline.Precise
import dev.omega24.geode.module.paths.Claims
import dev.omega24.geode.module.paths.Work
import dev.omega24.geode.module.powder.Chests
import dev.omega24.geode.module.puzzles.Arrows
import dev.omega24.geode.module.puzzles.Riddle
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.junit.jupiter.api.TestFactory
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Answers that somebody acts on. */
class MiningTest {
    private class Tries(val chance: Chance, val count: Int, val share: Double)

    @TestFactory
    fun `chances as worked out by hand`() = each(
        listOf(
            Tries(Chance(1 / 500.0), 1, .002),
            Tries(Chance(1 / 500.0), 50, .095253),
            Tries(Chance(1 / 500.0), 500, .632489),
            // 60% with 100 Magic Find is one for sure and another one in five tries.
            Tries(Chance(.6, 100), 1, 1.0),
            Tries(Chance(1 / 500.0, 100, .5), 1, .008),
            Tries(Chance(1 / 500.0, 0, 1.0), 1, 1.0),
        ),
        { "${it.count} tries, ${it.share}" },
    ) { row -> row.chance.after(row.count).let { "$it".takeIf { _ -> abs(it - row.share) > 1e-6 } } }

    @TestFactory
    fun `how many tries it takes`() = table(
        .5 gives 347L,
        .9 gives 1151L,
        .95 gives 1497L,
        rule = Chance(1 / 500.0)::tries,
    )

    /** The lines are the ones that SkyHanni tests with. */
    @Test
    fun `one alert when you get cold, and none from the old line after a campfire`() {
        var now = 0L
        val cold = Cold { now }

        fun read(line: String) = cold.read(listOf("⏣ Glacite Tunnels", line), 50) to cold.degrees
        assertEquals(false to 3, read("Cold: -3❄"))
        assertEquals(true to 50, read("Cold: -50❄"))
        assertEquals(false to 51, read("Cold: -51❄"))
        assertEquals(false to 0, read(""))
        assertEquals(false to 51, read("Cold: -51❄"), "the line was gone for a moment")
        cold.hear("The warmth of the campfire reduced your ❄ Cold to 0!")
        assertEquals(false to 0, read("Cold: -51❄"))
        now += 1000
        assertEquals(false to 1, read("Cold: -1❄"))
        assertEquals(true to 60, read("Cold: -60❄"))
    }

    /** The codes are those of MineshaftDetection of SkyHanni. */
    @TestFactory
    fun `which mineshaft it is`() = table(
        "12/31/26 m12AB TOPA_2" gives "§eTopaz 2",
        "12/31/26 m12AB RUBY_C" gives "§cRuby Crystal",
        "12/31/26 m12AB JASP_1" gives "§dJasper",
        "12/31/26 m12AB LITT_L" gives "§bLittlefoot's Den",
        "12/31/26 m12AB" gives null,
        "12/31/26 m12AB ABCD_1" gives null,
        rule = { Shaft.read(listOf("SKYBLOCK", it)) },
    )

    @Test
    fun `corpses that are open, of each kind`() = assertEquals(
        mapOf(Corpse.LAPIS to (1 to 2), Corpse.VANGUARD to (0 to 1)),
        Corpse.read(listOf("Frozen Corpses:", " Lapis: NOT LOOTED", " Lapis: LOOTED", " Vanguard: NOT LOOTED")),
    )

    @Test
    fun `how long you can stay in a mineshaft`() {
        val stay = Stay(1000)
        stay.cold(0, 1000)
        assertEquals(59_000L to null, stay.entrance(2000) to stay.freezes(2000), "nobody knows your cold yet")
        stay.cold(30, 2000)
        stay.cold(40, 12_000)
        assertEquals(60_000L, stay.freezes(12_000), "10 in 10 seconds, and 60 are left")
        stay.cold(40, 20_000)
        assertEquals(0L to 40_000L, stay.entrance(61_000) to stay.freezes(32_000))
        assertEquals(listOf(false, true, false), listOf(45_999L, 46_000L, 47_000L).map(stay::isClosing))
    }

    @Test
    fun `a chance over one is some for sure`() = assertEquals(12.0, Chance(.6, 100).expected(10), 1e-9)

    /** How many have fewer, and how many have more. */
    @Test
    fun `how lucky you are`() {
        // Two coins, one head: a quarter has none, a quarter has both.
        assertEquals(.25 to .25, Chance(.5).luck(2, 1))
        // 150% is one for sure, and half of all tries give two.
        assertEquals(.25 to .25, Chance(1.5).luck(2, 3))
        // 100,000 tries with one drop: far too unlikely for a plain product.
        assertEquals(1.0, Chance(1 / 50.0).luck(100_000, 1).second, 1e-9)
    }

    @TestFactory
    fun `a question about a chance is answered`() = table(
        "1/500 mf 150" gives "§f0.5% §7for each try",
        "1/500 Ghost meter 50% got 2" gives
            "§f0.4% §7for each try / §7With §f2§7: §a40.546% §7have fewer, §c32.332% §7have more",
        "" gives null,
        "1/0" gives null,
        "200%" gives null,
        "1/500 many" gives null,
    ) { line ->
        val answer = Chance.answer(line) { if (it == "ghost") 500 else null }?.lines()
        answer?.filterIndexed { i, _ -> i == 0 || (i == 2 && "got" in line) }?.joinToString(" / ")
    }

    @TestFactory
    fun `the riddles of the Dwarven Mines`() = table(
        "[NPC] Puzzler: ◀▲◀▲▲▶▶◀▲▼" gives "${BlockPos(182, 195, 138)}",
        "[NPC] Puzzler: ▲▲" gives null,
        "[NPC] Fetchur: theyre green and some dudes trade stuff for it" gives
            "§eFetchur §7wants §f50 Emerald §7you have §c3",
        "[NPC] Fetchur: thanks thats probably what i needed" gives null,
    ) { line -> Arrows.read(line)?.toString() ?: Riddle.read(line)?.answer(3) }

    @TestFactory
    fun `a commission goes to the place that it names`() = table(
        "Royal Mines Titanium" gives listOf("Royal Mines"),
        "Goblin Slayer" gives listOf("Goblin"),
        "Goblin Burrows Mithril" gives listOf("Goblin Burrows"),
        "Onyx Gemstone Collector" gives listOf("§8Onyx Gemstone"),
        "Lucky Raffle" gives emptyList(),
    ) { task -> Work.spots(task, SPOTS).map { it.name } }

    /** The map, and what the tab list says of the only commission; null for a tab list that is not there yet. */
    @TestFactory
    fun `you claim at each emissary of the map while a commission is done`() = table(
        ("dwarven_mines" to "DONE") gives
            "Emissary Braum, Emissary Carlton, Emissary Ceanna, Emissary Eliza, Emissary Fraiser, Emissary Lilith, " +
            "Emissary Wilson, King",
        ("crystal_hollows" to "DONE") gives "Emissary Sisko",
        ("glacite_tunnels" to "DONE") gives "Emissary Lissandra",
        ("dwarven_mines" to "99.9%") gives "",
        ("crystal_hollows" to "0%") gives "",
        ("glacite_tunnels" to null) gives "",
        ("hub" to "DONE") gives "",
    ) { (map, state) ->
        val line = state?.let { listOf("§9§lCommissions:", " §fLucky Raffle: §a$it") }.orEmpty()
        val tab = TabList.read(listOf("§b§lInfo", "Area: §bDwarven Mines", "") + line)
        Work
            .emissaries(tab.commissions, Routes.read(map).spots)
            .map { it.name }
            .sorted()
            .joinToString()
    }

    /** Whether it was so, blocks to him, ticks without a clear view. */
    @TestFactory
    fun `an emissary right before you needs no waypoint`() = table(
        Triple(false, 19f, 0) gives true,
        Triple(false, 21f, 0) gives false,
        Triple(false, 5f, 5) gives false,
        Triple(true, 23f, 15) gives true,
        Triple(true, 25f, 0) gives false,
        Triple(true, 5f, 20) gives false,
    ) { (was, away, unseen) -> Claims.isClose(was, away, unseen) }

    /** Where you were, and where you go. */
    @TestFactory
    fun `the next place is not the one that you come from`() = table(
        emptyList<Int>() gives 0,
        // The second is a part of the same vein.
        listOf(0) gives 20,
        listOf(0, 20) gives 40,
        // All were shown, so it starts again.
        listOf(0, 20, 40) gives 0,
        listOf(20, 40, 0) gives 20,
    ) { been -> Work.pick(listOf(0, 3, 20, 40).map(::at), been.map(::at)) { it }?.x }

    private fun at(x: Int) = BlockPos(x, 0, 0)

    @TestFactory
    fun `a commission for a gem names it`() = table(
        "Amber Gemstone Collector" gives "Amber",
        "Amber Crystal Hunter" gives null,
        rule = Work::gem,
    )

    @Test
    fun `the spot of Precision Mining lies on the side of your block`() {
        // From a recording: particles stand 0.1 before the side.
        val north = Precise.on(BLOCK, Vec3(73.617, 208.338, -27.1))!!
        assertEquals(-27.0, north.maxZ, 0.02)
        assertEquals(73.617, north.center.x, 0.001)
        assertEquals(208.338, north.center.y, 0.001)
        assertTrue(north.zsize < 0.02 && north.xsize > 0.2 && north.ysize == north.xsize)
        val top = Precise.on(BLOCK, Vec3(73.95, 209.1, -26.5))!!
        assertTrue(top.minY >= 209.0 && top.ysize < 0.02)
        assertEquals(74.0, top.maxX, 0.01, "it stays on the side")
    }

    @TestFactory
    fun `other particles are no spot`() = table(
        Case("that of the block beside it", Vec3(74.617, 208.338, -27.1), null),
        Case("one inside", Vec3(73.5, 208.5, -26.5), null),
        Case("one far away", Vec3(73.5, 209.6, -26.5), null),
    ) { Precise.on(BLOCK, it) }

    private companion object {
        val BLOCK = AABB(BlockPos(73, 208, -27))
        val SPOTS = listOf(
            "Royal Mines" to "area",
            "Goblin" to "grind_mobs",
            "Goblin Burrows" to "area",
            "§8Onyx Gemstone" to "grind_ores",
            "Royal" to "npc",
        ).map { (name, tag) -> NamedSpot(name, setOf(tag), BlockPos.ZERO) }
    }

    /** The numbers that FlowstateHelper of SkyHanni shows as its example. */
    @TestFactory
    fun `Flowstate III gives three for each block up to 200`() = table(
        40 gives 120,
        200 gives 600,
        812 gives 600,
    ) { blocks -> Streak().apply { add(blocks, 0) }.speed(3) }

    @Test
    fun `each block gives ten seconds more, and the end tells how many there were`() {
        val streak = Streak()
        streak.add(3, 1_000)
        streak.add(2, 9_000)
        assertEquals(listOf(10_000L, 1L, 0L), listOf(9_000L, 18_999L, 19_000L).map(streak::left))
        assertEquals(listOf(5, 0), listOf(streak.end(), streak.blocks))
    }

    /** Lines as PowderTracker of SkyHanni and PowderMiningTracker of Skyblocker read them. */
    @Test
    fun `chests are counted with what was in them, and nothing after their end`() {
        val chests = Chests()
        val end = "▬".repeat(64)
        val lines = listOf(
            "    Goblin Egg x7",
            "  CHEST LOCKPICKED ",
            "",
            "  REWARDS",
            "    \uE010 Rough Ruby Gemstone x24",
            "    Gemstone Powder x1,056",
            "    Gold Essence",
            end,
            "    Goblin Egg x7",
            "  LOOT CHEST COLLECTED ",
            "    \uE010 Rough Ruby Gemstone x1,000",
            end,
        )
        lines.forEachIndexed { i, line -> chests.read(line, line, i * 10_000L) }
        assertEquals(listOf("Rough Ruby" to 1024L, "Gold Essence" to 1L), chests.loot.map { it.name to it.count })
        // The second chest is 80 seconds after the first, and only a minute of a break counts.
        assertEquals(2.0 to 120.0, chests.count to chests.perHour)
    }
}
