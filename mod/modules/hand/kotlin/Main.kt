package dev.omega24.geode.module.hand

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.VANILLA
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.loader.MixinCalls
import net.minecraft.util.ARGB

class Main : Module() {
    override val title = "Held item"

    override fun Scope.start() {
        lateinit var apply: () -> Unit

        fun number(name: String, title: String, range: IntRange, default: Int, step: Int, unit: String) =
            setting(name, title, default, Kind.Number(range, step, unit)) { apply() }

        val size = number("size", "Size", 20..200, 100, 5, "%")
        val x = number("x", "To the side", -100..100, 0, 5, "")
        val y = number("y", "Up", -100..100, 0, 5, "")
        val z = number("z", "Closer to you", -100..100, 0, 5, "")
        val swing = number("swing", "Swing length (0 = vanilla)", 0..20, 0, 1, " ticks")
        apply = {
            WorldRenderTweaks.hand =
                MixinCalls.Hand(x.value / 100f, y.value / 100f, z.value / 100f, size.value / 100f, swing.value)
        }
        apply()
        onStop { WorldRenderTweaks.hand = null }

        val pace by switch("pace", "Swing with block breaking")
        val digging = Digging()
        GameEvents.tick.listen(digging::tick)
        look(WorldRenderTweaks::swing) { if (pace && Boards.place.inSkyBlock) digging.swing(it) else null }
        val still by switch("still", "Hand stays up when item text changes")
        look(WorldRenderTweaks::holdsStill) { still }

        lateinit var tint: () -> Unit
        val hit =
            setting("hit", "Hit mob colour", VANILLA, Kind.Choice(listOf(VANILLA, "off") + Theme.names, OLD)) {
                tint()
            }
        val strength = setting("hitStrength", "Hit mob colour strength", 30, Kind.Number(10..100, 5, "%")) { tint() }
        tint = {
            WorldRenderTweaks.hitColor = when (hit.value) {
                VANILLA -> null
                "off" -> NOTHING
                else -> Theme.named(hit.value)?.let { ARGB.color(255 - strength.value * 255 / 100, it) }
            }
        }
        if (hit.value != VANILLA) tint()
        onStop { if (WorldRenderTweaks.hitColor != null) WorldRenderTweaks.hitColor = null }
    }

    private companion object {
        val OLD = mapOf("game" to VANILLA)

        /** The game takes the alpha as how much of the mob is left. */
        const val NOTHING = -1
    }
}
