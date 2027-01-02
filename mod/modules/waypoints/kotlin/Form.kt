package dev.omega24.geode.module.waypoints

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import dev.omega24.geode.core.Dates
import dev.omega24.geode.game.Island
import net.minecraft.core.BlockPos
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPOutputStream

/**
 * A form that waypoints are written in, for one mod. Where it [holdsOne] group only, more of them do not fit. Each one is
 * as the mod itself reads it: Skyblocker (LGPL-3.0), ColeweightWaypointFormat of SkyHanni (LGPL-2.1), FirmWaypoints of
 * Firmament (GPL-3.0), Waypoint of Odin (BSD-3), and for Skytils as in WaypointExportCodec of waypointer (GPL-3.0).
 */
enum class Form(val title: String, val holdsOne: Boolean = false) {
    SKYBLOCKER("Skyblocker") {
        override fun write(groups: List<Group>) =
            Formats.SKYBLOCKER + pack(
                list(groups) { group ->
                    json(
                        "name" to group.name,
                        "island" to (Island.of(group.island)?.id ?: group.island),
                        "ordered" to group.ordered,
                        "waypoints" to list(group.points) { point ->
                            val color = color(group, point)
                            json(
                                "pos" to list(listOf(point.at.x, point.at.y, point.at.z), ::value),
                                "name" to point.name,
                                "colorComponents" to list(parts(color), ::value),
                                "alpha" to 0.5f,
                                "shouldRender" to true,
                            )
                        },
                    )
                },
            )
    },
    SKYTILS("Skytils") {
        override fun write(groups: List<Group>): String {
            val categories = list(groups) { group ->
                json(
                    "name" to group.name,
                    "island" to (Island.of(group.island)?.id ?: group.island),
                    "waypoints" to list(group.points) { point ->
                        at(point.at).apply {
                            addProperty("name", point.name)
                            addProperty("enabled", true)
                            addProperty("color", color(group, point) or (0xFF shl 24))
                            addProperty("addedAt", Dates.now())
                        }
                    },
                )
            }
            return Formats.SKYTILS + pack(json("categories" to categories))
        }
    },

    /** Its names are numbers, and it reads nothing else. */
    SKYHANNI("SkyHanni", holdsOne = true) {
        override fun write(groups: List<Group>) = groups
            .single()
            .let { group ->
                list(group.points.withIndex()) { (i, point) ->
                    at(point.at).apply {
                        listOf("r", "g", "b").zip(parts(color(group, point))).forEach { (name, part) ->
                            addProperty(name, part)
                        }
                        add("options", json("name" to "${i + 1}"))
                    }
                }
            }.toString()
    },

    /** It knows no names and no colours of places. */
    FIRMAMENT("Firmament", holdsOne = true) {
        override fun write(groups: List<Group>): String {
            val group = groups.single()
            val all = json(
                "label" to group.name,
                "id" to group.name,
                "isRelativeTo" to null,
                "waypoints" to list(group.points) { at(it.at) },
                "isOrdered" to group.ordered,
            )
            return Base64.getEncoder().encodeToString("${Formats.FIRMAMENT}$all".toByteArray())
        }
    },
    ODIN("Odin") {
        override fun write(groups: List<Group>) =
            list(groups.flatMap { group -> group.points.map { group to it } }) { (group, point) ->
                json(
                    "area" to (Island.of(group.island)?.odin?.let { "ISLAND_$it" } ?: group.island),
                    "blockPos" to at(point.at),
                    "endPos" to at(point.at.offset(1, 1, 1)),
                    "label" to point.name,
                    "color" to "#%06XFF".format(color(group, point)),
                    "trigger" to "VISUAL",
                    "enabled" to true,
                )
            }.toString()
    },
    ;

    abstract fun write(groups: List<Group>): String

    val word get() = name.lowercase()
}

private fun color(group: Group, point: Point) = point.color ?: group.color

private fun parts(color: Int) = listOf(16, 8, 0).map { (color shr it and 0xFF) / 255f }

private fun at(at: BlockPos) = json("x" to at.x, "y" to at.y, "z" to at.z)

private fun value(value: Any?): JsonElement = when (value) {
    null -> JsonNull.INSTANCE
    is JsonElement -> value
    is Number -> JsonPrimitive(value)
    is Boolean -> JsonPrimitive(value)
    else -> JsonPrimitive("$value")
}

private fun json(vararg values: Pair<String, Any?>) =
    JsonObject().apply { values.forEach { (name, value) -> add(name, value(value)) } }

private fun <T> list(all: Iterable<T>, write: (T) -> JsonElement) = JsonArray().apply { all.forEach { add(write(it)) } }

private fun pack(json: JsonElement): String {
    val out = ByteArrayOutputStream()
    GZIPOutputStream(out).use { it.write(json.toString().toByteArray()) }
    return Base64.getEncoder().encodeToString(out.toByteArray())
}
