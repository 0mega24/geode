package dev.omega24.geode

import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Bodies
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Look.look
import dev.omega24.geode.hud.Row
import dev.omega24.geode.module.boss.Slayer
import dev.omega24.geode.module.damage.Splash
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class LookTest {
    @Test
    fun `equal lines of a card become one`() {
        val forges =
            listOf("§5Refined Mithril" to "§b5h", "§5Refined Mithril" to "§b5h", "§6Refined Titanium" to "§b11h")
        val merged = Row.merge(forges.map { (name, time) -> Row(name, time) })
        assertEquals(listOf("§f2x §5Refined Mithril", "§6Refined Titanium"), merged.map { it.left })
    }

    @Test
    fun `damage gets short and names stay`() {
        assertEquals("§712.3M", Splash.shorten("§712,345,678"))
        assertEquals("✧1,234✧", Splash.shorten("§f✧§e1§6,§c234§f✧")!!.replace(Regex("§."), ""))
        assertNull(Splash.shorten("§aGoblin §c1,200❤"))
    }

    @Test
    fun `the body colour can be set before the game has textures`() {
        Bodies.detail = 0.2f
        assertEquals(0.2f, Bodies.detail)
    }

    @Test
    fun `asking for a key that nobody knows is not an error`() {
        for (name in listOf("", "c", "key.keyboard.nothing", "key.keyboard.99999")) assertFalse(Incoming.isDown(name))
    }

    @Test
    fun `a look that fails stops its module once, and the game sees its own`() {
        fun fails(start: Scope.() -> Unit, ask: () -> Unit) {
            val failed = ArrayList<Throwable>()
            lateinit var scope: Scope
            scope = Scope("broken") {
                failed += it
                scope.stop()
            }
            scope.start()
            repeat(3) { ask() }
            assertEquals(listOf("oops"), failed.map { it.message })
        }
        fails({ look(Look::zoom) { error("oops") } }) { assertEquals(1f, Look.zoom()) }
        fails({ look(Look::hidesParticle) { _: String -> error("oops") } }) { assertFalse(Look.hidesParticle("flame")) }
        fails({ look(Look::turn) { _, _ -> error("oops") } }) { assertFalse(Look.turn(1.0, 1.0)) }
    }

    @Test
    fun `the health of a slayer boss is read`() {
        assertEquals(1_250_000.0 to 2_000_000.0, Slayer.health("☠ Sven Packmaster III 1.25M/2M❤"))
        assertEquals("Sven Packmaster III", Slayer.name("☠ Sven Packmaster III 1.25M/2M❤"))
        assertEquals(640_000.0 to 0.0, Slayer.health("☠ Revenant Horror IV 640k❤"))
        assertEquals(45.0 to 0.0, Slayer.health("☠ Voidgloom Seraph IV 45 Hits"))
        assertNull(Slayer.health("03:12"))
    }
}
