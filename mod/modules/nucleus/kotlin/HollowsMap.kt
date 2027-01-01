package dev.omega24.geode.module.nucleus

import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.util.ARGB
import kotlin.math.PI
import dev.omega24.geode.hud.Zone as HudZone

/**
 * The Crystal Hollows from above: the four parts, you, the places that you know of and all other signs. It knows
 * nothing that you did not see or read. Below the four parts the Magma Fields are one. After CrystalsHudWidget of Skyblocker (LGPL-3.0).
 */
class HollowsMap(private val isOn: () -> Boolean, private val places: Places) : HudPart("map", HudZone.NOTES, 6) {
    override val title get() = "Map of the Hollows"
    override val kind get() = PartKind.PICTURE
    override val hasCard get() = true
    override val hasMenuChoice get() = true
    override val inMenus get() = false
    override val width = SIZE + 2 * SIDE
    override val height = SIZE + 2 * SIDE
    override val visible get() = isOn() && Boards.place.island == HOLLOWS

    override fun Canvas.draw() {
        val player = Minecraft.getInstance().player ?: return
        if (card) tile(width, height)
        at(SIDE.toFloat(), SIDE.toFloat()) {
            if (player.y < MAGMA) {
                fill(0, 0, SIZE, SIZE, faint(Theme.red))
                name("Magma Fields", SIZE / 2, 0)
            } else {
                part("Jungle", 0, 0, Theme.purple)
                part("Mithril", HALF, 0, Theme.green)
                part("Goblins", 0, HALF, Theme.coins)
                part("Precursor", HALF, HALF, Theme.aqua)
            }
            val middle = place(NUCLEUS_START).toInt()
            val wide = place(NUCLEUS_END).toInt() - middle
            fill(middle, middle, wide, wide, faint(Theme.text))
            for (sign in Waypoints.all) dot(sign.at.x, sign.at.z, 3, sign.color)
            for ((place, where) in places.found) dot(where.x, where.z, if (place.isSmall) 3 else 5, place.color())
            arrow(player.x, player.z, player.yRot)
        }
    }

    private fun Canvas.part(name: String, x: Int, y: Int, color: Int) {
        fill(x, y, HALF, HALF, faint(color))
        name(name, x + HALF / 2, if (y == 0) 0 else SIZE - NAME)
    }

    private fun Canvas.name(name: String, middle: Int, y: Int) = at(middle.toFloat(), y + 2f, SMALL) {
        text(name, -font.width(name) / 2, 0, Theme.quiet)
    }

    private fun Canvas.dot(x: Int, z: Int, size: Int, color: Int) {
        val left = place(x.toDouble()).toInt() - size / 2
        val top = place(z.toDouble()).toInt() - size / 2
        fill(left - 1, top - 1, size + 2, size + 2, Theme.meter)
        fill(left, top, size, size, color)
    }

    /** A [turn] of zero looks south, which is down. */
    private fun Canvas.arrow(x: Double, z: Double, turn: Float) = at(place(x), place(z)) {
        graphics.pose().rotate(((turn + 180) * PI / 180).toFloat())
        fill(-1, -4, 2, 2, Theme.text)
        fill(-2, -2, 4, 2, Theme.text)
        fill(-3, 0, 6, 2, Theme.text)
    }

    private fun faint(color: Int) = ARGB.color(FAINT, color)

    companion object {
        const val HOLLOWS = "Crystal Hollows"
        const val SIZE = 100
        private const val HALF = SIZE / 2
        private const val SIDE = 5
        private const val SMALL = 0.75f
        private const val NAME = 10
        private const val FAINT = 0x40

        /** From 202 to 823 in both directions. */
        val SIDES = 202..823
        private const val LENGTH = 621.0
        private const val NUCLEUS_START = 463.0
        private const val NUCLEUS_END = 563.0
        private const val MAGMA = 64

        /** Where [at] stands on the map, for x and for z; what is outside of the Hollows stands at the edge. */
        fun place(at: Double) = ((at - SIDES.first) / LENGTH * SIZE).toFloat().coerceIn(0f, SIZE.toFloat())
    }
}
