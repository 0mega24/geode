package dev.omega24.geode.game

import dev.omega24.geode.core.configDir
import net.minecraft.client.resources.model.EquipmentClientInfo.LayerType
import net.minecraft.util.PngInfo
import net.minecraft.util.Util
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.inputStream
import kotlin.io.path.isSameFileAs
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.moveTo
import kotlin.io.path.name
import kotlin.io.path.nameWithoutExtension

/**
 * Trims of your own, as the game has them in a resource pack: `Fire.png` for what is on the upper body, the head and
 * the feet, and `Fire_legs.png` for the legs. One of the two is enough. One that moves has a `.mcmeta` with it.
 */
class TrimFolder(val path: Path) {
    /** Goes up when a file changed, so what was made of the old one is not used. */
    var changes = 0
        private set

    fun changed() {
        changes++
    }

    /** The name of a file is the name of its trim. */
    fun names(): List<String> = if (path.exists()) {
        path
            .listDirectoryEntries("*.png")
            .map { trimName(it) }
            .distinct()
            .sorted()
    } else {
        emptyList()
    }

    fun file(name: String, layer: LayerType): Path? =
        ENDS[layer]?.let { path.resolve("$name$it.png") }?.takeIf { it.exists() }

    fun files(name: String) = listOfNotNull(file(name, LayerType.HUMANOID), file(name, LayerType.HUMANOID_LEGGINGS))

    /** What is wrong with the files of [name]; null when they can be worn. */
    fun fault(name: String): String? {
        val files = files(name)
        return if (files.isEmpty()) "$name is gone" else files.firstNotNullOfOrNull(::fault)
    }

    /** Copies the pictures that were dropped on the page. An older file with the same name goes into the folder `old`. */
    fun take(files: List<Path>): Taken {
        val pictures = files.filter { it.extension != "mcmeta" }.ifEmpty { files }
        val fault = pictures.firstNotNullOfOrNull(::fault)
        if (fault != null) return Taken(null, fault)
        return try {
            path.createDirectories()
            pictures.forEach(::copy)
            changed()
            Taken(pictures.firstOrNull()?.let { trimName(it) }, null)
        } catch (e: IOException) {
            Taken(null, "Could not copy: ${e.message.orEmpty()}")
        }
    }

    /** The [name] of the trim that came in, or its [fault]. */
    class Taken(val name: String?, val fault: String?)

    private fun copy(from: Path) {
        val to = path.resolve("${from.nameWithoutExtension}.png")
        if (to.exists() && to.isSameFileAs(from)) return
        for ((its, new) in listOf(from to to, TrimFrames.besides(from) to TrimFrames.besides(to))) {
            if (new.exists()) new.moveTo(old().resolve("${Util.getFilenameFormattedDateTime()} ${new.name}"))
            if (its.exists()) its.copyTo(new)
        }
    }

    private fun old() = path.resolve("old").createDirectories()

    companion object {
        private const val LEGS = "_legs"
        private val ENDS = mapOf(LayerType.HUMANOID to "", LayerType.HUMANOID_LEGGINGS to LEGS)
        private const val WIDE = 64
        private const val WIDEST = 512
        private const val HIGHEST = 8192

        val OWN by lazy { TrimFolder(configDir.resolve("trims")) }

        private fun trimName(file: Path) = file.nameWithoutExtension.removeSuffix(LEGS)

        fun fault(picture: Path): String? {
            if (!picture.extension.equals("png", ignoreCase = true)) return "${picture.name} is no PNG"
            val isMoving = try {
                TrimFrames.told(picture) != null
            } catch (_: IOException) {
                return "${TrimFrames.besides(picture).name} cannot be read"
            }
            return try {
                val size = picture.inputStream().use(PngInfo::fromStream)
                sizeFault(size.width, size.height, isMoving)?.let { "${picture.name} $it" }
            } catch (_: IOException) {
                "${picture.name} cannot be read"
            }
        }

        /**
         * Twice as wide as high, and so is each frame of one that moves. A sharper picture is fine, until it takes too
         * much of the graphics card.
         */
        fun sizeFault(width: Int, height: Int, isMoving: Boolean): String? {
            val isShaped = width > 0 && width % WIDE == 0 && height > 0 && height % (width / 2) == 0
            val isLarge = width > WIDEST || height > HIGHEST || width * height > TrimTextures.MOST_PIXELS
            return when {
                isShaped && isLarge -> "is ${width}x$height, which is too large"
                isShaped && (isMoving || height == width / 2) -> null
                isShaped && height > width -> "needs a .mcmeta to move"
                else -> "is ${width}x$height, not 64x32"
            }
        }
    }
}
