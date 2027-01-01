package dev.omega24.geode.hud

import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Perf
import dev.omega24.geode.mixin.MenuSizeAccessor
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.util.Util

/** Where the column of each zone stands on the screen, beside the other zones and the open menu. */
internal object ZoneColumns {
    private val laid = HashMap<Zone, Column>()

    /** Where the open menu stands. */
    private var menu: ScreenRectangle? = null

    /** How far to the right the middle may go. */
    private var middleRight = 0

    /** Where the parts of the lower right start, from the top. */
    private var rightTop = 0

    fun forget() = laid.clear()

    /** Notices go around the open menu, so they are worked out again when it has another place or size. */
    fun begin(frame: HudFrame, screen: MenuSizeAccessor?) {
        rightTop = frame.height - Hud.STRIP_HEIGHT
        val now = screen?.run { ScreenRectangle(`geode$left`(), `geode$top`(), `geode$width`(), `geode$height`()) }
        if (laid.isEmpty() || now != menu) frame.isMoved = true
        menu = now
    }

    /** Where a call goes for which there is no room: into the headline of the open menu. */
    fun headline(part: ScreenRectangle) = menu?.run {
        ScreenRectangle(left() + (width() - part.width()) / 2, top() + Space.EDGE, part.width(), part.height())
    } ?: part

    fun draw(frame: HudFrame, zone: Zone, entries: List<PlacedPart>) {
        val column = laid.getOrPut(zone) { Column(zone) }
        val isSame = look(frame, zone, entries, column)
        if (frame.isMoved || !isSame || column.waits(Util.getMillis())) work(frame, zone, entries, column)
        for (i in column.entries.indices) {
            val entry = column.entries[i]
            val at = column.rooms[i] ?: continue
            if (zone == Zone.LEFT) ChatRoom.leftBottom = at.bottom()
            if (zone == Zone.LOW) ChatRoom.lowBottom = frame.height - at.top() + 3
            if (zone == Zone.RIGHT) rightTop = at.top() - HudPositions.GAP
            Hud.taken[entry.part] = at
            Perf.run(entry.scope, Cost.FRAME) { frame.draw(entry, at) }
        }
    }

    /** Looks at all of a column, and draws what stands in the strip. True when all of them have the size of before. */
    private fun look(frame: HudFrame, zone: Zone, entries: List<PlacedPart>, column: Column): Boolean {
        var isSame = true
        var count = 0
        for (entry in entries) {
            Perf.run(entry.scope, Cost.FRAME) {
                val isNested = zone == Zone.MIDDLE && Strip.nest(frame, entry)
                if (isNested != entry.isNested) isSame = false
                entry.isNested = isNested
                if (!isNested) lookOutsideOfStrip(frame, entry)
                if (isNested || (!entry.isShown && !entry.isSample)) return@run
                if (column.entries.getOrNull(count) !== entry || entry.isResized) isSame = false
                count++
            }
        }
        return isSame && count == column.entries.size
    }

    /** There it would lie on the menu. */
    private fun lookOutsideOfStrip(frame: HudFrame, entry: PlacedPart) =
        entry.look(!frame.isCovered && entry.part.isHere(frame.isInMenu, isNested = false), frame.canvas.guiScale)

    /** Works out where a column stands. The chat goes by the middle, also when only a part of the strip has changed. */
    private fun work(frame: HudFrame, zone: Zone, entries: List<PlacedPart>, column: Column) {
        if (zone == Zone.MIDDLE) middleRight = middleRight(frame)
        val menu = menu.takeIf { zone in AROUND_MENU }
        val ofGame = if (zone == Zone.RIGHT) ChatRoom.ofGame(frame) else emptyList()
        val taken = Hud.taken.values + ofGame
        val around = Around(
            frame.canvas.guiScale,
            span(frame, zone),
            if (zone == Zone.LOW) ChatRoom.middleLeft - HudPositions.GAP - Hud.MARGIN else Int.MAX_VALUE,
            if (menu == null) taken else taken + menu,
            { width -> across(frame, zone, width) },
            { zone != Zone.MIDDLE || it.part.kind == PartKind.PASSING || leavesChat(frame, it) },
        )
        val shown = entries.filter { !it.isNested && (it.isShown || it.isSample) }
        if (column.work(shown, around) || zone == Zone.MIDDLE) frame.isMoved = true
    }

