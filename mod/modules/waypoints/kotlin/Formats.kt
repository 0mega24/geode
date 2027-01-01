package dev.omega24.geode.module.waypoints

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.Coordinates
import net.minecraft.core.BlockPos
import java.io.DataInputStream
import java.io.InputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import kotlin.math.floor
import kotlin.math.min

/**
 * Waypoints as other mods write them, so you can share with anyone. It finds out by itself which form a text has; [Form]
 * writes them. The forms are after Skyblocker (LGPL-3.0) and WaypointImporter of waypointer (GPL-3.0).
 */
object Formats {
    const val SKYBLOCKER = "[Skyblocker-Waypoint-Data-V1]"
    private const val ORDERED = "[Skyblocker::OrderedWaypoints::v1]"
    const val SKYTILS = "<Skytils-Waypoint-Data>(V1):"
    private const val SKYTILS_NEW = "<Skytils-Waypoint-Data>(V2):"
    private const val SKYSOFT = "SKYSOFT:"
    const val FIRMAMENT = "FIRM_WAYPOINTS/"

    /** The same in Base64, so without the last letters, which change with what comes behind. */
    private const val FIRMAMENT_PACKED = "RklSTV9XQVlQT0lOVFMv"

    /** A copy from a chat has colours, line breaks, a fence or a sentence around it. */
    private val JSON = Regex("""[\[{]\s*[\[{"].*[]}]""", RegexOption.DOT_MATCHES_ALL)
    private val PACKED = Regex("""[A-Za-z0-9+/=\s]+""")
    private val NO_NAME = Regex("§.?|\\p{Cntrl}")

    /** The text comes from anyone, so it may not unpack to more than this. */
    private const val MOST_BYTES = 4_000_000
    private const val MOST_POINTS = 5_000

    /** Where you are: for groups that name no island, and for places that are counted from your feet. */
    class Here(val island: String, val feet: BlockPos)

    /** [form] is the mod that writes like this. */
    class Found(val form: String, val groups: List<Group>)

    /** A form that is known but not read: [message] tells what to do. */
    class Unread(override val message: String) : Exception(message)

    /** Throws when the text is none of them. */
    fun read(text: String, here: Here): Found {
        val plain = text.plain.trim(' ', '\n', '`')

        fun behind(head: String) = decode(PACKED.matchAt(plain, plain.indexOf(head) + head.length)?.value.orEmpty())
        val json = JSON.find(plain)
        val found = when {
            SKYBLOCKER in plain -> {
                Found("Skyblocker", skyblocker(parse(behind(SKYBLOCKER)).asJsonArray, here))
            }

            ORDERED in plain -> {
                Found("Skyblocker", ordered(parse(behind(ORDERED)).asJsonObject, here))
            }

            SKYTILS in plain -> {
                Found("Skytils", categories(parse(behind(SKYTILS)).asJsonObject, here))
            }

            SKYTILS_NEW in plain -> {
                throw Unread(
                    "Skytils V2 is not read yet. §7Pick V1 where you share in Skytils, and copy again",
                )
            }

            SKYSOFT in plain -> {
                Found("Skysoft", skysoft(parse(behind(SKYSOFT)).asJsonObject, here))
            }

            FIRMAMENT_PACKED in plain -> {
                Found("Firmament", firmament(plain, here))
            }

            json != null -> {
                json(JsonParser.parseString(json.value), here)
            }

            ' ' !in plain && PACKED.matches(plain) && plain.any(Char::isLetter) -> {
                packed(decode(plain), here)
            }

            else -> {
                Found("the coordinates", coordinates(plain, here))
            }
        }
        require(found.groups.sumOf { it.points.size } in 1..MOST_POINTS) { "no points, or too many" }
        return found
    }

    private fun json(json: JsonElement, here: Here): Found {
        if (json.isJsonArray) {
            val first = json.asJsonArray.first().asJsonObject
            return when {
                first.has("blockPos") -> Found("Odin", odin(json.asJsonArray))
                first.has("waypoints") -> Found("Skyblocker", skyblocker(json.asJsonArray, here))
                else -> points(json.asJsonArray, here)
            }
        }
        val all = json.asJsonObject
        return when {
            all.has("categories") -> Found("Skytils", categories(all, here))
            all.has("groups") -> Found("Skysoft", skysoftGroups(all, here))
            all.has("waypoints") -> points(all["waypoints"].asJsonArray, here)
            else -> Found("Skyblocker", ordered(all, here))
        }
    }

