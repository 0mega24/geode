package dev.omega24.geode.module.waypoints

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.core.plain
import net.minecraft.core.BlockPos
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.floor

/**
 * Waypoints as other mods write them, so you can share with anyone. Reads Skyblocker, Skytils and Coleweight and
 * writes Skyblocker. The formats are after Skyblocker (LGPL-3.0).
 */
object Formats {
    private const val SKYBLOCKER = "[Skyblocker-Waypoint-Data-V1]"
    private const val ORDERED = "[Skyblocker::OrderedWaypoints::v1]"
    private const val ANY_SKYTILS = "<Skytils-Waypoint-Data>(V"
    private const val SKYTILS = "${ANY_SKYTILS}1):"

    /** A copy from a chat has colours, line breaks, a fence or a sentence around it. */
    private val JSON = Regex("""[\[{]\s*[\[{"].*[]}]""", RegexOption.DOT_MATCHES_ALL)
    private val PACKED = Regex("""[A-Za-z0-9+/=\s]+""")

    /** The text comes from anyone, so it may not unpack to more than this. */
    private const val MOST_BYTES = 4_000_000
    private const val MOST_POINTS = 5_000

    /** How Hypixel calls the islands inside, and in the tab list. */
    private val ISLANDS = mapOf(
        "dynamic" to "Private Island",
        "garden" to "Garden",
        "hub" to "Hub",
        "farming_1" to "The Farming Islands",
        "foraging_1" to "The Park",
        "foraging_2" to "Moonglade Marsh",
        "foraging_3" to "Torrhus Canyon",
        "combat_1" to "Spider's Den",
        "combat_3" to "The End",
        "crimson_isle" to "Crimson Isle",
        "mining_1" to "Golemforge",
        "mining_2" to "Deep Caverns",
        "mining_3" to "Dwarven Mines",
        "crystal_hollows" to "Crystal Hollows",
        "mineshaft" to "Mineshaft",
        "fishing_1" to "Backwater Bayou",
        "lotus_atoll" to "Lotus Atoll",
        "safari" to "Critter Safari",
        "dungeon_hub" to "Dungeon Hub",
        "winter" to "Jerry's Workshop",
        "rift" to "The Rift",
    )
    private val IDS = ISLANDS.entries.associate { it.value to it.key }

    /** Throws when the text is none of them. [here] is the island for groups that name none. */
    fun read(text: String, here: String): List<Group> {
        val plain = text.plain

        fun behind(head: String) = unpack(PACKED.matchAt(plain, plain.indexOf(head) + head.length)?.value.orEmpty())
        val groups = when {
            SKYBLOCKER in plain -> {
                behind(SKYBLOCKER).asJsonArray.map { skyblocker(it.asJsonObject, here) }
            }

            ORDERED in plain -> {
                behind(ORDERED).asJsonObject.entrySet().map { (_, group) ->
                    skyblocker(group.asJsonObject, here).copy(ordered = true)
                }
            }

            SKYTILS in plain -> {
                skytils(behind(SKYTILS), here)
            }

            else -> {
                skytils(
                    JSON.find(plain)?.let { JsonParser.parseString(it.value) } ?: unpack(plain.trim(' ', '\n', '`')),
                    here,
                )
            }
        }
        require(groups.sumOf { it.points.size } in 1..MOST_POINTS) { "no points, or too many" }
        return groups
    }

    fun isNewSkytils(text: String) = ANY_SKYTILS in text && SKYTILS !in text

    fun write(groups: List<Group>): String {
        val out = ByteArrayOutputStream()
        val all = JsonArray().apply { groups.forEach { add(skyblocker(it)) } }
        GZIPOutputStream(out).use { it.write(all.toString().toByteArray()) }
        return SKYBLOCKER + Base64.getEncoder().encodeToString(out.toByteArray())
    }

