package dev.omega24.geode

import dev.omega24.geode.data.Spot
import dev.omega24.geode.module.luck.Chance
import dev.omega24.geode.module.outline.Precise
import dev.omega24.geode.module.paths.Work
import dev.omega24.geode.module.puzzles.Arrows
import dev.omega24.geode.module.puzzles.Riddle
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Answers that somebody acts on. */
class MiningTest {
    @Test
    fun `chances as worked out by hand`() {
        val chance = Chance(1 / 500.0)
        assertEquals(.002, chance.after(1), 1e-9)
        assertEquals(.095253, chance.after(50), 1e-6)
        assertEquals(.632489, chance.after(500), 1e-6)
        assertEquals(listOf(347L, 1151L, 1497L), listOf(.5, .9, .95).map(chance::tries))
        // 60% with 100 Magic Find is one for sure and another one in five tries.
        val sure = Chance(.6, 100)
        assertEquals(1.0, sure.after(1))
        assertEquals(12.0, sure.expected(10), 1e-9)
        assertEquals("§f0.5% §7for each try", Chance.answer("1/500 mf 150")?.lines()?.first())
        for (wrong in listOf("", "1/0", "200%", "1/500 many")) assertNull(Chance.answer(wrong), wrong)
    }

    @Test
    fun `how lucky you are`() {
        // Two coins, one head: a quarter has none, a quarter has both.
        assertEquals(.25 to .25, Chance(.5).luck(2, 1))
        // 150% is one for sure, and half of all tries give two.
        assertEquals(.25 to .25, Chance(1.5).luck(2, 3))
        // 100,000 tries with one drop: far too unlikely for a plain product.
        assertEquals(1.0, Chance(1 / 50.0).luck(100_000, 1).second, 1e-9)
        val answer = Chance.answer("1/500 Ghost meter 50% got 2") { if (it == "ghost") 500 else null }!!.lines()
        assertEquals("§f0.4% §7for each try", answer[0])
        assertEquals("§7With §f2§7: §a40.546% §7have fewer, §c32.332% §7have more", answer[2])
    }

    @Test
    fun `the riddles of the Dwarven Mines`() {
        assertEquals(BlockPos(182, 195, 138), Arrows.read("[NPC] Puzzler: ◀▲◀▲▲▶▶◀▲▼"))
        assertNull(Arrows.read("[NPC] Puzzler: ▲▲"))
        val riddle = Riddle.read("[NPC] Fetchur: theyre green and some dudes trade stuff for it")
        assertEquals("§eFetchur §7wants §f50 Emerald §7you have §c3", riddle?.answer(3))
        assertNull(Riddle.read("[NPC] Fetchur: thanks thats probably what i needed"))
    }

    @Test
    fun `a commission goes to the place that it names`() {
        val spots = listOf(
            Spot("Royal Mines", setOf("area"), BlockPos(1, 0, 0)),
            Spot("Goblin", setOf("grind_mobs"), BlockPos(2, 0, 0)),
            Spot("Goblin Burrows", setOf("area"), BlockPos(3, 0, 0)),
            Spot("§8Onyx Gemstone", setOf("grind_ores"), BlockPos(4, 0, 0)),
            Spot("Royal", setOf("npc"), BlockPos(5, 0, 0)),
        )

        fun place(name: String) = Work.spots(name, spots).map { it.at.x }
        assertEquals(listOf(1), place("Royal Mines Titanium"))
        assertEquals(listOf(2), place("Goblin Slayer"))
        assertEquals(listOf(3), place("Goblin Burrows Mithril"))
        assertEquals(listOf(4), place("Onyx Gemstone Collector"))
        assertEquals(emptyList(), place("Lucky Raffle"))
    }

    @Test
    fun `the next place is not the one that you come from`() {
        val all = listOf(0, 3, 20, 40).map { BlockPos(it, 0, 0) }

        fun pick(vararg been: Int) = Work.pick(all, been.map { BlockPos(it, 0, 0) }) { it }?.x
        assertEquals(0, pick())
        // The second is a part of the same vein.
        assertEquals(20, pick(0))
        assertEquals(40, pick(0, 20))
        // All were shown, so it starts again.
        assertEquals(0, pick(0, 20, 40))
        assertEquals(20, pick(20, 40, 0))
        assertEquals("Amber", Work.gem("Amber Gemstone Collector"))
        assertEquals(null, Work.gem("Amber Crystal Hunter"))
    }

    @Test
    fun `the spot of Precision Mining lies on the side of your block`() {
        val block = AABB(BlockPos(73, 208, -27))

        // From a recording: particles stand 0.1 before the side.
        val north = Precise.on(block, Vec3(73.617, 208.338, -27.1))!!
        assertEquals(-27.0, north.maxZ, 0.02)
        assertEquals(73.617, north.center.x, 0.001)
        assertEquals(208.338, north.center.y, 0.001)
        assertTrue(north.zsize < 0.02 && north.xsize > 0.2 && north.ysize == north.xsize)
        val top = Precise.on(block, Vec3(73.95, 209.1, -26.5))!!
        assertTrue(top.minY >= 209.0 && top.ysize < 0.02)
        assertEquals(74.0, top.maxX, 0.01, "it stays on the side")
        // That of the block beside it, one inside, and one far away.
        assertEquals(null, Precise.on(block, Vec3(74.617, 208.338, -27.1)))
        assertEquals(null, Precise.on(block, Vec3(73.5, 208.5, -26.5)))
        assertEquals(null, Precise.on(block, Vec3(73.5, 209.6, -26.5)))
    }
}
