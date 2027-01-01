package dev.omega24.geode.hud

import dev.omega24.geode.game.Boards

/** For what the parts were arranged. In another window or on another island all of them start anew. */
internal object ArrangedFor {
    private class Arrangement(
        val width: Int,
        val height: Int,
        val guiScale: Int,
        val hasStrip: Boolean,
        val island: String,
    )

    private var ground = Arrangement(0, 0, 0, false, "")

    /** What is open, as far as it says which parts show. */
    private var open = 0

    /** Each of these makes other room, so it has a bit of its own. */
    private fun opened(frame: HudFrame) =
        (if (frame.isInMenu) 1 else 0) + (if (frame.isCovered) 2 else 0) + (if (ChatBox.isOpen) 4 else 0) +
            (if (ChatBox.isTall) 8 else 0) + (if (ChatBox.isOurs) 16 else 0) + (if (Hud.hasHotbar) 32 else 0) +
            (if (Hud.hasLevel) 64 else 0) + (if (GameHud.hasHearts) 128 else 0)

    /** Whether [frame] is for the same as the last one; asked in each, so nothing new is made while it is. */
    fun look(frame: HudFrame) {
        val now = opened(frame)
        if (now != open) frame.isMoved = true
        open = now
        val guiScale = frame.canvas.guiScale
        val isSame = ground.width == frame.width && ground.height == frame.height && ground.guiScale == guiScale
        if (isSame && ground.hasStrip == Hud.hasStrip && ground.island == Boards.place.island) return
        ground = Arrangement(frame.width, frame.height, guiScale, Hud.hasStrip, Boards.place.island)
        Hud.parts.values
            .flatten()
            .forEach { it.forget() }
        GameHud.forget()
        OwnPlaces.isStale = true
        Strip.forget(frame.width)
        ZoneColumns.forget()
        frame.isMoved = true
    }
}
