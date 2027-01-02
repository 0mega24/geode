package dev.omega24.geode.game

import com.mojang.blaze3d.platform.NativeImage
import dev.omega24.geode.core.log
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.client.resources.metadata.texture.PaletteMetadataSection
import net.minecraft.client.resources.model.EquipmentClientInfo.LayerType
import net.minecraft.client.resources.palette.Palette
import net.minecraft.client.resources.palette.PalettedTextureManager.Handle
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB
import net.minecraft.util.Util
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.inputStream

/**
 * Trims from your own files, in colors that no material has, and moving ones. The game keeps each trim with its colors
 * until the resources load again, so these are not among its own: the wheel gives a new color with each move of the
 * mouse. The last ones are kept, as many as [MOST_KEPT] pixels hold.
 */
object TrimTextures {
    /** From the [file] of that name, or else the [pattern]. Without [colors] it has those of the [material]. */
    private data class Dress(
        val pattern: Identifier,
        val file: String?,
        val layer: LayerType,
        val colors: List<Int>?,
        val material: Identifier,
        val isMoving: Boolean,
    )

    /** One of the pictures on a texture that has [across] and [down] of them. */
    private class PartOfTexture(val name: Identifier, val x: Int, val y: Int, val across: Int, val down: Int) : Handle {
        override fun textureLocation() = name

        override fun getU(offset: Float) = (x + offset) / across

        override fun getV(offset: Float) = (y + offset) / down
    }

    /**
     * All that a trim looks like while it moves, on one texture: a column for each of the [steps] of its colors, and
     * below each other the [frames] of its file. So the card gets it once, and a moving trim costs as much as a still one.
     */
    private class Film(val name: Identifier, val pixels: Int, val steps: Int, val frames: TrimFrames) {
        private val parts =
            List(steps) { x -> List(frames.count) { y -> PartOfTexture(name, x, y, steps, frames.count) } }

        fun at(millis: Long) = parts[(millis * steps / TURN_MS % steps).toInt()][frames.at(millis)]
    }

    /** The one that was not drawn for the longest time comes first. Null is for a pattern without a picture. */
    private val made = LinkedHashMap<Dress, Film?>(16, 0.75f, true)

    /** How often a file had changed when the kept ones were made. */
    private var seen = 0

    /** A name for each texture, as the game remembers them. */
    private val names = ArrayDeque(List(MOST) { Identifier.fromNamespaceAndPath("geode", "trim/$it") })

    /** What all of them take on the graphics card, at 4 bytes each. */
    val pixels get() = made.values.sumOf { it?.pixels ?: 0 }

    fun of(look: ItemLook, layer: LayerType): Handle? {
        val colors = look.trimColors?.ifEmpty { null }
        val isMoving = look.trimMoves == true
        if (colors == null && look.trimFile == null && !isMoving) return null
        val trim = look.trim() ?: return null
        forgetOld()
        val (pattern, material) = trim.pattern.value().assetId to trim.material.value().paletteId
        val dress = Dress(pattern, look.trimFile, layer, colors, material, isMoving)
        if (dress !in made) made[dress] = make(dress)
        return made[dress]?.at(if (ItemLooks.hasMoves) Util.getMillis() else 0)
    }

    /** What was made of files that are others now. */
    private fun forgetOld() {
        if (TrimFolder.OWN.changes == seen) return
        while (made.isNotEmpty()) dropOldest()
        areGray.clear()
        last = null
        seen = TrimFolder.OWN.changes
    }

    private fun dropOldest() {
        val film = made.remove(made.keys.first()) ?: return
        Minecraft.getInstance().textureManager.release(film.name)
        names.addLast(film.name)
    }

    private val areGray = HashMap<String, Boolean>()

    /** Whether the file of [name] is in the grays of the game, so that it takes a color. */
    fun isGray(name: String): Boolean {
        forgetOld()
        return areGray.getOrPut(name) {
            try {
                val grays = palette(BASE)
                TrimFolder.OWN.files(name).all { TrimPaint(read(it), grays).isGray }
            } catch (e: IOException) {
                log.warn("Could not read the trim {}", name, e)
                false
            }
        }
    }

