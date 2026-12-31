package dev.omega24.geode.module.tooltips

import dev.omega24.geode.core.plain
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.components.Drawing
import dev.omega24.geode.ui.components.LayoutBuilder
import dev.omega24.geode.ui.components.Picture
import net.minecraft.world.item.ItemStack

/** An item that is drawn; it is asked for only then. */
class Thing(val rarity: Rarity? = null, val stack: () -> ItemStack?)

/** A slot for a gem such as `§9[§a…§9]`, with its sign or the [gem] in it, [side] of its own pixels wide. */
class Slot(val coded: String, val gem: Thing?, val side: Int) : Drawing {
    enum class State { FILLED, OPEN, LOCKED }

    val state = state(coded)
    private val sign = coded.plain[1]
    private val picture = gem?.let { Picture(it.stack) }

    override fun draw(canvas: Canvas) {
        val edge = if (state == State.FILLED) Paint.first(coded) else Paint.quiet(DARK)
        canvas.tile(side, side, Theme.slot, edge, cut = 1)
        if (state == State.OPEN) canvas.corners()
        if (picture == null) canvas.sign() else canvas.at(2f, 2f) { picture.draw(canvas) }
    }

    /** No quality has a frame that is open at its sides: here is room for a gem. */
    private fun Canvas.corners() {
        val long = side / 3
        for (far in listOf(0, side - 1)) {
            for (start in listOf(1, side - 1 - long)) {
                fill(start, far, long, 1, Theme.accent)
                fill(far, start, 1, long, Theme.accent)
            }
        }
    }

    /** As large as the box has room for, but for its edge. One of Hypixel's that we do not have is a letter. */
    private fun Canvas.sign() {
        val color = when (state) {
            State.FILLED -> Paint.first(coded.substringAfter('['))
            State.OPEN -> Theme.accent
            State.LOCKED -> Paint.quiet(DARK)
        }
        val icon = Signs.slot(sign)
        val size = (side - 2) / (SMALL - 2)
        val (wide, high) = if (icon == null) font.width("$sign") - 1 to LayoutBuilder.LOW else icon.width to icon.height
        at((side - wide * size) / 2f, (side - high * size) / 2f, size.toFloat()) {
            if (icon == null) text("$sign", 0, 0, color) else icon.draw(this, 0, 0, color)
        }
    }

    companion object {
        const val SMALL = 11

        /** The edge, one free pixel and the 16 of an item. */
        const val LARGE = 20
        private const val DARK = 0.45f

        /**
         * The game says it with its colours: the frame has that of the quality, or is dark when nothing is in it; then
         * the sign is lighter in a slot that you have, and as dark as the frame in one that you still have to unlock.
         */
        fun state(coded: String) = when {
            !coded.startsWith("§8") -> State.FILLED
            coded.substringAfter('[').startsWith("§7") -> State.OPEN
            else -> State.LOCKED
        }

        /** For what is installed. A [part] that is missing looks like a slot with room for a gem. */
        fun of(part: Part, thing: Thing?): Slot {
            val edge = thing?.rarity?.let(Writer.LETTERS::get) ?: "§8"
            val inside = if (part.isMissing) "§7" else edge
            return Slot("$edge[$inside${part.sign}$edge]", thing, LARGE)
        }
    }
}
