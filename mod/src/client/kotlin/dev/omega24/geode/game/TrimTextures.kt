package dev.omega24.geode.game

import com.mojang.blaze3d.platform.NativeImage
import dev.omega24.geode.core.log
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.client.resources.metadata.texture.PaletteMetadataSection
import net.minecraft.client.resources.model.EquipmentClientInfo.LayerType
import net.minecraft.client.resources.palette.Palette
import net.minecraft.client.resources.palette.PaletteMapping
import net.minecraft.client.resources.palette.PalettedTextureManager.Handle
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB
import java.io.IOException

/**
 * Trims in colors that no material has. The game keeps each trim with its colors until the resources load again, so
 * these are not among its own: the wheel gives a new color with each move of the mouse. The last [MOST] are kept.
 */
object TrimTextures {
    private data class Dress(val pattern: Identifier, val layer: LayerType, val colors: List<Int>)

    /** A texture of its own, so a place on it is the same as on the picture. */
    private class WholePicture(private val name: Identifier) : Handle {
        override fun textureLocation() = name

        override fun getU(offset: Float) = offset

        override fun getV(offset: Float) = offset
    }

    /** Its [place] is part of its name. Without a [handle] the pattern has no picture. */
    private class KeptTexture(val place: Int, val handle: Handle?)

    /** The one that was not drawn for the longest time comes first. */
    private val made = LinkedHashMap<Dress, KeptTexture>(MOST, 1f, true)

    fun of(look: ItemLook, layer: LayerType): Handle? {
        val colors = look.trimColors?.ifEmpty { null } ?: return null
        val pattern = look
            .trim()
            ?.pattern
            ?.value()
            ?.assetId ?: return null
        val dress = Dress(pattern, layer, colors)
        return made.getOrPut(dress) { freePlace().let { KeptTexture(it, make(dress, it)) } }.handle
    }

    /** The game remembers each name of a texture, so a new one takes that of the oldest. */
    private fun freePlace(): Int {
        if (made.size < MOST) return made.size
        val (oldest, its) = made.entries.first()
        made.remove(oldest)
        return its.place
    }

    private fun make(dress: Dress, place: Int): Handle? {
        val game = Minecraft.getInstance()
        val path = dress.pattern.withPath { "textures/${dress.layer.trimAssetPrefix()}/$it.png" }
        return try {
            val file = game.resourceManager.getResourceOrThrow(path)
            val gray = file
                .metadata()
                .getSection(PaletteMetadataSection.TYPE)
                .orElse(null)
                ?.let { palette(it.basePalette) }
            val picture = file.open().use(NativeImage::read).use { it.mappedCopy(mapping(gray, it, dress.colors)) }
            val name = Identifier.fromNamespaceAndPath("geode", "trim/$place")
            game.textureManager.register(name, DynamicTexture({ "$name" }, picture))
            WholePicture(name)
        } catch (e: IOException) {
            log.warn("Could not read {}", path, e)
            null
        }
    }

    private fun palette(name: Identifier) =
        Palette.load(Minecraft.getInstance().resourceManager.getResourceOrThrow(Palette.ID_CONVERTER.idToFile(name)))

    /** A pattern of a resource pack can have its colors in the picture; then those stay. */
    private fun mapping(gray: Palette?, picture: NativeImage, colors: List<Int>): PaletteMapping {
        val all = gray?.let { List(it.size(), it::get) } ?: return PaletteMapping.NONE
        val there = picture.pixels
            .filter { ARGB.alpha(it) > 0 }
            .map(ARGB::opaque)
            .toSet()
        val new = if (colors.size == 1) shades(colors[0], all.size) else spread(colors, all.map { it in there })
        return PaletteMapping.create(gray, Palette.of(*new.toIntArray()))
    }

    /** From light to dark, as the game has [count] of them for a material. */
    fun shades(color: Int, count: Int) = List(count) { i ->
        val place = i / (count - 1.0)
        ARGB.opaque(
            if (place < LIGHT) {
                ARGB.srgbLerp(((LIGHT - place) * SHINE / LIGHT).toFloat(), color, WHITE)
            } else {
                ARGB.scaleRGB(color, (1 - (place - LIGHT) * DARK).toFloat())
            },
        )
    }

    /** Most patterns have half of the shades, so [colors] go over those that are [there], and all of them are seen. */
    fun spread(colors: List<Int>, there: List<Boolean>): List<Int> {
        val last = (there.count { it } - 1).coerceAtLeast(1)
        return there.indices.map { i ->
            ARGB.opaque(colors.colorAt(there.take(i).count { it } * colors.lastIndex / last.toDouble()))
        }
    }

    private const val MOST = 64
    private const val WHITE = -1

    /** Where the color itself is, how white the lightest shade is, and how dark the last one. */
    private const val LIGHT = 1 / 7.0
    private const val SHINE = 0.4
    private const val DARK = 0.95
}
