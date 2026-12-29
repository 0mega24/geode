package dev.omega24.geode

import com.google.gson.JsonParser
import dev.omega24.geode.module.tooltips.Installed
import dev.omega24.geode.module.tooltips.Look
import dev.omega24.geode.module.tooltips.Size
import net.minecraft.nbt.CompoundTag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TooltipLookTest {
    private fun carry(json: String) = Look.carry(JsonParser.parseString(json).asJsonObject)?.toString()

    @Test
    fun `what was set before the designs stays set`() {
        assertEquals("""{"bars.x":1,"tooltips.size":"85%"}""", carry("""{"bars.x":1,"tooltips.size":85}"""))
        assertEquals("""{"tooltips.hidden":""}""", carry("""{"tooltips.compact":false}"""))
        assertEquals("""{"tooltips.scroll":"off"}""", carry("""{"tooltips.scroll":false}"""))
        assertEquals("""{"tooltips.layout":"list"}""", carry("""{"tooltips.layout":"game"}"""))
        // The second start finds nothing to do.
        for (done in listOf("""{"tooltips.size":"85%","tooltips.scroll":"off","tooltips.layout":"list"}""", "{}")) {
            assertNull(carry(done), done)
        }
    }

    @Test
    fun `each design says all, and no two are alike in one part`() {
        val all = Look.DESIGNS.values
        assertEquals(all.size, all.map { it.stats }.distinct().size)
        assertEquals(all.size, all.map { it.rarity }.distinct().size)
        assertEquals(all.size, all.map { it.scroll }.distinct().size)
        for (look in all) assertEquals(Size.entries.toSet(), look.sizes.keys)
    }

    @Test
    fun `the gems and parts of the drill`() {
        val data = CompoundTag().apply {
            putString("drill_part_engine", "titanium_drill_engine")
            put(
                "gems",
                CompoundTag().apply {
                    put("AMBER_0", CompoundTag().apply { putString("quality", "FLAWLESS") })
                    putString("JADE_0", "FINE")
                    putString("MINING_0", "FLAWLESS")
                    putString("MINING_0_gem", "TOPAZ")
                },
            )
        }
        val installed = Installed(data)
        assertEquals(
            listOf("FLAWLESS_AMBER_GEM", "FINE_JADE_GEM", "FLAWLESS_TOPAZ_GEM", null),
            installed.gems(listOf("§5[§6\uE015§5]", "§9[§a\uE053§9]", "§5[§e✦§5]", "§8[§8\uE053§8]")),
        )
        assertEquals("TITANIUM_DRILL_ENGINE", installed.part("Engine"))
        assertNull(installed.part("Tank"))
        assertNull(installed.part("Held"))
    }
}
