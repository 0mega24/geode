package dev.omega24.geode.module.storage

import com.google.gson.Gson
import com.google.gson.JsonParser
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.core.log
import dev.omega24.geode.game.Shelf
import dev.omega24.geode.game.Stock
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** Your own names for pages, such as `Gems` for a backpack. */
object Names {
    private var profile = ""
    private val names = HashMap<String, String>()
    private val file get() = dataDir.resolve("stock").resolve(profile).resolve("names.json")

    fun of(shelf: Shelf): String {
        read()
        return names[shelf.key] ?: shelf.title
    }

    /** An empty [name] brings the first one back. */
    fun set(shelf: Shelf, name: String) {
        read()
        if (name.isBlank()) names.remove(shelf.key) else names[shelf.key] = name.trim()
        if (profile.isEmpty()) return
        file.parent.createDirectories()
        file.writeText(Gson().toJson(names))
    }

    private fun read() {
        if (profile == Stock.profile) return
        profile = Stock.profile
        names.clear()
        try {
            if (!file.exists()) return
            JsonParser
                .parseString(file.readText())
                .asJsonObject
                .entrySet()
                .forEach { names[it.key] = it.value.asString }
        } catch (e: RuntimeException) {
            log.error("{} could not be read", file, e)
        }
    }
}
