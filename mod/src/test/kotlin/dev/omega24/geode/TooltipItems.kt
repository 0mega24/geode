package dev.omega24.geode

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mojang.serialization.JsonOps
import dev.omega24.geode.data.Catalog
import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Item
import dev.omega24.geode.module.tooltips.Line
import dev.omega24.geode.module.tooltips.Options
import dev.omega24.geode.module.tooltips.Reader
import dev.omega24.geode.module.tooltips.Signs
import dev.omega24.geode.module.tooltips.View
import dev.omega24.geode.module.tooltips.Way
import dev.omega24.geode.module.tooltips.clean
import dev.omega24.geode.module.tooltips.plain
import dev.omega24.geode.ui.components.Ink
import net.minecraft.client.StringSplitter
import net.minecraft.nbt.CompoundTag
import java.io.File
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.io.path.outputStream

/** An item with the name that it has in the tests. */
class Given(val key: String, val item: Item)

/** The items that the tests of the tooltips are about: those of the pictures, and on this PC all that there are. */
object TooltipItems {
    /** Real items, from recordings. */
    val pictured = JsonParser
        .parseString(File("src/gametest/resources/tooltips.json").readText())
        .asJsonObject
        .entrySet()
        .associate { (key, value) ->
            val json = value.asJsonObject
            val lore = json["lore"].asJsonArray.map { it.asString }
            key to item(json["name"].asString, lore, json["data"].asJsonObject)
        }

    /** Those with an id; the others are buttons of a menu. */
    val real = pictured.filterValues { it.id.isNotEmpty() }.map { (key, item) -> Given(key, item) }

    private val enchants = Enchants.load()

    fun read(item: Item, enchants: Enchants = this.enchants) =
        Reader(enchants).read(item.lines, emptySet(), isItem = item.id.isNotEmpty(), isPet = item.id == "PET")

    fun read(key: String) = read(pictured.getValue(key))

    /** What stands on its card, without a key or with Alt. */
    fun lines(key: String, isWhole: Boolean = false, options: Options = Options()) =
        View(Way(options, isWhole), enchants).write(read(key))

    fun lines(item: Item, isWhole: Boolean = false, options: Options = Options()) =
        View(Way(options, isWhole), enchants).write(read(item))

    /** The same as texts, without colours and without our signs, which are only drawn. */
    fun texts(lines: List<Line>) = lines.flatMap { it.texts }.map { plain(it).filterNot(Signs::isOurs) }

    fun item(name: String, lore: List<String>, data: JsonObject) = Item(
        (listOf(name) + lore).map(::clean),
        CompoundTag.CODEC
            .parse(JsonOps.INSTANCE, data)
            .result()
            .orElse(CompoundTag()),
    )

    /** One that only a test has. */
    fun item(vararg lines: String, id: String = "TEST") =
        Item(lines.toList(), CompoundTag().apply { putString("id", id) })

    /** The part of the item data that is in the repo. */
    fun catalog(folder: Path): Catalog {
        val zip = folder.resolve("neu.zip")
        val files = JsonParser.parseString(File("src/gametest/resources/neu.json").readText()).asJsonObject
        ZipOutputStream(zip.outputStream()).use { out ->
            for ((name, json) in files.entrySet()) {
                out.putNextEntry(ZipEntry("repo/$name"))
                out.write(json.toString().toByteArray())
            }
        }
        return Catalog.read(zip)
    }

    /** All of `GEODE_NEU=<neu.zip>`; null when nobody says where it is. */
    fun allCatalog() = System.getenv("GEODE_NEU")?.let { Catalog.read(Path.of(it)) }

    fun all(catalog: Catalog) = catalog.items.values.filter { !it.isBeing }.map {
        val data = JsonObject().apply { addProperty("id", if (it.isPet) "PET" else it.id) }
        Given("${it.id} (data)", item(it.name, it.lore, data))
    }

    /**
     * All that you ever saw with an id of the game, or all without one, from `GEODE_RECORDINGS=<folder>`. A button can
     * name another player, so it has no key.
     */
    fun recorded(hasId: Boolean): List<Given>? {
        val folder = System.getenv("GEODE_RECORDINGS") ?: return null
        val seen = LinkedHashMap<List<String>, Given>()
        for (slot in File(folder).listFiles { it -> it.extension == "jsonl" }!!.flatMap(::slots)) {
            val parts = slot["components"] as? JsonObject ?: continue
            val data = parts["minecraft:custom_data"] as? JsonObject ?: JsonObject()
            if ((data["id"] == null) == hasId) continue
            val name = coded(parts["minecraft:custom_name"] ?: continue, isFull = !hasId)
            val lore = parts["minecraft:lore"]?.asJsonArray?.map { coded(it, isFull = !hasId) }.orEmpty()
            val item = if (hasId) item(name, lore, data) else Item(listOf(name) + lore, CompoundTag())
            seen.putIfAbsent(listOf(name) + lore, Given("${if (hasId) plain(name) else "button"} #${seen.size}", item))
        }
        return seen.values.toList()
    }

    /** The last line can be half a line when the game still writes. */
    private fun slots(file: File): List<JsonObject> = file.readLines().filter { "\"items\"" in it }.flatMap { line ->
        val json = runCatching { JsonParser.parseString(line).asJsonObject }.getOrNull()
        (json?.get("items") as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
    }

    /** [isFull] with all that a text can have besides its colour. */
    private fun coded(json: JsonElement, above: String = "", isFull: Boolean = false): String {
        if (json.isJsonPrimitive) return above + json.asString
        if (json.isJsonArray) return json.asJsonArray.joinToString("") { coded(it, above, isFull) }
        val part = json.asJsonObject
        val color = part["color"]?.asString?.let { COLORS[it] }?.let { "§$it" } ?: above
        val text = part["text"]?.asString.orEmpty()
        val style = FORMATS.filter { (name) -> isFull && part[name]?.asBoolean == true }.joinToString("") { it.second }
        return (if (text.isEmpty()) "" else color + style + text) +
            part["extra"]?.asJsonArray?.joinToString("") { coded(it, color, isFull) }.orEmpty()
    }

    private val FORMATS = listOf("bold" to "§l", "strikethrough" to "§m", "obfuscated" to "§k")
    private val COLORS = (
        "black dark_blue dark_green dark_aqua dark_red dark_purple gold gray dark_gray blue green aqua red " +
            "light_purple yellow white"
    ).split(' ').zip("0123456789abcdef".toList()).toMap()

    private val letters =
        ImageIO.read(StringSplitter::class.java.getResource("/assets/minecraft/textures/font/ascii.png"))

    /** From the picture of the letters: each is as wide as its last column that is not empty, and one more. */
    private val widths = List(128) { letter ->
        val (left, top) = letter % 16 * 8 to letter / 16 * 8
        val last = (7 downTo 0).firstOrNull { x -> (0..7).any { letters.getRGB(left + x, top + it) ushr 24 != 0 } }
        if (letter == ' '.code) 4 else (last ?: -1) + 2
    }

    /** Letters as the game has them, without a window. */
    val font = StringSplitter { letter, style ->
        val width = when {
            letter == Ink.BOUND.code -> 4
            letter == Signs.BESIDE.code -> 2
            letter in 0xF700..0xF7FF -> 8
            letter < 0x80 -> widths[letter]
            else -> 9
        }
        width + if (style.isBold) 1f else 0f
    }
}
