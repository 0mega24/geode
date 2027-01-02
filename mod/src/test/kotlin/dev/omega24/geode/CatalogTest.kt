package dev.omega24.geode

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.data.Amount
import dev.omega24.geode.data.Catalog
import dev.omega24.geode.data.Recipe.RecipeKind
import dev.omega24.geode.game.Rarity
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
    private fun catalog(change: (JsonObject) -> Unit = {}): Catalog {
        val zip = folder.resolve("neu.zip")
        val files = JsonParser.parseString(File("src/gametest/resources/neu.json").readText()).asJsonObject.also(change)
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
        assertEquals(RecipeKind.CRAFTING, sword.kind)
        assertEquals(Amount("ENCHANTED_EYE_OF_ENDER", 16), sword.inputs[1])
        assertEquals(null, sword.inputs[0])
        assertEquals("Requires: Ender Pearl VIII", sword.note)
        assertEquals(sword, catalog.usesOf("ENCHANTED_DIAMOND").first { it.outputs[0].id == "ASPECT_OF_THE_END" })

        val forge = catalog.recipesFor("BEJEWELED_HANDLE").single()
        assertEquals("30s  Requires: HotM 2", forge.note)
        val kat = catalog.recipesFor("BAL;4").single { it.kind == RecipeKind.KAT }
        assertEquals("7d  500,000 coins", kat.note)
        assertEquals(Amount(Catalog.COINS, 500_000), kat.inputs.last())
        // The shop is found from what it sells and from who sells it.
        assertEquals(3, catalog.usesOf("TOMIOKA_NPC").size)
        assertEquals("TOMIOKA_NPC", catalog.recipesFor("SHARPNESS;6").single().by)
        val drops = catalog.usesOf("ZEALOT_BRUISER_MONSTER").single { it.kind == RecipeKind.DROPS }
        assertEquals("§7Chance: §a5%", drops.outputs[1].note)
    }

    /** The experience is that of the pets of a player; the levels are those that SkyHanni's ladder gives. */
    @Test
    fun `a pet goes on past its highest level`() {
        val pets = catalog().pets!!

        fun level(type: String, rarity: Rarity, exp: Double) = pets.past(type, rarity, exp)?.level
        assertEquals(146, level("BAL", Rarity.LEGENDARY, 113_653_395.8))
        assertEquals(207, level("MITHRIL_GOLEM", Rarity.MYTHIC, 227_968_347.0))
        assertEquals(119, level("ARMADILLO", Rarity.LEGENDARY, 62_813_748.7))
        // Each rarity has steps of its own.
        assertEquals(102, level("TIGER", Rarity.EPIC, 22_592_423.5))
        assertEquals(228, level("SHEEP", Rarity.COMMON, 54_774_037.4))
        assertEquals(null, level("AMMONITE", Rarity.LEGENDARY, 16_351_945.8))
        assertEquals(null, level("DROPLET_WISP", Rarity.UNCOMMON, 0.0))
        // One that goes to 200, just below and at it.
        val dragon = 25_353_230.0 + 100 * 1_886_700
        assertEquals(null, level("GOLDEN_DRAGON", Rarity.LEGENDARY, dragon - 1))
        assertEquals(200, level("GOLDEN_DRAGON", Rarity.LEGENDARY, dragon))
        assertEquals(201, level("GOLDEN_DRAGON", Rarity.LEGENDARY, dragon + 1_886_700))
        val bal = pets.past("BAL", Rarity.LEGENDARY, 113_653_395.8)!!
        assertEquals(1_886_700, bal.step)
        assertEquals(113_653_395L - 25_353_230 - 46 * 1_886_700, bal.now)
    }

    @Test
    fun `knows what a gem gives and the colours of a dye`() {
        val catalog = catalog()
        val ruby = catalog.gems.getValue("RUBY")
        assertEquals("Health", ruby.stat)
        assertEquals(
            "5 7 10 14 18 22",
            ruby.gives
                .getValue("FLAWLESS")
                .values
                .joinToString(" "),
        )
        assertEquals(listOf(0x960018), catalog.dyes["DYE_CARMINE"])
        assertEquals(71, catalog.dyes["DYE_SPOOKY"]?.size)
    }

    @Test
    fun `knows what each star takes`() {
        val catalog = catalog()
        val stars = catalog.recipesFor("CRIMSON_CHESTPLATE").filter { it.kind == RecipeKind.STARS }
        assertEquals(10, stars.size)
        assertEquals(listOf(Amount("CRIMSON_CHESTPLATE"), Amount("ESSENCE_CRIMSON", 30)), stars[0].inputs)
        assertEquals("Star 1", stars[0].note)
        assertEquals(Amount("HEAVY_PEARL", 4), stars[9].inputs.last())
        assertEquals("Star 10  1,000,000 coins", stars[9].note)
        assertEquals(3, catalog.usesOf("HEAVY_PEARL").count { it.kind == RecipeKind.STARS })
    }

    @Test
    fun `a book is found by its enchantment`() {
        val catalog = catalog()
        assertEquals("§9Sharpness VI", catalog.items.getValue("SHARPNESS;6").name)
        assertEquals("SHARPNESS;7", catalog.idOf("Sharpness VII"))
        assertEquals(listOf("SHARPNESS;6", "SHARPNESS;7"), catalog.find("sharp", 9).map { it.id })
    }

    /** It comes from the net as it is today. */
    @Test
    fun `what is new in the data costs only itself`() {
        val whole = catalog()
        val catalog = catalog { all ->
            fun part(file: String, name: String) = all.getAsJsonObject("constants/$file.json").getAsJsonObject(name)
            part("gemstones", "gemstoneTypes").add("NEW", JsonObject())
            part("dyes", "static").addProperty("DYE_NEW", "rainbow")
            all.getAsJsonObject("constants/museum.json").addProperty("sets_to_items", 1)
            all.getAsJsonObject("constants/parents.json").addProperty("NEW", 1)
            all.getAsJsonObject("constants/essencecosts.json").addProperty("HEAVY_PEARL", 1)
            all.getAsJsonObject("constants/pets.json").addProperty("pet_levels", "many")
        }
        assertEquals(whole.items.keys, catalog.items.keys)
        assertEquals(whole.gems.keys, catalog.gems.keys)
        assertEquals(whole.dyes, catalog.dyes)
        assertEquals(10, catalog.recipesFor("CRIMSON_CHESTPLATE").count { it.kind == RecipeKind.STARS })
        assertEquals(emptySet(), catalog.museum)
        assertEquals(null, catalog.pets)
        assertEquals(
            50,
            catalog.levels
                .getValue("Catacombs")
                .at(569_809_640.0)
                .level,
        )
    }

    @Test
    fun `knows what an enchanted item is made of and what the museum takes`() {
        val catalog = catalog()
        assertEquals(Amount("DIAMOND", 160), catalog.raw("ENCHANTED_DIAMOND"))
        assertEquals(Amount("ENCHANTED_DIAMOND", 160), catalog.pressed("DIAMOND"))
        // A sword is made of two things, a block of nine.
        assertEquals(Amount("ASPECT_OF_THE_END"), catalog.raw("ASPECT_OF_THE_END"))
        assertEquals(Amount("DIAMOND_BLOCK"), catalog.raw("DIAMOND_BLOCK"))
        assertEquals(listOf("Enchanted Diamond", "Block of Diamond"), catalog.compacted("Diamond"))
        assertEquals(emptyList(), catalog.compacted("Aspect of the End"))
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
