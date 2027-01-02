package dev.omega24.geode

import dev.omega24.geode.module.dungeons.Lever
import dev.omega24.geode.module.dungeons.WaterPlan
import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import kotlin.test.assertEquals

class WaterPlanTest {
    init {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
    }

    /** Board 2 with the doors 0, 3 and 4 shut, from Skyblocker (LGPL-3.0). */
    private val times = mapOf(
        "water" to listOf(0.0),
        "emerald" to listOf(0.0, 1.2),
        "quartz" to listOf(0.0, 9.4),
        "coal" to listOf(0.0),
    )

    private fun texts(plan: WaterPlan) = plan.steps().mapIndexed { i, step -> "${step.lever} ${step.text(i + 1)}" }

    private fun plan(used: List<Lever> = emptyList(), vararg clicks: Lever) =
        WaterPlan(times, used).also { clicks.forEach(it::use) }

    private val later = listOf("WATER", "EMERALD", "QUARTZ")

    @TestFactory
    fun `each lever in its order`() = table(
        Case("as it came", plan(), listOf("COAL", "QUARTZ", "EMERALD") + later),
        Case("one is done", plan(emptyList(), Lever.QUARTZ), listOf("COAL", "EMERALD") + later),
        Case(
            "a wrong one goes back",
            plan(emptyList(), Lever.GOLD),
            listOf("COAL", "GOLD", "QUARTZ", "EMERALD") + later,
        ),
        Case("one was used before", plan(listOf(Lever.COAL)), listOf("QUARTZ", "EMERALD") + later),
        Case("one to put back", plan(listOf(Lever.DIAMOND)), listOf("COAL", "QUARTZ", "DIAMOND", "EMERALD") + later),
    ) { plan -> plan.steps().map { it.lever.name } }

    @Test
    fun `it counts down from the water on`() {
        val plan = plan(emptyList(), Lever.COAL, Lever.QUARTZ, Lever.EMERALD)
        repeat(40) { plan.serverTick() }
        assertEquals(listOf("WATER Click", "EMERALD 2  1.2s", "QUARTZ 3  9.4s"), texts(plan))
        plan.use(Lever.WATER)
        repeat(10) { plan.serverTick() }
        assertEquals(listOf("EMERALD 1  0.7s", "QUARTZ 2  8.9s"), texts(plan))
        repeat(14) { plan.serverTick() }
        assertEquals(listOf("EMERALD Click", "QUARTZ 2  8.2s"), texts(plan))
        plan.use(Lever.EMERALD)
        assertEquals(listOf("QUARTZ 1  8.2s"), texts(plan))
        assertEquals(false, plan.use(Lever.WATER), "the water was turned off")
    }
}
