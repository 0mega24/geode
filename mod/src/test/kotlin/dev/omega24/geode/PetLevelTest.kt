package dev.omega24.geode

import com.google.gson.JsonParser
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.Catalog
import dev.omega24.geode.data.PetLevels
import dev.omega24.geode.game.LevelWay
import dev.omega24.geode.game.PetInfo
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Item
import dev.omega24.geode.module.tooltips.Options
import dev.omega24.geode.module.tooltips.Writer
import net.minecraft.nbt.CompoundTag
import org.junit.jupiter.api.TestFactory
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class PetLevelTest {
    private val levels = JsonParser
        .parseString(File("src/gametest/resources/neu.json").readText())
        .asJsonObject
        .let { PetLevels(it.getAsJsonObject("constants/pets.json")) }

    private fun bal(exp: Double) = CompoundTag().apply {
        putString("id", "PET")
        putString("petInfo", """{"type":"BAL","exp":$exp,"tier":"EPIC"}""")
    }

    @TestFactory
    fun `each way to show a level`() = table(
        "134" gives "134",
        "100+34" gives "100+34",
        "100 (134)" gives "100 (134)",
        "100" gives "100",
    ) { LevelWay.write("100", 134, it) }

    @Test
    fun `a pet that is not past its highest level says what the game wrote`() {
        for (way in LevelWay.KIND.choices) {
            assertEquals("87", LevelWay.write("87", null, way))
            assertEquals("100", LevelWay.write("100", 100, way))
        }
    }

    @TestFactory
    fun `the colour of the name counts more than the hidden rarity`() = table(
        "§7[Lvl 100] §6Bal" gives Rarity.LEGENDARY,
        "Bal" gives Rarity.EPIC,
    ) { PetInfo(bal(0.0)).rarity(it) }

    @TestFactory
    fun `the tooltip shows the level in the way you chose`() = table(
        LevelWay.TRUE gives "[Lvl 147] Bal",
        LevelWay.REST gives "[Lvl 100+47] Bal",
        LevelWay.BOTH gives "[Lvl 100 (147)] Bal",
        LevelWay.WRITTEN gives "[Lvl 100] Bal",
    ) { way ->
        val catalog = Catalog(emptyMap(), emptyMap(), emptyList(), pets = levels)
        val item = Item(listOf("§7[Lvl 100] §6Bal", "§8Mining Pet", "", "§b§lMAX LEVEL"), bal(114_039_025.7))
        val options = Options().apply { petLevel = way }
        Writer(Enchants.load()) { catalog }
            .write(item, options)
            .short
            .first()
            .texts
            .first()
            .plain
    }

    @Test
    fun `the menu reads the same level`() =
        assertEquals(147, PetInfo(bal(114_039_025.7)).past(levels, Rarity.LEGENDARY)?.level)
}
