package dev.omega24.geode.game

import com.google.common.collect.MapMaker
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import dev.omega24.geode.core.SafeFile
import dev.omega24.geode.core.dataDir
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.model.EquipmentClientInfo.LayerType
import net.minecraft.client.resources.palette.PalettedTextureManager.Handle
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.item.equipment.trim.ArmorTrim
import java.util.Optional

/**
 * How you alone see one item. What is null stays as the server sent it. With [trimColors] the material of the [trim] is
 * the nearest one, which the picture in a slot shows. A [trimFile] of the [TrimFolder] takes the place of its pattern. Its
 * colors run through it with [trimMoves].
 */
data class ItemLook(
    val name: List<NameLetter>? = null,
    val dye: Int? = null,
    val trim: String? = null,
    val glint: Boolean? = null,
    val model: String? = null,
    val trimColors: List<Int>? = null,
    val trimFile: String? = null,
    val trimMoves: Boolean? = null,
) {
    @Transient private var built: ArmorTrim? = null

    @delegate:Transient private val drawn by lazy { name?.let(::DrawnName) }

    fun name() = drawn?.now()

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
    private val file by lazy { SafeFile(dataDir.resolve("item-looks.json")) }
    private val looks: MutableMap<String, ItemLook> by lazy {
        file.read(::parse) ?: LinkedHashMap()
    }

    // The game copies items all the time, but the copies share this one object.
    private val found = MapMaker().weakKeys().makeMap<CustomData, Optional<ItemLook>>()
    var isUsed = false

    /** Whether items shine as the server says; false for never. */
    var hasGlint = true

    /** Whether names and trims may move; else each stands still as it begins. */
    var hasMoves = true

    fun of(stack: ItemStack): ItemLook? {
        if (!isUsed || looks.isEmpty()) return null
        val data = stack.get(DataComponents.CUSTOM_DATA) ?: return null
        return found.getOrPut(data) { Optional.ofNullable(looks[stack.uuid]) }.orElse(null)
    }

    /** You see it at once; [save] keeps it. */
    fun set(stack: ItemStack, look: ItemLook?) {
        if (look == null || look == ItemLook()) looks.remove(stack.uuid) else looks[stack.uuid] = look
        found.clear()
    }

    fun change(stack: ItemStack, new: ItemLook.() -> ItemLook) = set(stack, (of(stack) ?: ItemLook()).new())

    fun save() = file.write(write(looks))

    /** A name was one text with `§` codes before each letter had a color of its own. */
    fun parse(text: String): MutableMap<String, ItemLook> {
        val all = JsonParser.parseString(text).asJsonObject
        for (look in all.asMap().values.map { it.asJsonObject }) {
            val coded = look.get("name")?.takeIf { it.isJsonPrimitive } ?: continue
            val name = dev.omega24.geode.hud.Theme
                .paint(coded.asString)
            look.add("name", GSON.toJsonTree(name.letters))
        }
        return GSON.fromJson(all, object : TypeToken<LinkedHashMap<String, ItemLook>>() {}.type)
    }

    fun write(looks: Map<String, ItemLook>): String = GSON.toJson(looks)

    fun name(stack: ItemStack, name: Component): Component = of(stack)?.name() ?: name

    fun glint(stack: ItemStack, glint: Boolean) = (of(stack)?.glint ?: glint) && (hasGlint || !Boards.place.inSkyBlock)

    fun dye(stack: ItemStack, color: Int) = of(stack)?.dye?.let { it or 0xFF000000.toInt() } ?: color

    fun trim(stack: ItemStack, trim: ArmorTrim?) = of(stack)?.trim() ?: trim

    fun trimTexture(stack: ItemStack, layer: LayerType, usual: Handle) =
        of(stack)?.let { TrimTextures.of(it, layer) } ?: usual

    fun model(stack: ItemStack, model: Identifier?) =
        of(stack)?.model?.let(Identifier::tryParse) ?: GeodeTextures.model(stack) ?: model

    private val GSON = GsonBuilder().setPrettyPrinting().create()
}
