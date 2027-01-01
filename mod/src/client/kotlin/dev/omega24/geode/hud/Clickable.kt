package dev.omega24.geode.hud

import net.minecraft.client.gui.navigation.ScreenRectangle

/** Something with buttons. What can be clicked is noted while it is drawn, so the two always agree. */
interface Clickable {
    val mouseX: Int
    val mouseY: Int

    fun over(x: Int, y: Int, width: Int, height: Int) =
        mouseX in x until x + width && mouseY in y until y + height

    fun spot(x: Int, y: Int, width: Int, height: Int, click: () -> Unit)

    /** Where that is on the screen, in pixels of the game. */
    fun place(x: Int, y: Int, width: Int, height: Int) = ScreenRectangle(x, y, width, height)

    /** Goes to where that can be seen, when it is on a page that scrolls. */
    fun reveal(y: Int, height: Int) {
        // What does not scroll is seen already.
    }

    fun Canvas.button(
        text: String,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        chosen: Boolean = false,
        click: () -> Unit,
    ) {
        val isLit = over(x, y, width, height)
        val bright = chosen || isLit
        at(x.toFloat(), y.toFloat()) {
            key(width, height, isLit, chosen)
            text(text, (width - font.width(text) + 1) / 2, (height - 8) / 2, if (bright) Theme.text else Theme.quiet)
        }
        spot(x, y, width, height, click)
    }
}
