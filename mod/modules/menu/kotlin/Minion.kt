package dev.omega24.geode.module.menu

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.back
import dev.omega24.geode.hud.cell
import dev.omega24.geode.hud.row

/** A minion: what is in it and one large button, your items below, and everything that you can put in at the side. */
class Minion private constructor(screen: GeodeMenu) : Plan(screen) {
    /** A place for a thing, or a button. [empty] is what stands there without one. */
    private inner class Part(val slot: Int, val kind: String, val empty: String, i: Int) {
        val stack = screen.stack(slot)
        val picture = ItemPicture()
        val tile = (TOP + i * PITCH).let { y -> Tile(SIDE, y, SIDE, y, WIDE, PITCH - GAP) }
        val isEmpty = stack.isEmpty || Outfits.isPane(stack)
    }

    private val storage = STORAGE.filter { !Outfits.isPane(screen.stack(it)) }
    private val used = storage.count { !screen.stack(it).isEmpty }
    private val speed = screen
        .stack(INFO)
        .lore
        .firstNotNullOfOrNull { SPEED.find(it) }
        ?.groupValues
        ?.get(1)
    private val parts = listOf(
        Part(19, "Fuel", "No fuel", 0),
        Part(10, "Skin", "No skin", 1),
        Part(28, "Shipping", "No shipping", 2),
        Part(37, "Upgrade", "No upgrade", 3),
        Part(46, "Upgrade", "No upgrade", 4),
        Part(NEXT, "", "", 5),
    )

    /** `You need 348 more Enchanted Leather.`, which the text breaks into two lines. */
    private val missing = screen
        .stack(NEXT)
        .lore
        .dropWhile { !it.startsWith("You need") }
        .takeWhile { it.isNotBlank() }
        .joinToString(" ")
        .removePrefix("You need ")
        .removeSuffix(".")
        .replace(" more ", " ")
    private val picture = ItemPicture()
    private val info = Tile(BESIDE + (ROOM - 32) / 2, TOP - 1, BESIDE, TOP - 1, ROOM, 33)
    private val take = Tile(BESIDE, TOP + 36, BESIDE, TOP + 36, ROOM, 17)

    override val buttons = listOf(3, 5, 53)
    override val isWhole get() = true
    override val width = SIDE + WIDE + PAD
    override val height = TOP + 6 * PITCH - GAP + PAD

    override fun place(move: (Int, Int, Int) -> Unit) {
        STORAGE.forEachIndexed { i, slot -> move(slot, PAD + 1 + i % 5 * 18, TOP + i / 5 * 18) }
        for (part in parts) put(part.tile, part.slot, move)
        put(info, INFO, move)
        put(take, TAKE, move)
        yours(PAD + 1, BAG, move)
    }

    private fun put(tile: Tile, slot: Int, move: (Int, Int, Int) -> Unit) {
        tiles += tile
        move(slot, tile.iconX, tile.iconY)
    }

    override fun Canvas.draw() {
        back(width, height)
        text(screen.name, PAD, PAD)
        val isFull = used == storage.size
        textRight("$used of ${storage.size} slots used", width - PAD, PAD, if (isFull) Theme.red else Theme.quiet)
        speed?.let { fitted("$it per action", PAD + font.width(screen.name) + 8, PAD, 100, Theme.dark) }
        STORAGE.forEachIndexed { i, slot ->
            val (x, y) = PAD + 1 + i % 5 * 18 to TOP + i / 5 * 18
            if (slot in storage) cell(x, y) else spot(x + 6, y + 6, 4, 4, Theme.selected)
        }
        at(info.iconX.toFloat(), info.iconY.toFloat(), 2f) { picture.draw(graphics, screen.stack(INFO), 0, 0) }
        at(take.x.toFloat(), take.y.toFloat()) {
            row(take.width, take.height, screen.isOver(take))
            fitted("Take all", 2, 5, take.width - 4, if (used == 0) Theme.dark else Theme.text, isCentered = true)
        }
        for (part in parts) draw(part)
        drawYours()
        screen.drawSlots(graphics, storage)
    }

    private fun Canvas.draw(part: Part) = at(part.tile.x.toFloat(), part.tile.y.toFloat()) {
        row(WIDE, PITCH - GAP, screen.isOver(part.tile))
        if (!part.isEmpty) part.picture.draw(graphics, part.stack, 3, 2)
        if (part.slot == NEXT) {
            text("Next tier", 23, 3)
            if (missing.isEmpty()) {
                small("Click to upgrade", 23, 12, WIDE - 26, Theme.green)
            } else {
                small("$missing missing", 23, 12, WIDE - 26, Theme.red)
            }
        } else if (part.isEmpty) {
            text(part.empty, 23, 6, Theme.dark)
        } else {
            fitted(part.stack.hoverName, 23, 3, WIDE - 26)
            small(part.kind, 23, 12, WIDE - 26)
        }
    }

    companion object {
        private const val PAD = 7
        private const val GAP = 2
        private const val TOP = 22
        private const val PITCH = 23
        private const val BAG = TOP + 60
        private const val BESIDE = PAD + 1 + 5 * 18 + 4
        private const val SIDE = PAD + 9 * 18 + 8
        private const val ROOM = SIDE - 8 - BESIDE - 1
        private const val WIDE = 138
        private const val INFO = 4
        private const val TAKE = 48
        private const val NEXT = 50
        private val STORAGE = (21..25) + (30..34) + (39..43)
        private val SPEED by HypixelValues.pattern("minions.speed")
        private val TITLE by HypixelValues.pattern("minions.title")

        fun of(screen: GeodeMenu) = if (TITLE.matches(screen.name) &&
            screen.size == 54 &&
            screen.stack(TAKE).plainName == "Collect All"
        ) {
            Minion(screen)
        } else {
            null
        }
    }
}
