package dev.omega24.geode.module.strip

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.SidebarLine
import dev.omega24.geode.game.SidebarLine.Kind
import dev.omega24.geode.game.Sidebars
import dev.omega24.geode.game.Stats
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.show
import net.minecraft.network.chat.Component

/** Purse, bits, area, date and time in one line at the bottom edge. */
class Main : Module() {
    override val help = "purse, bits, area and time along the bottom"

    override fun Scope.start() {
        Sidebars.own(this, Kind.PURSE, Kind.BITS, Kind.AREA, Kind.DATE, Kind.TIME)
        val strip = Strip()
        strip.read(Stats.sidebar)
        Stats.sidebarRead.listen(strip::read)
        Theme.changed.listen { strip.read(Stats.sidebar) }
        show(strip)
    }
}

private class Strip : HudPart("strip", Zone.STRIP, 0) {
    override val width get() = 0
    override val height get() = Hud.STRIP_HEIGHT

    override val visible get() = purse.isNotEmpty() || time.isNotEmpty()

    private var purse = ""
    private var bits = ""
    private var area: Component = Component.empty()
    private var date = ""
    private var time = ""

    fun read(lines: List<SidebarLine>) {
        fun value(kind: Kind) = lines.firstOrNull { it.kind == kind }?.value.orEmpty()
        purse = value(Kind.PURSE)
        bits = value(Kind.BITS)
        // The area keeps the colour that Hypixel gives it.
        area = Theme.paint(
            lines
                .firstOrNull { it.kind == Kind.AREA }
                ?.text
                ?.trim()
                ?.replace(SIGN, "")
                .orEmpty(),
        )
        date = value(Kind.DATE)
        time = value(Kind.TIME)
    }

    override fun Canvas.draw() {
        val right = graphics.guiWidth()
        fill(0, 0, right, Hud.STRIP_HEIGHT, Theme.strip)
        var x = SIDE

        fun put(label: String, value: String, color: Int) {
            if (value.isEmpty()) return
            text(label, x, TOP, Theme.quiet)
            x += font.width(label)
            text(value, x, TOP, color)
            x += font.width(value) + APART
        }
        put("Purse ", purse, Theme.coins)
        put("Bits ", bits, Theme.aqua)
        text(area, x, TOP)
        if (time.isEmpty()) return
        val night = if (time.endsWith("pm")) hour() in 7..11 else hour() < 6 || hour() == 12
        sign(right - SIDE - 8, 4, night)
        val timeX = right - SIDE - 12 - font.width(time)
        text(time, timeX, TOP, Theme.quiet)
        textRight(date, timeX - 4, TOP)
    }

    private fun hour() = time.substringBefore(':').toIntOrNull() ?: 0

    /** A small sun or moon out of single pixels. */
    private fun Canvas.sign(x: Int, y: Int, night: Boolean) {
        val color = if (night) Theme.aqua else Theme.title
        val rows = if (night) MOON else SUN
        for ((dy, row) in rows.withIndex()) {
            for ((dx, pixel) in row.withIndex()) if (pixel == '#') fill(x + dx, y + dy, 1, 1, color)
        }
    }

    private companion object {
        const val SIDE = 7
        const val TOP = 4
        const val APART = 14
        val SIGN = Regex("""(?:§.)*[\uE067\uE020⏣ф] ?""")
        val SUN = listOf("#..##..#", "........", "..####..", "#.####.#", "#.####.#", "..####..", "........", "#..##..#")
        val MOON =
            listOf("...###..", "....###.", ".....###", ".....###", ".....###", "#...###.", ".#####..", "..###...")
    }
}
