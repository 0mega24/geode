package dev.omega24.geode.module.storage

import dev.omega24.geode.game.Shelf
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Zone
import net.minecraft.client.Minecraft
import net.minecraft.util.Util

/** What stays while you go from page to page: each page of Hypixel is a new screen. */
class View(
    val readsLore: () -> Boolean,
    val showsIdeas: () -> Boolean,
    val pages: () -> String,
    val hasAll: () -> Boolean,
    val mark: (Shelf) -> Unit,
) {
    var scroll = 0
    var search = ""

    /** The page that you asked for, until it is open or the server lets you wait too long. */
    var asked: Asked? = null
}

/** [key] is that of the page, and [from] the tab that you see again when it does not come. */
class Asked(val key: String, val from: Tab) {
    val at = Util.getMillis()
}

/** A screen that is the board. */
interface HasBoard {
    val board: Board
}

/** The line at the bottom. It is a part of the HUD, because the HUD lies over a screen and it has to cover the bars. */
class Bar : HudPart("bar", Zone.OVER, 0) {
    override val kind get() = PartKind.PICTURE
    private val board get() = (Minecraft.getInstance().gui.screen() as? HasBoard)?.board
    override val width get() = 0
    override val height get() = 0
    override val visible get() = board != null
    override val isAlone get() = false
    override val hasCard get() = true
    override val hidesStrip get() = !card

    override fun Canvas.draw() {
        board?.run { bar(card) }
    }
}
