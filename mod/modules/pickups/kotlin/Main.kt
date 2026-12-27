package dev.omega24.geode.module.pickups

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Gain
import dev.omega24.geode.game.Gains
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.approach
import dev.omega24.geode.hud.show
import net.minecraft.network.chat.Component

/** After Skyblocker's ItemPickupWidget (LGPL-3.0): one line per item, which adds up while it stays. */
class Main : Module() {
    override val page = Page.HUD
    override val title = "Item pickups"
    override val help = "What you just got or lost, at the top left. Sacks count too"

    override fun Scope.start() {
        val sacks by switch("sacks", "Items that go into sacks")
        val losses by switch("losses", "Items that you lose", false)
        val seconds by setting("seconds", "Time on the screen", 4, Kind.Number(1..15, unit = " s"))
        val log = Log { seconds * 1000L }
        Gains.changed.listen {
            if ((sacks || it.source != Gain.Source.SACKS) && (losses || it.count > 0)) log.add(it)
        }
        show(log)
    }
}

private class Log(private val lifetime: () -> Long) : HudPart("pickups", Zone.CORNER, 0) {
    private class Line(val name: String, var count: Int, var time: Long) {
        var text: Component = Component.empty()
        var slide = -20f
    }

    private val lines = mutableListOf<Line>()

    override val width = 160
    override val height get() = lines.size * LINE
    override val visible: Boolean get() {
        val now = System.currentTimeMillis()
        lines.removeIf { now - it.time > lifetime() }
        return lines.isNotEmpty()
    }

    fun add(gain: Gain) {
        val line = lines.firstOrNull { it.name == gain.name && (it.count > 0) == (gain.count > 0) }
            ?: Line(gain.name, 0, 0).also { lines += it }
        line.count += gain.count
        line.time = System.currentTimeMillis()
        val sign = if (line.count > 0) "§a+" else "§c"
        line.text = Theme.paint("$sign${"%,d".format(line.count)} ${line.name}")
        // There is no room for more above the scoreboard; the oldest goes.
        if (lines.size > MOST) lines.remove(lines.minBy { it.time })
    }

    override fun Canvas.draw() {
        lines.forEachIndexed { i, line ->
            line.slide = approach(line.slide, 0f, seconds, 12f)
            text(line.text, line.slide.toInt(), i * LINE)
        }
    }

    private companion object {
        const val LINE = 11
        const val MOST = 3
    }
}
