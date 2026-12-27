package dev.omega24.geode

import com.google.gson.JsonParser
import dev.omega24.geode.data.Amount
import dev.omega24.geode.data.Catalog
import dev.omega24.geode.data.Recipe.Kind
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.outputStream
import kotlin.test.Test
import kotlin.test.assertEquals

class CatalogTest {
    @TempDir
    lateinit var folder: Path

    /** Real files of the data in the folders that GitHub makes, and one that is broken. */
    private fun catalog(): Catalog {
        val zip = folder.resolve("neu.zip")
        val files = JsonParser.parseString(File("src/gametest/resources/neu.json").readText()).asJsonObject
        ZipOutputStream(zip.outputStream()).use { out ->
            for ((name, json) in files.entrySet()) {
                out.putNextEntry(ZipEntry("repo-1a2b/$name"))
                out.write(json.toString().toByteArray())
            }
            out.putNextEntry(ZipEntry("repo-1a2b/items/BROKEN.json"))
            out.write("[]".toByteArray())
        }
        return Catalog.read(zip)
    }

    @Test
    fun `finds recipes and uses in the item data`() {
        val catalog = catalog()
        val sword = catalog.recipesFor("ASPECT_OF_THE_END").single()
        assertEquals(Kind.CRAFTING, sword.kind)
        assertEquals(Amount("ENCHANTED_EYE_OF_ENDER", 16), sword.inputs[1])
        assertEquals(null, sword.inputs[0])
        assertEquals("Requires: Ender Pearl VIII", sword.note)
        assertEquals(sword, catalog.usesOf("ENCHANTED_DIAMOND").first { it.outputs[0].id == "ASPECT_OF_THE_END" })

        val forge = catalog.recipesFor("BEJEWELED_HANDLE").single()
        assertEquals("30s  Requires: HotM 2", forge.note)
        val kat = catalog.recipesFor("BAL;4").single { it.kind == Kind.KAT }
        assertEquals("7d  500,000 coins", kat.note)
        assertEquals(Amount(Catalog.COINS, 500_000), kat.inputs.last())
        // The shop is found from what it sells and from who sells it.
        assertEquals(3, catalog.usesOf("TOMIOKA_NPC").size)
        assertEquals("TOMIOKA_NPC", catalog.recipesFor("SHARPNESS;6").single().by)
        val drops = catalog.usesOf("ZEALOT_BRUISER_MONSTER").single { it.kind == Kind.DROPS }
        assertEquals("§7Chance: §a5%", drops.outputs[1].note)
    }

    @Test
    fun `knows what an enchanted item is made of and what the museum takes`() {
        val catalog = catalog()
        assertEquals(Amount("DIAMOND", 160), catalog.raw("ENCHANTED_DIAMOND"))
        assertEquals(Amount("ENCHANTED_DIAMOND", 160), catalog.pressed("DIAMOND"))
        // A sword is made of two things, a block of nine.
        assertEquals(Amount("ASPECT_OF_THE_END"), catalog.raw("ASPECT_OF_THE_END"))
        assertEquals(Amount("DIAMOND_BLOCK"), catalog.raw("DIAMOND_BLOCK"))
        assertEquals(setOf("ASPECT_OF_THE_END", "ANGLER_BELT", "ANGLER_BOOTS"), catalog.museum)
    }

    @Test
    fun `writes the best numbers in the text of a pet`() {
        val pet = catalog().items.getValue("BAL;4")
        assertEquals("§7[Lvl 100] §6Bal", pet.name)
        assertEquals(emptyList(), pet.lore.filter { '{' in it })
    }

    @Test
    fun `reads amounts and times`() {
        assertEquals(Amount("INK_SACK-3", 1), Catalog.amount("INK_SACK-3"))
        assertEquals(Amount("FROG;0", 20), Catalog.amount("FROG;0:20.0"))
        assertEquals(null, Catalog.amount(""))
        assertEquals("1d 6h", Catalog.time(108_000))
    }
}
