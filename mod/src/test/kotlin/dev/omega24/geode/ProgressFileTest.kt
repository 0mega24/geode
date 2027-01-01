package dev.omega24.geode

import dev.omega24.geode.module.backup.ProgressFile
import org.junit.jupiter.api.TestFactory
import java.io.IOException
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.outputStream
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ProgressFileTest {
    private val data = createTempDirectory("geode")
    private val mango = data.resolve("stock/Mango-ab12cd34").createDirectories()

    private fun export(): Path {
        mango.resolve("souls.json").writeText("""{"hub":["1 2 3"]}""")
        mango.resolve("goals.json").writeText("""{"goals":[{"item":"Coins","amount":5}]}""")
        mango.resolve("coop.json").writeText("""{"names":["Somebody"]}""")
        mango.resolve("outfits.json").writeText("""{"1":{"from":"Somebody"}}""")
        mango.resolve("ender_1.nbt").writeText("Somebody")
        data.resolve("stock/profiles.json").writeText("""{"Mango-ab12cd34":{"account":"Somebody"}}""")
        data.resolve("waypoints.json").writeText("""{"groups":[]}""")
        data.resolve("kept.json").writeText("""{"token":"Somebody"}""")
        val to = data.resolve("out.zip")
        ProgressFile.write(to, ProgressFile.files(mapOf("Mango" to mango), data), "0.1")
        return to
    }

    @Test
    fun `a new PC has all of it, in the folder that the profile has there`() {
        val new = createTempDirectory("geode")
        val files = ProgressFile.read(export())
        assertFalse(files.values.any { "Somebody" in it }, "names and accounts stay at home")
        ProgressFile.put(files, new) { new.resolve("stock/$it") }
        val there =
            new.resolve("stock/Mango").listDirectoryEntries().associate {
                it.name to it.readText().filter { c -> c > ' ' }
            }
        assertEquals(
            mapOf("souls.json" to """{"hub":["123"]}""", "goals.json" to """{"goals":[{"item":"Coins","amount":5}]}"""),
            there,
        )
        assertEquals(listOf("stock", "waypoints.json"), new.listDirectoryEntries().map { it.name }.sorted())
    }

    private val about = "geode.json" to """{"version":1}"""

    /** What is in the zip, and what the player hears. */
    @TestFactory
    fun `a file that is not right is refused before anything is written`() = table(
        Case("a good one", listOf(about, "Mango/souls.json" to "{}"), null),
        Case("out of its folder", listOf(about, "../souls.json" to "{}"), "it has a file that is not from Geode"),
        Case("a deep folder", listOf(about, "Mango/../souls.json" to "{}"), "it has a file that is not from Geode"),
        Case("a file of its own", listOf(about, "Mango/coop.json" to "{}"), "it has a file that is not from Geode"),
        Case("broken", listOf(about, "Mango/souls.json" to "{ oops"), "a file in it is broken"),
        Case("newer", listOf("geode.json" to """{"version":2}"""), "it is from a newer Geode"),
        Case("another zip", listOf("Mango/souls.json" to "{}"), "it is no file of export"),
        Case("too large", listOf(about, "Mango/souls.json" to " ".repeat(20_000_001)), "it is too large"),
    ) { files ->
        val zip = createTempDirectory("geode").resolve("in.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            for ((name, text) in files) {
                out.putNextEntry(ZipEntry(name))
                out.write(text.toByteArray())
            }
        }
        refusal(zip)
    }

    @Test
    fun `no zip at all is refused too`() {
        val file = data.resolve("in.zip").apply { writeText("hello") }
        assertEquals("it is no file of export", refusal(file))
    }

    private fun refusal(file: Path): String? = try {
        ProgressFile.read(file)
        null
    } catch (e: IOException) {
        e.message
    }
}
