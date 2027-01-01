package dev.omega24.geode.module.storage

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.Clicks

/** While you put a layout together. The slots are out of the way then. */
class Arranging(clicks: Clicks, private val changed: () -> Unit) : Clickable by clicks {
    var isOn = false
        private set
    var dragged: Panel? = null
        private set

    /** The layout that you see. */
    private var layout: String? = null
    private var chosen = emptySet<String>()

    fun renew(layout: String?) {
        this.layout = layout
        chosen = layout?.let(Layouts::pages).orEmpty().toSet()
    }

    fun start() {
        isOn = true
        changed()
    }

    /** A layout that was left without pages goes. */
    fun stop() {
        layout?.takeIf { isOn && Layouts.pages(it).isEmpty() }?.let(Layouts::remove)
        isOn = false
        dragged = null
    }

    private fun arrange(change: MutableList<String>.() -> Unit) {
        val name = layout ?: return
        Layouts.set(name, Layouts.pages(name).toMutableList().apply(change))
        changed()
    }

    /** The page that you drag was let go on [target]. Returns whether there was one. */
    fun drop(target: Panel?): Boolean {
        val page = dragged ?: return false
        dragged = null
        if (target != null && target !== page && target.shelf.key in chosen) {
            arrange {
                val to = indexOf(target.shelf.key)
                remove(page.shelf.key)
                add(to, page.shelf.key)
            }
        }
        return true
    }

    /** One page: a dark one can be added; the others can be dragged, and taken out. */
    fun Canvas.handle(panel: Panel, isInSight: Boolean) {
        val key = panel.shelf.key
        val isIn = key in chosen
        val isOver = isInSight && over(panel.x, panel.y, panel.width, panel.height)
        if (!isIn && !isOver) spot(panel.x, panel.y, panel.width, panel.height, Theme.hide)
        if (isOver || dragged === panel) {
            val isTarget = isIn && dragged != null && dragged !== panel
            at(panel.x.toFloat(), panel.y.toFloat()) {
                tile(panel.width, panel.height, Theme.selected, if (isTarget) Theme.aqua else Theme.selectedTop)
            }
        }
        if (!isInSight) return
        if (!isIn) return spot(panel.x, panel.y, panel.width, panel.height) { arrange { add(key) } }
        spot(panel.x, panel.y, panel.width, panel.height) { dragged = panel }
        if (isOver && dragged == null) {
            button("x", panel.x + panel.width - 11, panel.y, 11, 11) { arrange { remove(key) } }
        }
    }
}
