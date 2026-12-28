package dev.omega24.geode.game

import com.google.common.collect.MapMaker
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import dev.omega24.geode.core.dataDir
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.item.equipment.trim.ArmorTrim
import java.util.Optional
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** How you alone see one item. What is null stays as the server sent it. */
data class ItemLook(
    val name: String? = null,
    val dye: Int? = null,
    val trim: String? = null,
    val glint: Boolean? = null,
    val model: String? = null,
) {
    @Transient private var built: ArmorTrim? = null

    /** `pattern material`; null while the world does not know them. */
    fun trim(): ArmorTrim? {
        built?.let { return it }
        val (pattern, material) = trim?.split(' ')?.takeIf { it.size == 2 } ?: return null
        val all = Minecraft.getInstance().level?.registryAccess() ?: return null
        val patterns = all.lookupOrThrow(Registries.TRIM_PATTERN)
        val materials = all.lookupOrThrow(Registries.TRIM_MATERIAL)
        return ArmorTrim(
            materials.get(Identifier.parse(material)).orElse(null) ?: return null,
            patterns.get(Identifier.parse(pattern)).orElse(null) ?: return null,
        ).also { built = it }
    }
}

/** Own names, dyes, trims and models for single items, by their id. After CustomItems of SkyOcean, own code. */
object ItemLooks {
    private val file = dataDir.resolve("item-looks.json")
    private val looks: MutableMap<String, ItemLook> by lazy {
        val type = object : TypeToken<LinkedHashMap<String, ItemLook>>() {}.type
        // A file that cannot be read is an error: writing over it would lose your work.
        if (file.exists()) GSON.fromJson(file.readText(), type) ?: LinkedHashMap() else LinkedHashMap()
    }

    // The game copies items all the time, but the copies share this one object.
    private val found = MapMaker().weakKeys().makeMap<CustomData, Optional<ItemLook>>()
    var isUsed = false

    /** Whether items shine as the server says; false for never. */
    var hasGlint = true

    fun of(stack: ItemStack): ItemLook? {
        if (!isUsed || looks.isEmpty()) return null
        val data = stack.get(DataComponents.CUSTOM_DATA) ?: return null
        return found.getOrPut(data) { Optional.ofNullable(looks[stack.uuid]) }.orElse(null)
    }

    fun set(stack: ItemStack, look: ItemLook?) {
        if (look == null || look == ItemLook()) looks.remove(stack.uuid) else looks[stack.uuid] = look
        found.clear()
        file.parent.createDirectories()
        val part = file.resolveSibling("${file.fileName}.part")
        part.writeText(GSON.toJson(looks))
        part.moveTo(file, overwrite = true)
    }

    fun name(stack: ItemStack, name: Component): Component =
        of(stack)?.name?.let {
            dev.omega24.geode.hud.Theme
                .paint(it)
        } ?: name

    fun glint(stack: ItemStack, glint: Boolean) = (of(stack)?.glint ?: glint) && (hasGlint || !Boards.place.inSkyBlock)

    fun dye(stack: ItemStack, color: Int) = of(stack)?.dye?.let { it or 0xFF000000.toInt() } ?: color

    fun trim(stack: ItemStack, trim: ArmorTrim?) = of(stack)?.trim() ?: trim

    fun model(stack: ItemStack, model: Identifier?) =
        of(stack)?.model?.let(Identifier::tryParse) ?: OwnArt.model(stack) ?: model

    private val GSON = GsonBuilder().setPrettyPrinting().create()
}