    /** From where to where a zone goes, from the top. */
    private fun span(frame: HudFrame, zone: Zone): IntRange {
        val bottom = frame.height
        val low = bottom - floor(zone)
        return when (zone) {
            Zone.LEFT -> belowCorner(frame)..bottom - ChatRoom.lowBottom - LEAST_CHAT
            Zone.NOTES -> Hud.MARGIN..rightTop
            Zone.ALERT -> bottom / 4..low
            Zone.MIDDLE -> bottom / 2 + CROSSHAIR..low
            Zone.LOW -> Hud.MARGIN..minOf(low, bottom - ChatRoom.lowFloor)
            Zone.CORNER, Zone.TOP, Zone.RIGHT, Zone.STRIP, Zone.GAME, Zone.OVER -> Hud.MARGIN..low
        }
    }

    /** How much of the bottom is not for our parts: the strip, or the hotbar of the game in the middle. */
    private fun floor(zone: Zone): Int {
        val strip = if (Hud.hasStrip) Hud.STRIP_HEIGHT else 0
        val isOverHotbar = zone == Zone.MIDDLE && Hud.hasHotbar
        val high = if (isOverHotbar) GameHud.high(!VanillaHud.covers(VanillaHudElements.INFO_BAR)) else 0
        if (high > 0) return strip + high
        return if (Hud.hasStrip) Hud.STRIP_HEIGHT + 3 else Hud.MARGIN
    }

    /** Where the left column can start. */
    private fun belowCorner(frame: HudFrame) = frame.zones[Zone.CORNER]?.maxOf { below(frame, it.part) } ?: Hud.MARGIN

    private fun below(frame: HudFrame, part: HudPart): Int {
        if (!part.layout.isHere || part.reserved <= 0) return Hud.MARGIN
        return Hud.MARGIN + frame.size(part, part.reserved + 2 * part.beyond) + HudPositions.GAP
    }

    /** Where a part of this [width] stands from the left. On a narrow screen the middle gives way to the others. */
    fun across(frame: HudFrame, zone: Zone, width: Int): Int {
        val middle = (frame.width - width) / 2
        return when (zone) {
            Zone.LEFT, Zone.CORNER, Zone.LOW -> Hud.MARGIN
            Zone.ALERT, Zone.TOP -> middle
            Zone.MIDDLE -> minOf(middle, middleRight - width)
            Zone.RIGHT, Zone.NOTES -> frame.width - width - Hud.MARGIN
            Zone.STRIP, Zone.GAME, Zone.OVER -> 0
        }
    }

    private fun leavesChat(frame: HudFrame, entry: PlacedPart): Boolean {
        val least = if (ChatBox.isOurs) ChatRoom.ENOUGH_WIDE + HudPositions.GAP else Hud.MARGIN
        return across(frame, Zone.MIDDLE, entry.width) >= least
    }

    /** How far the middle may go: to the parts at the lower right, also to those that are not there now. */
    private fun middleRight(frame: HudFrame): Int {
        val most = frame.zones[Zone.RIGHT]?.maxOf {
            if (it.isShown) it.width else frame.size(it.part, it.part.fullWidth)
        } ?: return frame.width - Hud.MARGIN
        return frame.width - Hud.MARGIN - most - HudPositions.GAP
    }

    /** Four lines of chat, and what stands between them and the column. */
    private const val LEAST_CHAT = 42
    private const val CROSSHAIR = 8

    /** What comes at any time or stands where a tall menu reaches, and so must not lie on an open menu. */
    private val AROUND_MENU = setOf(Zone.RIGHT, Zone.NOTES, Zone.ALERT, Zone.MIDDLE)
}
