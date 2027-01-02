package dev.omega24.geode

import dev.omega24.geode.game.TrimFolder
import dev.omega24.geode.game.TrimFrames
import net.minecraft.client.resources.model.EquipmentClientInfo.LayerType
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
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

    private fun told(picture: Path, text: String) = picture.also { TrimFrames.besides(it).writeText(text) }

    @Test
    fun `one that moves brings its mcmeta, and says what it lacks`() {
        assertEquals("Waves.png needs a .mcmeta to move", folder.take(listOf(picture("Waves.png", 64, 128))).fault)
        val waves = told(picture("Waves.png", 64, 128), """{"animation": {}}""")
        // The desktop gives both files or only the picture.
        assertEquals("Waves", folder.take(listOf(TrimFrames.besides(waves), waves)).name)
        assertNull(folder.fault("Waves"))
        TrimFrames.besides(waves).deleteExisting()
        assertEquals("Waves", folder.take(listOf(picture("Waves.png"))).name)
        assertNull(folder.fault("Waves"), "the older mcmeta belongs to the older picture")
        assertEquals(
            2,
            folder.path
                .resolve("old")
                .listDirectoryEntries()
                .size,
        )
        assertEquals(
            "Odd.png is 64x50, not 64x32",
            folder.take(listOf(told(picture("Odd.png", 64, 50), """{"animation": {}}"""))).fault,
        )
        assertEquals("Bad.png.mcmeta cannot be read", folder.take(listOf(told(picture("Bad.png"), "{"))).fault)
        assertEquals(
            "Huge.png is 1024x512, which is too large",
            folder.take(listOf(picture("Huge.png", 1024, 512))).fault,
        )
    }

    @Test
    fun `each frame is seen for its time, in the order of the mcmeta`() {
        fun seen(
            text: String,
        ) = TrimFrames.of(told(picture("Waves.png", 64, 96), text), 64, 96).run { (0L..400L step 50).map(::at) }
        assertEquals(listOf(0, 1, 2, 0, 1, 2, 0, 1, 2), seen("""{"animation": {}}"""))
        val order = """{"animation": {"frametime": 2, "frames": [2, {"index": 0, "time": 1}, 7]}}"""
        assertEquals(listOf(2, 2, 0, 2, 2, 0, 2, 2, 0), seen(order), "there is no frame 7")
        assertEquals(List(9) { 0 }, seen("{}"), "without an animation it stands still")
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