    private fun unpack(text: String): JsonElement {
        val bytes = Base64.getDecoder().decode(text.filterNot(Char::isWhitespace))
        val isPacked = bytes.size > 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()
        val plain = if (isPacked) GZIPInputStream(bytes.inputStream()).use { it.readNBytes(MOST_BYTES + 1) } else bytes
        require(plain.size <= MOST_BYTES) { "too large" }
        return JsonParser.parseString(plain.decodeToString())
    }

    private fun skyblocker(group: JsonObject, here: String) = group(
        group["name"].asString,
        island(group, here),
        group["ordered"]?.asBoolean == true,
        group["waypoints"].asJsonArray.mapIndexed { i, element ->
            val point = element.asJsonObject
            val (x, y, z) = point["pos"].asJsonArray.map { it.asInt }
            Point(name(point["name"], i), BlockPos(x, y, z), color(point["colorComponents"]?.asJsonArray))
        },
    )

    private fun skyblocker(group: Group) = JsonObject().apply {
        addProperty("name", group.name)
        addProperty("island", IDS[group.island] ?: group.island)
        addProperty("ordered", group.ordered)
        add(
            "waypoints",
            JsonArray().apply {
                for (point in group.points) {
                    val color = point.color ?: group.color
                    add(
                        JsonObject().apply {
                            add("pos", JsonArray().apply { listOf(point.at.x, point.at.y, point.at.z).forEach(::add) })
                            addProperty("name", point.name)
                            val parts = listOf(16, 8, 0).map { (color shr it and 0xFF) / 255f }
                            add("colorComponents", JsonArray().apply { parts.forEach(::add) })
                            addProperty("alpha", 0.5f)
                            addProperty("shouldRender", true)
                        },
                    )
                }
            },
        )
    }

    /** `{"categories": [...]}`, or only points: with a name of their own from Skytils, else from Coleweight. */
    private fun skytils(json: JsonElement, here: String): List<Group> {
        if (json.isJsonObject) {
            return json.asJsonObject["categories"].asJsonArray.map { it.asJsonObject }.map {
                group(it["name"].asString, island(it, here), false, points(it["waypoints"].asJsonArray))
            }
        }
        val points = json.asJsonArray
        val isOrdered = points.none { it.asJsonObject.has("name") }
        return listOf(group("Imported", here, isOrdered, points(points)))
    }

    private fun points(all: JsonArray) = all.mapIndexed { i, element ->
        val point = element.asJsonObject
        val (x, y, z) = listOf("x", "y", "z").map { floor(point[it].asDouble).toInt() }
        val name = point["name"] ?: point["options"]?.asJsonObject?.get("name")
        val parts = if (point.has("r")) JsonArray().apply { listOf("r", "g", "b").forEach { add(point[it]) } } else null
        Point(name(name, i), BlockPos(x, y, z), color(parts) ?: point["color"]?.asInt?.and(0xFFFFFF))
    }

    private fun group(name: String, island: String, ordered: Boolean, points: List<Point>): Group {
        // One colour for all is the colour of the group.
        val color = points.map { it.color }.distinct().singleOrNull()
        val own = if (color == null) points else points.map { it.copy(color = null) }
        return Group(clean(name).ifEmpty { "Imported" }, island, color ?: Group.AQUA, ordered, true, own)
    }

    /** One that we do not know keeps its id, or its places would be on the wrong island. */
    private fun island(group: JsonObject, here: String) =
        group["island"]?.asString?.takeIf { it != "unknown" }?.let { ISLANDS[it] ?: clean(it) } ?: here

    /** A number, a text, or a text of the game. */
    private fun name(name: JsonElement?, index: Int) = when {
        name == null -> ""
        name.isJsonObject -> name.asJsonObject["text"]?.asString.orEmpty()
        else -> name.asString
    }.let(::clean).ifEmpty { "${index + 1}" }

    private fun clean(text: String) = text.replace(Regex("§.?|\\p{Cntrl}"), "").trim().take(40)

    private fun color(parts: JsonArray?): Int? {
        if (parts == null || parts.size() < 3) return null
        return (0..2).fold(0) { sum, i -> (sum shl 8) or (parts[i].asFloat.coerceIn(0f, 1f) * 255 + 0.5f).toInt() }
    }
}
