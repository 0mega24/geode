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
 * the feet, and `Fire_legs.png` for the legs. One of the two is enough.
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

    /** Copies what was dropped on the page. An older file with the same name goes into the folder `old`. */
    fun take(files: List<Path>): Taken {
        val fault = files.firstNotNullOfOrNull(::fault)
        if (fault != null) return Taken(null, fault)
        return try {
            path.createDirectories()
            files.forEach(::copy)
            changed()
            Taken(files.firstOrNull()?.let { trimName(it) }, null)
        } catch (e: IOException) {
            Taken(null, "Could not copy: ${e.message.orEmpty()}")
        }
    }

    /** The [name] of the trim that came in, or its [fault]. */
    class Taken(val name: String?, val fault: String?)

    private fun copy(from: Path) {
        val to = path.resolve("${from.nameWithoutExtension}.png")
        if (to.exists()) {
            if (to.isSameFileAs(from)) return
            to
                .moveTo(
                    path
                        .resolve("old")
                        .createDirectories()
                        .resolve("${Util.getFilenameFormattedDateTime()} ${to.name}"),
                )
        }
        from.copyTo(to)
    }

    companion object {
        private const val LEGS = "_legs"
        private val ENDS = mapOf(LayerType.HUMANOID to "", LayerType.HUMANOID_LEGGINGS to LEGS)
        private const val WIDE = 64
        private const val WIDEST = 2048

        val OWN by lazy { TrimFolder(configDir.resolve("trims")) }

        private fun trimName(file: Path) = file.nameWithoutExtension.removeSuffix(LEGS)

        private fun fault(file: Path): String? {
            if (!file.extension.equals("png", ignoreCase = true)) return "${file.name} is no PNG"
            return try {
                val size = file.inputStream().use(PngInfo::fromStream)
                sizeFault(size.width, size.height)?.let { "${file.name} $it" }
            } catch (_: IOException) {
                "${file.name} cannot be read"
            }
        }

        /** Twice as wide as high. A sharper picture is fine, until it is too much for a graphics card. */
        fun sizeFault(width: Int, height: Int) =
            "is ${width}x$height, not 64x32".takeUnless {
                width % WIDE == 0 && width in WIDE..WIDEST && width == 2 * height
            }
    }
}