    private fun read(file: Path) = file.inputStream().use(NativeImage::read).use(TrimPaint::Pixels)

    /** The last file, so that the wheel does not read it again for each color. */
    private class LastFile(val path: Path, val paint: TrimPaint, val frames: TrimFrames)

    private var last: LastFile? = null

    private fun make(dress: Dress): Film? = try {
        if (dress.file == null) ofGame(dress) else ofFile(dress.file, dress)
    } catch (e: IOException) {
        log.warn("Could not make the trim {}", dress, e)
        null
    }

    private fun ofGame(dress: Dress): Film {
        val path = dress.pattern.withPath { "textures/${dress.layer.trimAssetPrefix()}/$it.png" }
        val file = Minecraft.getInstance().resourceManager.getResourceOrThrow(path)
        val gray = file
            .metadata()
            .getSection(PaletteMetadataSection.TYPE)
            .orElse(null)
            ?.basePalette
        val pixels = file.open().use(NativeImage::read).use(TrimPaint::Pixels)
        return film(TrimPaint(pixels, gray?.let(::palette).orEmpty()), dress, TrimFrames.STILL)
    }

    /** Nothing of it is seen on the part of the body that has no file, or one that is wrong. */
    private fun ofFile(own: String, dress: Dress): Film {
        val file = TrimFolder.OWN.file(own, dress.layer)?.takeIf { it == last?.path || TrimFolder.fault(it) == null }
            ?: return film(TrimPaint(TrimPaint.Pixels(1, 1, IntArray(1)), emptyList()), dress, TrimFrames.STILL)
        val its = last?.takeIf { it.path == file } ?: read(file).let {
            val grays = if (isGray(own)) palette(BASE) else emptyList()
            LastFile(file, TrimPaint(it, grays), TrimFrames.of(file, it.wide, it.high))
        }
        last = its
        return film(its.paint, dress, its.frames)
    }

    private fun film(paint: TrimPaint, dress: Dress, frames: TrimFrames): Film {
        val colors = when (dress.colors?.size) {
            null -> palette(dress.material)
            1 -> TrimColors.shades(dress.colors[0], paint.isThere.size)
            else -> dress.colors
        }
        val size = paint.pixels.run { wide * high }
        val isMoving = dress.isMoving && paint.isThere.isNotEmpty()
        val steps = if (isMoving) minOf(STEPS, WIDEST / paint.pixels.wide, MOST_PIXELS / size) else 1
        val isSpread = dress.isMoving || dress.colors.orEmpty().size > 1
        val all = paint.inColors(
            List(steps) { if (isSpread) TrimColors.spread(colors, paint.isThere, it / steps.toDouble()) else colors },
        )
        while (made.isNotEmpty() && (names.isEmpty() || pixels + size * steps > MOST_KEPT)) dropOldest()
        val name = names.removeFirst()
        Minecraft.getInstance().textureManager.register(name, DynamicTexture({ "$name" }, all))
        return Film(name, size * steps, steps, frames)
    }

    private fun palette(name: Identifier): List<Int> {
        val file = Minecraft.getInstance().resourceManager.getResourceOrThrow(Palette.ID_CONVERTER.idToFile(name))
        return Palette.load(file).run { List(size()) { ARGB.opaque(get(it)) } }
    }

    private val BASE = Identifier.withDefaultNamespace("trim_base")
    private const val MOST = 64

    /** 64 MB for all, and 8 MB for one, which is what the widest file with the most frames has. */
    private const val MOST_KEPT = 1 shl 24
    const val MOST_PIXELS = 1 shl 21
    private const val WIDEST = 8192

    /** How long colors take until they are back where they began, and in how many steps, if so many have room. */
    private const val TURN_MS = 4000L
    private const val STEPS = 48
}
