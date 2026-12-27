package dev.omega24.geode.module.waypoints

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.core.log
import net.minecraft.core.BlockPos
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** A place of your own. [color] is `RRGGBB`; null means the colour of its group. */
data class Point(val name: String, val at: BlockPos, val color: Int? = null)

/** Places on one [island], as the tab list calls it. [ordered]: one after the other instead of all at once. */
data class Group(
    val name: String,
    val island: String,
    val color: Int = AQUA,
    val ordered: Boolean = false,
    val shown: Boolean = true,
    val points: List<Point> = emptyList(),
) {
    companion object {
        const val AQUA = 0x7FE8FF
    }
}

/** All groups, in one file for all profiles. */
class Groups(private val file: Path) {
    private var isBroken = false

    var all = read()
        private set

    private fun read() = try {
        if (file.exists()) read(file.readText()) else emptyList()
    } catch (e: RuntimeException) {
        // Writing now would lose what is in there.
        isBroken = true
        log.error("{} could not be read, so it is not changed", file, e)
        emptyList()
    }

    /** False when the file could not be read, so it stays as it is. */
    fun change(change: (List<Group>) -> List<Group>): Boolean {
        if (isBroken) return false
        all = change(all)
        file.parent.createDirectories()
        val part = file.resolveSibling("${file.fileName}.part")
        part.writeText(write(all))
        part.moveTo(file, overwrite = true)
        return true
    }

    companion object {
        private val GSON = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

        fun read(text: String) = JsonParser.parseString(text).asJsonObject["groups"].asJsonArray.map { element ->
            val group = element.asJsonObject
            Group(
                group["name"].asString,
                group["island"].asString,
                group["color"].asString.toInt(16),
                group["ordered"].asBoolean,
                group["shown"].asBoolean,
                group["points"].asJsonArray.map { point ->
                    with(point.asJsonObject) {
                        val (x, y, z) = get("at").asJsonArray.map { it.asInt }
                        Point(get("name").asString, BlockPos(x, y, z), get("color")?.asString?.toInt(16))
                    }
                },
            )
        }

        fun write(groups: List<Group>): String = GSON.toJson(
            JsonObject().apply { add("groups", JsonArray().apply { groups.forEach { add(write(it)) } }) },
        )

        private fun write(group: Group) = JsonObject().apply {
            addProperty("name", group.name)
            addProperty("island", group.island)
            addProperty("color", "%06x".format(group.color))
            addProperty("ordered", group.ordered)
            addProperty("shown", group.shown)
            add(
                "points",
                JsonArray().apply {
                    for (point in group.points) {
                        add(
                            JsonObject().apply {
                                addProperty("name", point.name)
                                add(
                                    "at",
                                    JsonArray().apply { listOf(point.at.x, point.at.y, point.at.z).forEach(::add) },
                                )
                                point.color?.let { addProperty("color", "%06x".format(it)) }
                            },
                        )
                    }
                },
            )
        }
    }
}
