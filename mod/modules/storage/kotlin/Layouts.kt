package dev.omega24.geode.module.storage

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.Shelf

/** What is on the board: all pages of one [kind], or a [layout] of yours. Without both it is everything. */
data class Tab(val kind: Shelf.StorageKind? = null, val layout: String? = null) {
    /** The tab for a page of [opened] that you open now. [isIn] tells whether your layout has that page. */
    fun after(opened: Shelf.StorageKind, isIn: Boolean) = when {
        layout != null && isIn -> this
        layout == null && (kind == null || kind == opened) -> this
        else -> Tab(opened)
    }
}

/** Pages that you want to see together, under a name and in your order. */
object Layouts {
    private const val CHOSEN = "chosen"
    private const val ALL = "layouts"
    private const val TAB = "tab"
    private const val EVERYTHING = "ALL"
    private val file = ProfileFile("layouts.json")
    private val all get() = file.json.getAsJsonObject(ALL) ?: JsonObject()

    val names get() = all.keySet().toList()

    /** The tab that you used last. The one with everything is only there with [hasAll]. */
    fun tab(hasAll: Boolean): Tab {
        chosen?.let { return Tab(layout = it) }
        val name = file.json[TAB]?.asString
        if (name == EVERYTHING && hasAll) return Tab()
        return Tab(Shelf.StorageKind.entries.firstOrNull { it.name == name } ?: Shelf.StorageKind.ENDER)
    }

    fun open(tab: Tab) {
        chosen = tab.layout
        if (tab.layout == null) file.change { addProperty(TAB, tab.kind?.name ?: EVERYTHING) }
    }

    /** Null while no layout of yours is shown. */
    private var chosen: String?
        get() = file.json[CHOSEN]?.asString?.takeIf { all.has(it) }
        set(value) = file.change { if (value == null) remove(CHOSEN) else addProperty(CHOSEN, value) }

    /** The keys of its pages. */
    fun pages(name: String) = all.getAsJsonArray(name)?.map { it.asString }.orEmpty()

    fun set(name: String, pages: List<String>) = put(name, name, pages)

    fun rename(old: String, new: String) {
        if (new == old || all.has(new)) return
        val wasChosen = chosen == old
        put(old, new, pages(old))
        if (wasChosen) chosen = new
    }

    fun remove(name: String) = file.change { getAsJsonObject(ALL)?.remove(name) }

    /** The others stay where they are. */
    private fun put(old: String, name: String, pages: List<String>) {
        val new = JsonObject()
        val list = JsonArray().apply { pages.forEach(::add) }
        for ((key, value) in all.entrySet()) if (key == old) new.add(name, list) else new.add(key, value)
        if (!all.has(old)) new.add(name, list)
        file.change { add(ALL, new) }
    }
}