    private fun packed(bytes: ByteArray, here: Here) =
        if (bytes.firstOrNull() == SOOPY) Found("Soopy", soopy(bytes, here)) else json(parse(bytes), here)

    private fun decode(text: String): ByteArray = Base64.getDecoder().decode(text.filterNot(Char::isWhitespace))

    private fun parse(bytes: ByteArray): JsonElement {
        val isPacked = bytes.size > 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()
        return JsonParser
            .parseString(if (isPacked) text(GZIPInputStream(bytes.inputStream())) else bytes.decodeToString())
    }

    private fun text(packed: InputStream): String {
        val bytes = packed.use { it.readNBytes(MOST_BYTES + 1) }
        require(bytes.size <= MOST_BYTES) { "too large" }
        return bytes.decodeToString()
    }

    private fun skyblocker(groups: JsonArray, here: Here) = groups.map { skyblocker(it.asJsonObject, here) }

    private fun ordered(groups: JsonObject, here: Here) =
        groups.entrySet().map { (_, group) -> skyblocker(group.asJsonObject, here).copy(ordered = true) }

    private fun skyblocker(group: JsonObject, here: Here) = group(
        group["name"].asString,
        island(group, here),
        group["ordered"]?.asBoolean == true,
        group["waypoints"].asJsonArray.mapIndexed { i, element ->
            val point = element.asJsonObject
            val (x, y, z) = point["pos"].asJsonArray.map { it.asInt }
            Point(name(point["name"], i), BlockPos(x, y, z), color(point["colorComponents"]?.asJsonArray))
        },
    )

    private fun categories(all: JsonObject, here: Here) = all["categories"].asJsonArray.map { it.asJsonObject }.map {
        group(it["name"]?.asString.orEmpty(), island(it, here), false, points(it["waypoints"].asJsonArray))
    }

    /** Only points: with a name of their own from Skytils, else the route of Coleweight, which SkyHanni writes too. */
    private fun points(all: JsonArray, here: Here): Found {
        val isRoute = all.none { it.asJsonObject.has("name") }
        val form = if (isRoute) "SkyHanni or Coleweight" else "Skytils"
        return Found(form, listOf(group("Imported", here.island, isRoute, points(all))))
    }

    /** Soopy leaves the numbers out where it has no place. */
    private fun points(all: JsonArray) = all
        .map { it.asJsonObject }
        .filterNot { it["x"]?.isJsonNull == true }
        .mapIndexed { i, point ->
            val name = point["name"] ?: point["options"]?.asJsonObject?.get("name")
            val isSplit = point.has("r") && point.has("g")
            val parts = if (isSplit) JsonArray().apply { listOf("r", "g", "b").forEach { add(point[it]) } } else null
            Point(name(name, i), at(point), color(parts) ?: point["color"]?.asInt?.and(0xFFFFFF))
        }

    private fun at(point: JsonObject): BlockPos {
        val (x, y, z) = listOf("x", "y", "z").map { floor(point[it].asDouble).toInt() }
        return BlockPos(x, y, z)
    }

    /** What is counted from where the other one stood is counted from your feet, as in Firmament. */
    private fun firmament(plain: String, here: Here): List<Group> {
        val packed = PACKED.find(plain.substring(plain.indexOf(FIRMAMENT_PACKED)))?.value.orEmpty()
        val all = JsonParser.parseString(decode(packed).decodeToString().removePrefix(FIRMAMENT)).asJsonObject
        val isRelative = all["isRelativeTo"]?.isJsonNull == false
        val points = points(all["waypoints"].asJsonArray)
        return listOf(
            group(
                all["label"].asString,
                here.island,
                all["isOrdered"].asBoolean,
                if (isRelative) points.map { it.copy(at = it.at.offset(here.feet)) } else points,
            ),
        )
    }

