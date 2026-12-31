package dev.omega24.geode

import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look
import dev.omega24.geode.hud.CardRow
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

class LookTest {
    @Test
    fun `equal lines of a card become one`() {
        val forges =
            listOf("§5Refined Mithril" to "§b5h", "§5Refined Mithril" to "§b5h", "§6Refined Titanium" to "§b11h")
        val merged = CardRow.merge(forges.map { (name, time) -> CardRow(name, time) })
        assertEquals(listOf("§f2x §5Refined Mithril", "§6Refined Titanium"), merged.map { it.left })
    }

    private class Broken(val start: Scope.() -> Unit, val ask: () -> Any)

    /** What the game sees after its module failed, and how often the module was stopped. */
    @TestFactory
    fun `a look that fails stops its module once, and the game sees its own`() = table(
        Case(
            "a number",
            Broken({ look(WorldRenderTweaks::zoom) { error("oops") } }) { WorldRenderTweaks.zoom() },
            1f to 1,
        ),
        Case(
            "a question",
            Broken({
                look(WorldRenderTweaks::hidesParticle) { _: String -> error("oops") }
            }) { WorldRenderTweaks.hidesParticle("flame") },
            false to 1,
        ),
        Case(
            "a move",
            Broken({ look(WorldRenderTweaks::turn) { _, _ -> error("oops") } }) { WorldRenderTweaks.turn(1.0, 1.0) },
            false to 1,
        ),
    ) { broken ->
        var stops = 0
        lateinit var scope: Scope
        scope = Scope("broken") {
            stops++
            scope.stop()
        }
        broken.start(scope)
        List(3) { broken.ask() }.last() to stops
    }
}
