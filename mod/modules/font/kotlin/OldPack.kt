package dev.omega24.geode.module.font

import com.google.gson.JsonParser
import dev.omega24.geode.core.log
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readLines
import kotlin.io.path.readText

private const val PACK = "geode:smooth-font"

/**
 * The font was a resource pack once. Fabric notes which packs it switched on by itself, so one that it knows and that
 * is not in the options was switched off by the player. Fabric forgets the pack in the same start, after the modules:
 * this is true once.
 */
fun wasOff(game: Path): Boolean {
    val known = game.resolve("data/fabric_default_resource_packs.json")
    val options = game.resolve("options.txt")
    if (!known.exists() || !options.exists()) return false
    return try {
        val names = JsonParser
            .parseString(known.readText())
            .asJsonObject["values"]
            .asJsonArray
            .map { it.asString }
        val used = options.readLines().firstOrNull { it.startsWith("resourcePacks:") }
        PACK in names && used != null && "\"$PACK\"" !in used
    } catch (e: IOException) {
        unread(e)
    } catch (e: RuntimeException) {
        unread(e)
    }
}

private fun unread(e: Exception) = false.also { log.warn("Whether the old font pack was off is unknown: {}", "$e") }
