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
import kotlin.io.path.inputStream

/**
 * Trims from your own files, and in colors that no material has. The game keeps each trim with its colors until the
 * resources load again, so these are not among its own: the wheel gives a new color with each move of the mouse. The
 * last [MOST] are kept.
 */
object TrimTextures {
    /** From the [file] of that name, or else the [pattern]. Without [colors] it has those of the [material]. */
    private data class Dress(
        val pattern: Identifier,
        val file: String?,
        val layer: LayerType,
        val colors: List<Int>?,
        val material: Identifier,
    )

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
        val colors = look.trimColors?.ifEmpty { null }
        if (colors == null && look.trimFile == null) return null
        val trim = look.trim() ?: return null
        if (TrimFolder.OWN.changes != seen) {
            made.clear()
            seen = TrimFolder.OWN.changes
        }
        val dress = Dress(trim.pattern.value().assetId, look.trimFile, layer, colors, trim.material.value().paletteId)
        return made.getOrPut(dress) { freePlace().let { KeptTexture(it, make(dress, it)) } }.handle
    }

    /** How often a file had changed when the kept ones were made. */
    private var seen = 0

    /** Whether the file of [name] is in the grays of the game, so that it takes a color. */
    fun isGray(name: String): Boolean = try {
        val grays = grays(BASE)
        TrimFolder.OWN.files(name).all { file ->
            file.inputStream().use(NativeImage::read).use { visible(it).all(grays::contains) }
        }
    } catch (e: IOException) {
        log.warn("Could not read the trim {}", name, e)
        false
    }

    /** The game remembers each name of a texture, so a new one takes that of the oldest. */
    private fun freePlace(): Int {
        if (made.size < MOST) return made.size
        val (oldest, its) = made.entries.first()
        made.remove(oldest)
        return its.place
    }

    private fun make(dress: Dress, place: Int): Handle? = try {
        val picture = if (dress.file == null) ofGame(dress) else ofFile(dress.file, dress)
        val name = Identifier.fromNamespaceAndPath("geode", "trim/$place")
        Minecraft.getInstance().textureManager.register(name, DynamicTexture({ "$name" }, picture))
        WholePicture(name)
    } catch (e: IOException) {
        log.warn("Could not make the trim {}", dress, e)
        null
    }

    private fun ofGame(dress: Dress): NativeImage {
        val path = dress.pattern.withPath { "textures/${dress.layer.trimAssetPrefix()}/$it.png" }
        val file = Minecraft.getInstance().resourceManager.getResourceOrThrow(path)
        val gray = file
            .metadata()
            .getSection(PaletteMetadataSection.TYPE)
            .orElse(null)
            ?.basePalette
        return file.open().use(NativeImage::read).use { painted(it, gray, dress) }
    }

    /** Nothing of it is seen on the part of the body that has no file, or one of a wrong size. */
    private fun ofFile(name: String, dress: Dress): NativeImage {
        val file = TrimFolder.OWN.file(name, dress.layer) ?: return NativeImage(1, 1, true)
        return file.inputStream().use(NativeImage::read).use { picture ->
            if (TrimFolder.sizeFault(picture.width, picture.height) != null) return NativeImage(1, 1, true)
            painted(picture, BASE.takeIf { isGray(name) }, dress)
        }
    }

    /** A picture that is not in the grays of [base] has its own colors, and those stay. */
    private fun painted(picture: NativeImage, base: Identifier?, dress: Dress): NativeImage {
        val grays = base?.let(::palette) ?: return picture.mappedCopy(PaletteMapping.NONE)
        val there = visible(picture).toSet()
        val isThere = List(grays.size()) { ARGB.opaque(grays.get(it)) in there }
        val colors = dress.colors
        val new = when {
            colors == null -> palette(dress.material)
            colors.size == 1 -> Palette.of(*shades(colors[0], grays.size()).toIntArray())
            else -> Palette.of(*spread(colors, isThere).toIntArray())
        }
        return picture.mappedCopy(PaletteMapping.create(grays, new))
    }

    private fun visible(picture: NativeImage) = picture.pixels.filter { ARGB.alpha(it) > 0 }.map(ARGB::opaque)

    private fun palette(name: Identifier) =
        Palette.load(Minecraft.getInstance().resourceManager.getResourceOrThrow(Palette.ID_CONVERTER.idToFile(name)))

    private fun grays(name: Identifier) = palette(name).let { all ->
        (0 until all.size()).map { ARGB.opaque(all.get(it)) }.toSet()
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

    private val BASE = Identifier.withDefaultNamespace("trim_base")
    private const val MOST = 64
    private const val WHITE = -1

    /** Where the color itself is, how white the lightest shade is, and how dark the last one. */
    private const val LIGHT = 1 / 7.0
    private const val SHINE = 0.4
    private const val DARK = 0.95
}
