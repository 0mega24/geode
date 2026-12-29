package dev.omega24.geode

import com.google.gson.JsonParser
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.module.tooltips.Installed
import dev.omega24.geode.module.tooltips.Look
import dev.omega24.geode.module.tooltips.Signs
import dev.omega24.geode.module.tooltips.Size
import net.minecraft.nbt.CompoundTag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TooltipLookTest {
    private fun carry(json: String) = Look.carry(JsonParser.parseString(json).asJsonObject)?.toString()

    @Test
    fun `what was set before the designs stays set`() {
        assertEquals("""{"bars.x":1,"tooltips.size":"85%"}""", carry("""{"bars.x":1,"tooltips.size":85}"""))
        assertEquals("""{"tooltips.scroll":"off"}""", carry("""{"tooltips.scroll":false}"""))
        assertEquals("""{"tooltips.layout":"list"}""", carry("""{"tooltips.layout":"game"}"""))
        assertEquals(
            """{"tooltips.wornSet":false,"tooltips.where":false}""",
            carry("""{"menu.shift":false,"menu.where":false}"""),
        )
        // What is no value costs only itself.
        for (broken in listOf("{}", "[70]", "null")) {
            assertNull(carry("""{"tooltips.size":$broken}"""), broken)
            assertEquals(
                """{"tooltips.size":$broken,"tooltips.scroll":"off"}""",
                carry("""{"tooltips.size":$broken,"tooltips.scroll":false,"menu.where":$broken}"""),
            )
        }
        // The same for one that does not fit: the others come along, and all of them fit what there is today.
        assertNull(carry("""{"tooltips.size":"abc"}"""))
        for (broken in listOf("\"abc\"", "72", "5")) {
            assertEquals(
                """{"tooltips.size":$broken,"tooltips.wornSet":false}""",
                carry("""{"tooltips.size":$broken,"menu.shift":false}"""),
            )
            assertEquals("""{"tooltips.where":false}""", carry("""{"menu.shift":$broken,"menu.where":false}"""))
        }
        // The second start finds nothing to do.
        for (done in listOf("""{"tooltips.size":"85%","tooltips.scroll":"off","tooltips.layout":"list"}""", "{}")) {
            assertNull(carry(done), done)
        }
    }

    @Test
    fun `what waited for Alt has a setting for each section`() {
        fun read(json: String) = carry(json)?.let { new ->
            JsonParser
                .parseString(new)
                .asJsonObject
                .entrySet()
                .associate { it.key.removePrefix("tooltips.") to it.value.asString }
        }
        val all = "brackets, enchants, click, tier, help, limit, reforge, soulbound, rarity, date"
        val always = listOf("click", "tier", "help", "limit", "reforge", "soulbound", "date").associateWith { "always" }
        val long = always + mapOf("calm" to "false", "enchantTexts" to "true", "layout" to "list")
        assertEquals(emptyMap(), read("""{"tooltips.hidden":"$all"}"""))
        assertEquals(long, read("""{"tooltips.hidden":""}"""))
        // That one was for the installed parts too.
        assertEquals(long + ("partTexts" to "true"), read("""{"tooltips.compact":false}"""))
        assertEquals(mapOf("limit" to "always"), read("""{"tooltips.hidden":"${all.replace("limit, ", "")}"}"""))
        assertEquals(
            mapOf("enchantTexts" to "true"),
            read("""{"tooltips.hidden":"${all.replace("enchants, ", "")}"}"""),
        )
        // Whoever turned the date off does not get it back.
        assertEquals("never", read("""{"tooltips.hidden":"","tooltips.date":false}""")!!["date"])
        assertEquals(emptyMap(), read("""{"tooltips.date":true}"""))
        assertEquals(
            mapOf("altItems" to "false", "partItems" to "false"),
            read("""{"tooltips.items":false}"""),
        )
        assertEquals(
            mapOf("missingEnchants" to "false", "missingBoosters" to "false"),
            read("""{"tooltips.missing":false}"""),
        )
        // Nothing of it is there at the second start.
        for (old in listOf("hidden\":\"", "compact\":\"false", "date\":\"false", "items\":\"false")) {
            assertNull(carry(carry("""{"tooltips.$old"}""")!!), old)
        }
    }

    @Test
    fun `each design says all, and no two are alike`() {
        val all = Look.DESIGNS.values
        assertEquals("geode", Look.DESIGNS.keys.first())
        assertEquals(all.size, all.map { listOf(it.stats, it.rarity, it.scroll) }.distinct().size)
        for (look in all) assertEquals(Size.entries.toSet(), look.sizes.keys)
    }

    @Test
    fun `the sign of a gem stands in the middle of its box`() {
        for (sign in "⚔✦❂☠☤✎❤\uE003\uE007\uE008\uE00C\uE00D\uE010\uE015\uE01C\uE027\uE051\uE053\uE054") {
            val icon = Signs.slot(sign)!!
            // Of a box of 11: with an odd size the same is left on both sides, in whole pixels at each scale.
            for (size in listOf(icon.width, icon.height)) assertEquals(1, size % 2, "$sign")
        }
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
        val pet =
            Installed(
                CompoundTag().apply { putString("petInfo", """{"tier":"MYTHIC","heldItem":"BEJEWELED_COLLAR"}""") },
            )
        assertEquals(Rarity.MYTHIC, pet.tier)
        assertEquals("BEJEWELED_COLLAR", pet.part("Held"))
    }
}
