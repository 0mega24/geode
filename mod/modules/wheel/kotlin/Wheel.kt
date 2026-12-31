package dev.omega24.geode.module.wheel

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemStack
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** One thing on a wheel. When it has [more], staying on it opens that wheel. */
class Entry(
    val name: String,
    val icon: ItemStack,
    val note: String = "",
    val more: (() -> List<Entry>)? = null,
    val run: () -> Unit,
)

/**
 * Small, after the wheel of Firmament (GPL-3.0): only the direction counts, never how far, so the mouse hardly moves.
 * It is not a screen: you keep walking, only the view stands still.
 */
class Wheel : HudPart("wheel", Zone.OVER, 1) {
    override val kind get() = PartKind.PICTURE

    private class Tile(val entry: Entry, val picture: ItemPicture = ItemPicture())

    private var tiles = emptyList<Tile>()
    private var x = 0f
    private var y = 0f
    private var stayed = 0f
    private var chosen = CENTRE
    private var lines = emptyList<FormattedCharSequence>()

    /** How far the icons stand from the middle. */
    var radius = 44

    /** How far the mouse must go before a direction counts. */
    var reach = 12

    var hasPointer = true

    /** Seconds on an entry until its own wheel opens. */
    var wait = 0.35f

    val isOpen get() = tiles.isNotEmpty()
    override val isAlone get() = false
    override val width get() = Minecraft.getInstance().window.guiScaledWidth
    override val height get() = Minecraft.getInstance().window.guiScaledHeight
    override val visible get() = isOpen
    override val inMenus get() = false

    fun open(entries: List<Entry>) {
        tiles = entries.map { Tile(it) }
        x = 0f
        y = 0f
        choose(CENTRE)
    }

    fun close() = open(emptyList())

    /** What you point at. The wheel is closed then. */
    fun take() = tiles.getOrNull(chosen)?.entry.also { close() }

    fun move(right: Double, down: Double) {
        x += right.toFloat()
        y += down.toFloat()
        // The pointer stays near the middle, so the way to the other side is short too.
        val far = hypot(x, y) / (reach * 2)
        if (far > 1) {
            x /= far
            y /= far
        }
        val now = pick(x, y, tiles.size, reach)
        if (now != chosen) choose(now)
    }

    private fun choose(index: Int) {
        chosen = index
        stayed = 0f
        val name = tiles
            .getOrNull(index)
            ?.entry
            ?.name
            .orEmpty()
        lines = Minecraft.getInstance().font.split(Component.literal(name), 2 * (radius - TILE / 2) - 4)
    }

    override fun Canvas.draw() {
        tiles.getOrNull(chosen)?.entry?.more?.let { more ->
            stayed += seconds
            if (stayed >= wait) open(more())
        }
        val entry = tiles.getOrNull(chosen)?.entry
        val middleX = width / 2
        val middleY = height / 2
        tiles.forEachIndexed { i, tile ->
            val turn = 2 * PI * i / tiles.size
            val left = middleX + (sin(turn) * radius).roundToInt() - TILE / 2
            val top = middleY - (cos(turn) * radius).roundToInt() - TILE / 2
            val isChosen = i == chosen
            at(left.toFloat(), top.toFloat()) {
                tile(
                    TILE,
                    TILE,
                    if (isChosen) Theme.cardEdge else Theme.panel,
                    if (isChosen) Theme.selectedTop else Theme.cardEdge,
                )
                tile.picture.draw(graphics, tile.entry.icon, (TILE - 16) / 2, (TILE - 16) / 2)
                if (tile.entry.more != null) {
                    // Three dots: there is more behind it. The one you stay on fills up.
                    val full = if (isChosen) (stayed / wait * 3).toInt() else 0
                    repeat(3) {
                        fill(TILE / 2 - 4 + 3 * it, TILE - 3, 2, 1, if (it < full) Theme.title else Theme.quiet)
                    }
                }
            }
        }
        lines.forEachIndexed { i, line ->
            text(line, middleX - font.width(line) / 2, middleY - lines.size * LINE / 2 + i * LINE, Theme.title)
        }
        val pointer = if (hasPointer) pointer(x, y, reach, radius - TILE / 2) else null
        if (pointer != null) {
            val (right, down) = pointer
            at(middleX + right, middleY + down) {
                fill(-3, -3, 6, 6, Theme.ground)
                fill(-2, -2, 4, 4, Theme.selectedTop)
            }
        }
        val note = entry?.note.orEmpty()
        if (note.isNotEmpty()) {
            val noteWidth = font.width(note)
            at(middleX - noteWidth / 2f - 5, middleY + radius + TILE / 2 + 5f) {
                tile(noteWidth + 10, 14)
                text(note, 5, 3, Theme.quiet)
            }
        }
    }

    companion object {
        const val CENTRE = -1
        const val MOST = 8
        private const val TILE = 24
        private const val LINE = 9

        /** Which of [count] entries lies in that direction; the first is at the top, the others follow clockwise. */
        fun pick(x: Float, y: Float, count: Int, reach: Int): Int {
            if (count == 0 || hypot(x, y) < reach) return CENTRE
            val turn = atan2(x, -y) / (2 * PI)
            return ((turn + 1) * count).roundToInt() % count
        }

        /**
         * Where the pointer is drawn: the way of the mouse is small, so it is stretched to the [ring]. Null as soon as
         * a direction counts: the entry that lights up shows it then, and its name needs the middle.
         */
        fun pointer(x: Float, y: Float, reach: Int, ring: Int): Pair<Float, Float>? {
            if (hypot(x, y) >= reach) return null
            val far = ring.toFloat() / reach
            return x * far to y * far
        }
    }
}
