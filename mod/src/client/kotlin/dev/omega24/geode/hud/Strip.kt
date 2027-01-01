package dev.omega24.geode.hud

import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Perf
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.math.ceil

/** The line at the very bottom, and the parts of the middle that stand in it while there is room. */
internal object Strip {
    /** Whether a part that stands on it has its place now. */
    var isHidden = false

    /** The room in the strip; it only gets smaller, so a longer number does not move the bars out and in again. */
    private var gapStart = 0
    private var gapEnd = 0

    fun forget(width: Int) {
        gapStart = 0
        gapEnd = width
    }

    fun draw(frame: HudFrame, entries: List<PlacedPart>) {
        for (entry in entries) {
            Perf.run(entry.scope, Cost.FRAME) {
                entry.lookWhole(frame)
                if (!entry.isShown || isHidden) return@run
                frame.draw(entry, ScreenRectangle(0, frame.height - Hud.STRIP_HEIGHT, entry.width, entry.height))
                gapStart = maxOf(gapStart, entry.part.gapStart)
                gapEnd = minOf(gapEnd, entry.part.gapEnd)
            }
        }
    }

    /** Draws a part inside the strip when there is room for it, else false. */
    fun nest(frame: HudFrame, entry: PlacedPart): Boolean {
        val part = entry.part
        if (!part.inStrip || ChatBox.isOpen || !Hud.hasStrip) return false
        entry.look(part.isHere(frame.isInMenu, isNested = true), frame.canvas.guiScale)
        if (!entry.isShown) return false
        val small = if (part.layout.canShrink) MenuTheme.small(frame.canvas.guiScale) else 1f
        val room = gapEnd - gapStart
        val scale = if (entry.own() <= room) 1f else small
        val width = ceil(entry.own() * scale).toInt()
        if (width > room) return false
        val height = ceil(part.height * scale).toInt()
        val x = ((frame.width - width) / 2).coerceAtMost(gapEnd - width).coerceAtLeast(gapStart)
        val y = frame.height - Hud.STRIP_HEIGHT + (Hud.STRIP_HEIGHT + 2 - height) / 2
        entry.height = height
        if (!isHidden) frame.draw(entry, ScreenRectangle(x, y, width, height), scale)
        return true
    }
}

/** For a part of the strip or of the whole screen, which no column moves. */
internal fun PlacedPart.lookWhole(frame: HudFrame) =
    look((!frame.isInMenu || part.inMenus) && part.layout.isHere, frame.canvas.guiScale)

/** Whether you want it here. In a menu only what stays there, and what is at home in the strip only when [isNested]. */
internal fun HudPart.isHere(isInMenu: Boolean, isNested: Boolean) =
    layout.isHere && (!isInMenu || ((layout.menus?.value ?: inMenus) && (isNested || !inStrip)))
