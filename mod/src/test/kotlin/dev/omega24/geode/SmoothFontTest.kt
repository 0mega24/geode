package dev.omega24.geode

import dev.omega24.geode.module.font.Smooth
import dev.omega24.geode.module.font.wasOff
import net.minecraft.client.StringSplitter
import java.nio.ByteBuffer
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import javax.imageio.ImageIO
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class SmoothFontTest {
    /** The hash is of the picture that the build made until 0.1.0; the picture itself may not be in this repo. */
    @Test
    fun `the letters are those that the build drew`() {
        val plain = ImageIO.read(StringSplitter::class.java.getResource("/assets/minecraft/textures/font/ascii.png"))
        val pixels = plain.getRGB(0, 0, plain.width, plain.height, null, 0, plain.width)
        val drawn = Smooth.draw(pixels, plain.width, plain.height)
        val bytes = ByteBuffer.allocate(drawn.size * 4).also { it.asIntBuffer().put(drawn) }.array()
        assertEquals(768 * 768, drawn.size)
        assertEquals(
            "d82261b9cf735d3d6fa65be529b29462ab1cc99aa5bcfbbb2fc20f997e9b8955",
            HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),
        )
    }

    @Test
    fun `a picture of another size is refused`() {
        assertFails { Smooth.draw(IntArray(64 * 64), 64, 64) }
    }

    private fun game(options: String?, known: String?): Path = createTempDirectory("geode-font").also { folder ->
        options?.let { folder.resolve("options.txt").writeText("version:5000\n$it\nlang:en_us\n") }
        known?.let {
            folder
                .resolve("data")
                .createDirectories()
                .resolve("fabric_default_resource_packs.json")
                .writeText(it)
        }
    }

    @Test
    fun `whoever switched the old pack off keeps the font off`() {
        val known = """{"values":["geode:smooth-font","serilum"]}"""
        assertEquals(true, wasOff(game("resourcePacks:[]", known)))
        assertEquals(true, wasOff(game("""resourcePacks:["file/other.zip"]""", known)))
        assertEquals(false, wasOff(game("""resourcePacks:["file/other.zip","geode:smooth-font"]""", known)))
    }

    @Test
    fun `whoever never had the old pack gets the font`() {
        assertEquals(false, wasOff(game(null, null)))
        assertEquals(false, wasOff(game("resourcePacks:[]", null)))
        assertEquals(false, wasOff(game("resourcePacks:[]", """{"values":["serilum"]}""")))
        assertEquals(false, wasOff(game(null, """{"values":["geode:smooth-font"]}""")))
        assertEquals(false, wasOff(game("resourcePacks:[]", "broken")))
    }
}
