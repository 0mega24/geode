package dev.omega24.geode.module.storage

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import dev.omega24.geode.game.ProfileFile

/** Pages that you want to see together, under a name and in your order. */
object Layouts {
    private const val CHOSEN = "chosen"
    private const val ALL = "layouts"
    private val file = ProfileFile("layouts.json")
    private val all get() = file.json.getAsJsonObject(ALL) ?: JsonObject()

    val names get() = all.keySet().toList()

    /** Null while all pages are shown. */
    var chosen: String?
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
