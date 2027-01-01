package dev.omega24.geode.hud

import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Perf
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.math.ceil

/** The parts that you put somewhere yourself. Where they go is worked out only when one or the screen has changed. */
internal object OwnPlaces {
    var isStale = true

    fun draw(frame: HudFrame) {
        if (Hud.placed.isEmpty()) return
        for (entry in Hud.placed) {
            Perf.run(entry.scope, Cost.FRAME) {
                entry.part.isPlaced = true
                entry.look(entry.part.layout.isHere, frame.canvas.guiScale)
                isStale = wish(entry) || isStale
            }
        }
        if (isStale) {
            isStale = false
            frame.isMoved = true
            arrange(frame)
        }
        for (entry in Hud.placed) entry.room?.let { draw(frame, entry, it) }
    }

    /** Notes what a part would like to have; true when that is new. */
    private fun wish(entry: PlacedPart): Boolean {
        val part = entry.part
        if (entry.isShown) {
            entry.mostWidth = maxOf(entry.mostWidth, entry.width)
            entry.mostHeight = maxOf(entry.mostHeight, entry.height)
        }
        val width = maxOf(entry.mostWidth, if (entry.isSample) entry.width else 0)
        val height = maxOf(entry.mostHeight, if (entry.isSample) entry.height else 0)
        val least = part.least?.let { minOf(height, ceil(it * entry.scale).toInt()) } ?: height
        val place = part.layout.free?.takeIf { part.layout.isHere && width > 0 && height > 0 }
        if (isSame(entry.wish, place, width, height, least)) return false
        entry.wish = place?.let { HudPositions.Wish(it, width, height, least, part.weight) }
        return true
    }

    private fun isSame(was: HudPositions.Wish?, place: HudPosition?, width: Int, height: Int, least: Int): Boolean {
        if (was == null || place == null) return was == null && place == null
        return was.place == place && was.width == width && was.height == height && was.least == least
    }

    /** A hidden part says no size, so it keeps its step and the room of before. */
    private val PlacedPart.isThere get() = isShown || isSample

    private fun arrange(frame: HudFrame) {
        Hud.placed.forEach { it.room = null }
        val asking = Hud.placed.filter { it.wish != null }
        val (area, limit) = Hud.area(frame.width, frame.height) to Hud.limit(frame.width, frame.height)

        fun rooms(): List<ScreenRectangle?> {
            val found = HudPositions.arrange(asking.mapNotNull { it.wish }, area, limit).iterator()
            return asking.map { it.wish?.let { found.next() } }
        }
        var rooms = rooms()
        HudSpace.choose(asking.map { if (it.isShown) it.last else 0 }) { steps ->
            asking.zip(steps).filter { (entry, step) -> entry.isThere && entry.step != step }.forEach { (entry, step) ->
                entry.step = step
                entry.mostWidth = 0
                entry.mostHeight = 0
                entry.measure(frame.canvas.guiScale)
                wish(entry)
            }
            rooms = rooms()
            asking.indices.all { rooms[it]?.height() == asking[it].wish?.height }
        }
        rooms.forEachIndexed { i, room -> asking[i].room = room }
    }

    /** The open chat needs its side, as it does without a placed part. */
    private fun isBehindChat(room: ScreenRectangle) =
        ChatBox.isOurs && ChatBox.isTall && room.left() < ChatBox.right

    private fun draw(frame: HudFrame, entry: PlacedPart, room: ScreenRectangle) {
        if (isBehindChat(room)) return
        Hud.taken[entry.part] = room
        val place = entry.wish?.place
        if (place == null || !entry.isThere) return
        val height = minOf(entry.height, room.height())
        val at = ScreenRectangle(
            room.left() + place.side.start(room.width(), entry.width),
            if (place.level == HudPosition.Side.END) room.bottom() - height else room.top(),
            entry.width,
            height,
        )
        Perf.run(entry.scope, Cost.FRAME) {
            if (!entry.part.slides) return@run frame.draw(entry, at)
            frame.canvas.graphics.clip(around(entry.part, at)) { frame.draw(entry, at) }
        }
    }

    /** What slides in must not show farther out than this. */
    private fun around(part: HudPart, at: ScreenRectangle): ScreenRectangle {
        val lifted = EditedHud.liftedWith(part)
        return ScreenRectangle(
            at.left() + (lifted?.x ?: 0) - Hud.MARGIN,
            at.top() + (lifted?.y ?: 0) - Hud.MARGIN,
            at.width() + 2 * Hud.MARGIN,
            at.height() + 2 * Hud.MARGIN,
        )
    }
}
