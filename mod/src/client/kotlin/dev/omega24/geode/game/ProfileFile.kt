package dev.omega24.geode.game

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mojang.serialization.JsonOps
import dev.omega24.geode.core.SafeFile
import dev.omega24.geode.core.dataDir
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
    private lateinit var file: SafeFile

    var json = JsonObject()
        private set
        get() {
            if (profile != playing()) {
                profile = playing()
                file = SafeFile(folder().resolve(playing()).resolve(name))
                field = file.read { JsonParser.parseString(it).asJsonObject } ?: JsonObject()
            }
            return field
        }

    fun change(change: JsonObject.() -> Unit) {
        json.change()
        if (playing().isEmpty()) return
        file.write(Gson().toJson(json))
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
