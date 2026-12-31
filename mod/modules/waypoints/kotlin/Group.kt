package dev.omega24.geode.module.waypoints

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.core.SafeFile
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import java.nio.file.Path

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
    /** The place whose turn it is after you were [at]. One that you jumped over is behind you once you reach the next. */
    fun turn(now: Int, at: Vec3, arrive: Double): Int {
        if (points.isEmpty()) return 0
        val reached = (0..1).lastOrNull { points[(now + it) % points.size].at.closerToCenterThan(at, arrive) }
        return (now + if (reached == null) 0 else reached + 1) % points.size
    }

    companion object {
        const val AQUA = 0x7FE8FF
    }
}

/** All groups, in one file for all profiles. */
class Groups(path: Path) {
    private val file = SafeFile(path)

    var all = file.read(::read).orEmpty()
        private set

    fun change(change: (List<Group>) -> List<Group>) {
        val new = change(all)
        file.write(write(new))
        all = new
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
