package dev.omega24.geode.module.storage

import dev.omega24.geode.game.Names
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.Shelf
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.module.storage.Size.Companion.PAD
import dev.omega24.geode.module.storage.Size.Companion.SLOT
import net.minecraft.client.Minecraft
import net.minecraft.util.ARGB

/**
 * A page as it is drawn. The pictures and the backgrounds stay as long as nothing on it changes. [isServed]: it is the
 * one that the server has open.
 */
class Panel(val shelf: Shelf, val isServed: Boolean, private val view: View, private val search: Search) {
    val pictures = List(shelf.items.size) { ItemPicture() }
    val counts = shelf.items.map { if (it.count > 1) "${it.count}" else "" }
    val isLive get() = isServed && view.asked == null

    /** What is in a page that you have not opened yet is not known. */
    val isKnown = shelf.read > 0 || isServed
    val name = Names.of(shelf)
    var x = 0
        private set
    var y = 0
        private set
    var size = Size(1, 1)
        private set
    val rows = rows(shelf)
    val width get() = size.width
    val height get() = size.height(rows)
    val backs = backs(true)

    /** For the page that is open: the menu colours the slots itself. */
    val plain by lazy { backs(false) }
    val matches get() = shelf.items.count(search::wants)

    private var cutFor: Size? = null
    var head = ""
        private set
    var free = ""
        private set

    fun move(x: Int, y: Int, size: Size) {
        this.x = x
        this.y = y
        this.size = size
    }

    fun has(x: Int, y: Int) = x in this.x until this.x + width && y in this.y until this.y + height

    /** Fits the name into the headline, beside the free slots and the place for what the page is worth. */
    fun fit(width: Int) {
        if (cutFor === size) return
        cutFor = size
        free = when {
            shelf.read == 0L -> "?"
            size.scale == 1f -> "${shelf.free} free"
            else -> "${shelf.free}"
        }
        val font = Minecraft.getInstance().font
        val room = width - font.width(free) - WORTH
        // The number is what tells two pages apart, so it is never what is cut off.
        val short = SHORT[shelf.kind].orEmpty()
        val names = if (name != shelf.title) {
            listOf(name)
        } else {
            listOf(name, "$short ${shelf.number}", "${short.take(1)}${shelf.number}")
        }
        head = names.firstOrNull { font.width(it) <= room } ?: font.plainSubstrByWidth(names.last(), room)
    }

    fun left(index: Int) = x + PAD + index % 9 * SLOT * size.scale

    fun top(index: Int) = y + size.head + index / 9 * SLOT * size.scale

    /** The slot that is at [x], [y]. In whole numbers, so what is lit is what is clicked. */
    fun cell(x: Int, y: Int): Int? {
        val left = x - this.x - PAD
        val top = y - this.y - size.head
        if (left < 0 || top < 0) return null
        val gui = Minecraft.getInstance().window.guiScale
        val column = left * gui / (SLOT * size.dots)
        val index = top * gui / (SLOT * size.dots) * 9 + column
        return index.takeIf { column < 9 && it in shelf.items.indices }
    }

    private fun backs(isTinted: Boolean) =
        Shape(9 * SLOT, rows * SLOT, 6 * shelf.items.size.coerceAtLeast(1)).apply {
            if (!isKnown) return@apply
            shelf.items.forEachIndexed { i, stack ->
                val left = i % 9 * SLOT
                val top = i / 9 * SLOT
                spot(left, top, 17, 17, Theme.slot)
                if (isTinted) Rarity.of(stack)?.let { spot(left, top, 17, 17, ARGB.color(TINT, it.color)) }
            }
        }

    companion object {
        private const val TINT = 64

        /** Kept free in the headline for what a page is worth, such as `1.2M`. */
        private const val WORTH = 26
        private val SHORT = mapOf(Shelf.StorageKind.ENDER to "Ender", Shelf.StorageKind.BACKPACK to "Pack")

        private fun rows(shelf: Shelf) = (shelf.items.size + 8) / 9
    }
}
