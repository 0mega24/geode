package dev.omega24.geode.game

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mojang.serialization.JsonOps
import dev.omega24.geode.core.SafeFile
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.log
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack
import java.nio.file.Path

/** A small file beside the pages of the profile that you play on. */
class ProfileFile(
    private val name: String,
    private val folder: () -> Path = { dataDir.resolve("stock") },
    private val playing: () -> String = StorageContents::profile,
) {
    private var profile: String? = null
    private var round = 0
    private lateinit var file: SafeFile

    /** What [keep] changed and no file has yet. */
    private var unsaved: JsonObject? = null

    var json = JsonObject()
        private set
        get() {
            if (profile != playing() || round != rounds) {
                if (round == rounds) save() else unsaved = null
                profile = playing()
                round = rounds
                file = SafeFile(folder().resolve(playing()).resolve(name))
                field = file.read { JsonParser.parseString(it).asJsonObject } ?: JsonObject()
            }
            return field
        }

    fun change(change: JsonObject.() -> Unit) {
        keep(change)
        save()
    }

    /** For what changes all the time: it is in the file after [save], or as soon as you play on another profile. */
    fun keep(change: JsonObject.() -> Unit) {
        unsaved = json.apply(change)
    }

    fun save() {
        val new = unsaved ?: return
        unsaved = null
        if (!profile.isNullOrEmpty()) file.write(Gson().toJson(new))
    }

    /** The counts in [part], such as `{"loot": {"Fine Onyx": 2}}`. */
    fun numbers(part: String) = part(part).entrySet().map { it.key to it.value.asLong }

    fun raise(part: String, name: String, by: Long) = change {
        add(part, part(part).apply { addProperty(name, (get(name)?.asLong ?: 0) + by) })
    }

    fun part(name: String) = json[name]?.asJsonObject ?: JsonObject()

    /** The counts of [part] in one line for the chat, the most first; null when there are none. */
    fun line(title: String, part: String) = line(title, numbers(part))

    fun line(title: String, all: List<Pair<String, Long>>) = all
        .takeIf { it.isNotEmpty() }
        ?.sortedByDescending { it.second }
        ?.joinToString("§8, ", "§e$title: ") { (name, count) -> "§f$name §7${grouped(count)}" }

    companion object {
        private var rounds = 0

        /** Something else wrote them, so all are read again. */
        fun readAgain() {
            rounds++
        }
    }
}

/** Items as they stand in our files. Both need a world, because it knows the enchantments. */
object SavedItems {
    private fun ops() = Minecraft
        .getInstance()
        .level
        ?.registryAccess()
        ?.createSerializationContext(JsonOps.INSTANCE)

    fun read(json: JsonElement?): ItemStack {
        val ops = ops() ?: return ItemStack.EMPTY
        return ItemStack.OPTIONAL_CODEC
            .parse(ops, json ?: return ItemStack.EMPTY)
            .resultOrPartial(log::warn)
            .orElse(ItemStack.EMPTY)
    }

    fun write(stack: ItemStack): JsonElement = ops()
        ?.let {
            ItemStack.OPTIONAL_CODEC
                .encodeStart(it, stack)
                .resultOrPartial(log::warn)
                .orElse(null)
        } ?: JsonObject()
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