    private fun skysoft(all: JsonObject, here: Here) =
        skysoftGroups(JsonParser.parseString(all["payload"].asString).asJsonObject, here)

    private fun skysoftGroups(all: JsonObject, here: Here) = all["groups"].asJsonArray.map { it.asJsonObject }.map {
        group(
            it["name"]?.asString.orEmpty(),
            island(it, here),
            it["route"]?.asBoolean == true,
            points(it["points"].asJsonArray),
        )
    }

    /** One list for all islands. A place is a box there, so the middle of its floor counts. */
    private fun odin(
        all: JsonArray,
    ) = all.map { it.asJsonObject }.groupBy { it["area"].asString }.map { (area, points) ->
        val island = area.removePrefix("ISLAND_").let { Island.find(it)?.title ?: clean(it) }
        group(
            island,
            island,
            false,
            points.mapIndexed { i, point ->
                val from = point["blockPos"].asJsonObject
                val to = point["endPos"]?.asJsonObject ?: from
                val (x, z) = listOf("x", "z").map { floor((from[it].asDouble + to[it].asDouble) / 2).toInt() }
                val y = floor(min(from["y"].asDouble, to["y"].asDouble)).toInt()
                val color = point["color"]
                    ?.asString
                    ?.removePrefix("#")
                    ?.take(6)
                    ?.toIntOrNull(16)
                Point(name(point["label"], i), BlockPos(x, y, z), color)
            },
        )
    }

    /** Numbers and texts one after the other, without names for them. A colour goes to 127 there. */
    private fun soopy(bytes: ByteArray, here: Here): List<Group> {
        val input = DataInputStream(bytes.inputStream(1, bytes.size - 1))
        val count = input.readInt()
        require(count in 1..MOST_POINTS) { "too many" }
        val all = List(count) { i ->
            val id = input.readUTF()
            val (x, y, z) = List(3) { floor(input.readFloat().toDouble()).toInt() }
            val color = List(3) { input.readByte() * 2 }.fold(0) { sum, part -> (sum shl 8) or part.coerceIn(0, 0xFF) }
            val area = input.readUTF()
            area to Point(clean(input.readUTF()).ifEmpty { clean(id) }.ifEmpty { "${i + 1}" }, BlockPos(x, y, z), color)
        }
        return all.groupBy({ it.first }, { it.second }).map { (area, points) ->
            val island = Island.find(area)?.title ?: clean(area).ifEmpty { here.island }
            group(island, island, false, points)
        }
    }

    private fun coordinates(text: String, here: Here): List<Group> {
        val points = text.lines().mapNotNull(Coordinates::readLine).mapIndexed { i, (at, name) ->
            Point(clean(name).ifEmpty { "${i + 1}" }, at)
        }
        return listOf(group("Imported", here.island, false, points))
    }

    private fun group(name: String, island: String, ordered: Boolean, points: List<Point>): Group {
        // One colour for all is the colour of the group.
        val color = points.map { it.color }.distinct().singleOrNull()
        val own = if (color == null) points else points.map { it.copy(color = null) }
        return Group(clean(name).ifEmpty { "Imported" }, island, color ?: Group.AQUA, ordered, true, own)
    }

    /** One that we do not know keeps its id, or its places would be on the wrong island. */
    private fun island(group: JsonObject, here: Here) = group["island"]
        ?.asString
        ?.takeIf { it != "unknown" }
        ?.let { Island.find(it)?.title ?: clean(it) }
        ?: here.island

    /** A number, a text, or a text of the game. */
    private fun name(name: JsonElement?, index: Int) = when {
        name == null -> ""
        name.isJsonObject -> name.asJsonObject["text"]?.asString.orEmpty()
        else -> name.asString
    }.let(::clean).ifEmpty { "${index + 1}" }

    private fun clean(text: String) = text.replace(NO_NAME, "").trim().take(40)

    private fun color(parts: JsonArray?): Int? {
        if (parts == null || parts.size() < 3) return null
        return (0..2).fold(0) { sum, i -> (sum shl 8) or (parts[i].asFloat.coerceIn(0f, 1f) * 255 + 0.5f).toInt() }
    }

    private const val SOOPY: Byte = 1
}
