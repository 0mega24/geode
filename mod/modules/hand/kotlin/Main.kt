package dev.omega24.geode.module.hand

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Look.look
import dev.omega24.geode.hud.Theme
import net.minecraft.util.ARGB

class Main : Module() {
    override val page = Page.LOOK
    override val title = "Held item"
    override val help = "Where the item in your hand is, how large it is and how it swings; the colour of a hit"

    override fun Scope.start() {
        lateinit var apply: () -> Unit

        fun number(name: String, title: String, range: IntRange, default: Int, step: Int, unit: String) =
            setting(name, title, default, Kind.Number(range, step, unit)) { apply() }

        val size = number("size", "Size", 20..200, 100, 5, "%")
        val x = number("x", "To the side", -100..100, 0, 5, "")
        val y = number("y", "Up", -100..100, 0, 5, "")
        val z = number("z", "Closer to you", -100..100, 0, 5, "")
        val swing = number("swing", "Length of a swing, 0 is normal", 0..20, 0, 1, " ticks")
        apply = {
            Look.hand = Look.Hand(x.value / 100f, y.value / 100f, z.value / 100f, size.value / 100f, swing.value)
        }
        apply()
        onStop { Look.hand = null }

        val pace by switch("pace", "The swing in time with the blocks that you break")
        val digging = Digging()
        Incoming.tick.listen(digging::tick)
        look(Look::swing) { if (pace && Boards.place.inSkyBlock) digging.swing(it) else null }
        val still by switch("still", "The hand stays up when only the text of its item changes, such as fuel")
        look(Look::holdsStill) { still }

        lateinit var tint: () -> Unit
        val hit =
            setting("hit", "Colour over a mob that you hit", "game", Kind.Choice(listOf("game", "off") + Theme.names)) {
                tint()
            }
        val strength = setting("hitStrength", "How strong that colour is", 30, Kind.Number(10..100, 5, "%")) { tint() }
        tint = {
            Look.hitColor = when (hit.value) {
                "game" -> null
                "off" -> NOTHING
                else -> Theme.named(hit.value)?.let { ARGB.color(255 - strength.value * 255 / 100, it) }
            }
        }
        if (hit.value != "game") tint()
        onStop { if (Look.hitColor != null) Look.hitColor = null }
    }

    private companion object {
        /** The game takes the alpha as how much of the mob is left. */
        const val NOTHING = -1
    }
}
