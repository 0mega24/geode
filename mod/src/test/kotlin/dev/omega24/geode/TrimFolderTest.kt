package dev.omega24.geode

import dev.omega24.geode.game.TrimFolder
import net.minecraft.client.resources.model.EquipmentClientInfo.LayerType
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.io.path.createDirectories
import kotlin.io.path.fileSize
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TrimFolderTest {
    @TempDir
    lateinit var root: Path

    private val folder by lazy { TrimFolder(root.resolve("trims")) }

    private fun picture(name: String, wide: Int = 64, high: Int = 32): Path {
        val file = root.resolve("from").createDirectories().resolve(name)
        ImageIO.write(BufferedImage(wide, high, BufferedImage.TYPE_INT_ARGB), "png", file.toFile())
        return file
    }

    @Test
    fun `both files of a trim are one name in the list`() {
        val taken =
            folder.take(listOf(picture("My Fire_legs.png"), picture("My Fire.png"), picture("Ice.PNG", 128, 64)))
        assertEquals("My Fire", taken.name)
        assertEquals(listOf("Ice", "My Fire"), folder.names())
        assertEquals("My Fire_legs.png", folder.file("My Fire", LayerType.HUMANOID_LEGGINGS)?.name)
        assertNull(folder.file("Ice", LayerType.HUMANOID_LEGGINGS))
        assertNull(folder.fault("Ice"))
        assertEquals("Water is gone", folder.fault("Water"))
    }

    @Test
    fun `a wrong file says what is wrong, and nothing is copied`() {
        val text = root.resolve("notes.txt").apply { writeText("no picture") }
        val broken = root.resolve("broken.png").apply { writeText("no picture") }
        assertEquals(
            "Skin.png is 64x64, not 64x32",
            folder.take(listOf(picture("Ok.png"), picture("Skin.png", 64, 64))).fault,
        )
        assertEquals("notes.txt is no PNG", folder.take(listOf(text)).fault)
        assertEquals("broken.png cannot be read", folder.take(listOf(broken)).fault)
        assertEquals(emptyList(), folder.names())
    }

    @Test
    fun `an older file with the same name is kept`() {
        folder.take(listOf(picture("Fire.png")))
        val size = folder.file("Fire", LayerType.HUMANOID)!!.fileSize()
        folder.take(listOf(picture("Fire.png", 256, 128)))
        folder.take(listOf(folder.file("Fire", LayerType.HUMANOID)!!))
        assertEquals(
            listOf(size),
            folder.path
                .resolve("old")
                .listDirectoryEntries()
                .map { it.fileSize() },
        )
        assertEquals(listOf("Fire"), folder.names())
    }
}
