package dev.omega24.geode.module.storage

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.core.log
import dev.omega24.geode.game.Shelf
import dev.omega24.geode.game.Stock
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** A small file beside the pages of the profile that you play on. */
private class ProfileFile(private val name: String) {
    private var profile: String? = null
    private val file get() = dataDir.resolve("stock").resolve(Stock.profile).resolve(name)

    var json = JsonObject()
        private set
        get() {
            if (profile != Stock.profile) {
                profile = Stock.profile
                field = read()
            }
            return field
        }

    private fun read() = try {
        if (file.exists()) JsonParser.parseString(file.readText()).asJsonObject else JsonObject()
    } catch (e: RuntimeException) {
        log.error("{} could not be read", file, e)
        JsonObject()
    }

    fun change(change: JsonObject.() -> Unit) {
        json.change()
        if (Stock.profile.isEmpty()) return
        file.parent.createDirectories()
        file.writeText(Gson().toJson(json))
    }
}

/** Your own names for pages, such as `Gems` for a backpack. */
object Names {
    private val file = ProfileFile("names.json")

    fun of(shelf: Shelf): String = file.json[shelf.key]?.asString ?: shelf.title

    /** An empty [name] brings the first one back. */
    fun set(shelf: Shelf, name: String) = file.change {
        if (name.isBlank()) remove(shelf.key) else addProperty(shelf.key, name.trim())
    }
}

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
