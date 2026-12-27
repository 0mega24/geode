package dev.omega24.geode.module.hand

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Look

class Main : Module() {
    override val page = Page.LOOK
    override val title = "Held item"
    override val help = "Where the item in your hand is, how large it is and how fast it swings"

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
    }
}
