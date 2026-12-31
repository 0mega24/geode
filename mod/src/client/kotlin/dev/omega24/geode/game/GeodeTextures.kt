package dev.omega24.geode.game

import com.google.common.collect.MapMaker
import com.google.gson.JsonParser
import dev.omega24.geode.core.log
import net.fabricmc.fabric.api.resource.v1.ResourceLoader
import net.minecraft.core.component.DataComponents
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.server.packs.resources.ResourceManagerReloadListener
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.item.equipment.EquipmentAsset
import net.minecraft.world.item.equipment.EquipmentAssets
import java.util.Optional

/**
 * The pictures that the Geode texture pack brings, made by `textures/pack.py`. What it does not have stays as it is,
 * so the pack can grow one picture at a time:
 * - `items/icon/<name>.json`: the picture of a button or a page, in place of an item of the game.
 * - `textures/gui/sprites/icon/<name>.png`: a small sign of the HUD, gray, so it takes the colour of the theme.
 * - `looks.json`: SkyBlock id to the model in a slot and to the armor on the body.
 */
object GeodeTextures : ResourceManagerReloadListener {
    private class ArtLook(val model: Identifier?, val armor: Optional<ResourceKey<EquipmentAsset>>?)

    private val LOOKS = id("looks.json")
    private var icons = emptySet<String>()
    private var drawn = emptySet<String>()

    /** Shows the icons that come with Geode in place of items of the game. Those of a texture pack always show. */
    var isDrawn = false
    private var signs = emptyMap<String, Identifier>()
    private var looks = emptyMap<String, ArtLook>()

    // By the data of the stack itself: it is asked for each item in every frame.
    private val found = MapMaker().weakKeys().makeMap<CustomData, Optional<ArtLook>>()

    override fun onResourceManagerReload(manager: ResourceManager) {
        icons = names(manager, "items/icon", ".json")
        drawn = names(manager, "items/drawn", ".json")
        signs = names(manager, "textures/gui/sprites/icon", ".png").associateWith { id("icon/$it") }
        looks =
            manager
                .getResource(LOOKS)
                .map { file ->
                    file.openAsReader().use { read(it.readText()) }
                }.orElse(emptyMap())
        found.clear()
    }

    private fun names(manager: ResourceManager, folder: String, end: String) = manager
        .listResources(folder) { it.namespace == "geode" && it.path.endsWith(end) }
        .keys
        .mapTo(HashSet()) { it.path.removePrefix("$folder/").removeSuffix(end) }

    /** `{ "ID": { "model": "geode:set/helmet", "armor": "geode:set" } }`; a mistake in it must not stop the game. */
    private fun read(text: String): Map<String, ArtLook> = try {
        JsonParser.parseString(text).asJsonObject.entrySet().associate { (id, value) ->
            val look = value.asJsonObject
            val armor = look["armor"]?.asString?.let {
                ResourceKey.create(EquipmentAssets.ROOT_ID, Identifier.parse(it))
            }
            id to ArtLook(look["model"]?.asString?.let(Identifier::parse), armor?.let { Optional.of(it) })
        }
    } catch (e: RuntimeException) {
        log.error("{} of the texture pack is broken and left out", LOOKS, e)
        emptyMap()
    }

    /** [plain] with the own picture for [name], when there is one. */
    fun icon(name: String, plain: ItemStack): ItemStack {
        val folder = if (name in icons) {
            "icon"
        } else if (isDrawn && name in drawn) {
            "drawn"
        } else {
            return plain
        }
        // A copy, because the item can be the one that all others show too.
        return plain.copy().apply { set(DataComponents.ITEM_MODEL, id("$folder/$name")) }
    }

    /** Whether [stack] shows a picture of ours. */
    fun has(stack: ItemStack) = stack.get(DataComponents.ITEM_MODEL)?.namespace == "geode"

    /** The sprite for a sign of the HUD, or null to draw the one out of pixels. */
    fun sign(name: String): Identifier? = signs[name]

    fun model(stack: ItemStack): Identifier? = of(stack)?.model

    fun armor(stack: ItemStack, sent: Optional<ResourceKey<EquipmentAsset>>) = of(stack)?.armor ?: sent

    private fun of(stack: ItemStack): ArtLook? {
        if (looks.isEmpty()) return null
        val data = stack.get(DataComponents.CUSTOM_DATA) ?: return null
        return found.getOrPut(data) { Optional.ofNullable(looks[stack.skyId]) }.orElse(null)
    }

    private fun id(path: String) = Identifier.fromNamespaceAndPath("geode", path)
}
