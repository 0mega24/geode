package dev.omega24.geode.module.dungeons

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import net.minecraft.client.Minecraft
import net.minecraft.world.level.material.MapColor

/** The rooms of the dungeon in the colours of the game's own map, with you and your party. */
class MapPart(private val map: RoomMap, private val isOn: () -> Boolean) : HudPart("rooms", Zone.NOTES, -1) {
    private var shown: Rooms? = null
    private var picture = Shape(0, 0, 0)
    private var you = arrow(Theme.text)
    private var mate = arrow(Theme.aqua)

    override val title get() = "Dungeon map"
    override val kind get() = PartKind.PICTURE
    override val hasCard get() = true
    override val inMenus get() = false
    override val width get() = (map.rooms?.width ?: 0) + 2 * SIDE
    override val height get() = (map.rooms?.height ?: 0) + 2 * SIDE
    override val visible get() = map.rooms != null && isOn()

    /** The colours are others now. */
    fun paint() {
        shown = null
        you = arrow(Theme.text)
        mate = arrow(Theme.aqua)
    }

    override fun Canvas.draw() {
        val rooms = map.rooms ?: return
        if (rooms !== shown) {
            shown = rooms
            picture = picture(rooms)
        }
        if (card) tile(width, height)
        at(SIDE.toFloat(), SIDE.toFloat()) {
            picture.draw(graphics)
            for (at in map.mates) stand(mate, rooms, at)
            val player = Minecraft.getInstance().player ?: return@at
            stand(you, rooms, Mate(rooms.grid.x(player.x), rooms.grid.y(player.z), player.yRot))
        }
    }

    /** A turn of zero looks south, which is down. */
    private fun Canvas.stand(arrow: Shape, rooms: Rooms, at: Mate) {
        val x = (at.x - rooms.left).coerceIn(0f, rooms.width.toFloat())
        val y = (at.y - rooms.top).coerceIn(0f, rooms.height.toFloat())
        at(x, y) {
            graphics.pose().rotate(Math.toRadians(at.turn + 180.0).toFloat())
            graphics.pose().translate(-ARROW_WIDTH / 2f, -ARROW_HEIGHT / 2f)
            arrow.draw(graphics)
        }
    }

    private companion object {
        const val SIDE = 5
        const val DOOR = 6
        const val WITHER = 119
        const val ARROW_WIDTH = 6
        const val ARROW_HEIGHT = 8

        // 36 fields with up to four pieces, 60 doors of two, and a sign of two times 16 dots in each field.
        const val MOST = 36 * 4 + 60 * 2 + 36 * 32
        val TICK = listOf("......#", ".....##", "#...##.", "##.##..", ".###...", "..#....")
        val CROSS = listOf("#...#", "##.##", ".###.", "##.##", "#...#")
        val QUESTION = listOf(".##.", "#..#", "...#", "..#.", "....", "..#.")

        fun arrow(color: Int) = Shape(ARROW_WIDTH, ARROW_HEIGHT, 4).apply {
            fill(1, 0, 4, 2, Theme.BLACK)
            fill(0, 2, 6, 6, Theme.BLACK)
            fill(2, 1, 2, 2, color)
            fill(1, 3, 4, 4, color)
        }

        fun picture(rooms: Rooms) = Shape(rooms.width, rooms.height, MOST).apply {
            val size = rooms.grid.size
            val gap = RoomGrid.GAP
            for (door in rooms.doors) door(rooms, door)
            for (field in rooms.fields) {
                val x = rooms.grid.x(field.x) - rooms.left
                val y = rooms.grid.y(field.y) - rooms.top
                val color = MapColor.getColorFromPackedId(field.color)
                fill(x, y, size, size, color)
                if (Joint.RIGHT in field.joints) fill(x + size, y, gap, size, color)
                if (Joint.BELOW in field.joints) fill(x, y + size, size, gap, color)
                if (Joint.ACROSS in field.joints) fill(x + size, y + size, gap, gap, color)
                sign(field.sign ?: continue, x + size / 2, y + size / 2)
            }
        }

        /** The black one of the Wither has a light edge, as the card is dark too. */
        private fun Shape.door(rooms: Rooms, door: RoomDoor) {
            val color = MapColor.getColorFromPackedId(door.color)
            if (door.color == WITHER) door(rooms, door, DOOR + 2, Theme.quiet)
            door(rooms, door, DOOR, color)
        }

        private fun Shape.door(rooms: Rooms, door: RoomDoor, wide: Int, color: Int) {
            val size = rooms.grid.size
            val beside = (size - wide) / 2
            val x = rooms.grid.x(door.x) - rooms.left
            val y = rooms.grid.y(door.y) - rooms.top
            if (door.isBelow) {
                fill(x + beside, y + size, wide, RoomGrid.GAP, color)
            } else {
                fill(x + size, y + beside, RoomGrid.GAP, wide, color)
            }
        }

        private fun Shape.sign(sign: RoomSign, x: Int, y: Int) {
            val (rows, color) = when (sign) {
                RoomSign.CLEARED -> TICK to Theme.text
                RoomSign.DONE -> TICK to Theme.green
                RoomSign.FAILED -> CROSS to Theme.red
                RoomSign.UNKNOWN -> QUESTION to Theme.quiet
            }
            val left = x - rows[0].length / 2
            val top = y - rows.size / 2
            for ((shift, tint) in listOf(1 to Theme.BLACK, 0 to color)) {
                for (at in 0 until rows.size * rows[0].length) {
                    val (down, right) = at / rows[0].length to at % rows[0].length
                    if (rows[down][right] == '#') fill(left + right + shift, top + down + shift, 1, 1, tint)
                }
            }
        }
    }
}
