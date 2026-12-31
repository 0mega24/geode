package dev.omega24.geode

import com.google.gson.JsonParser
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.module.tooltips.Design
import dev.omega24.geode.module.tooltips.Installed
import dev.omega24.geode.module.tooltips.OldSettings
import dev.omega24.geode.module.tooltips.Options
import dev.omega24.geode.module.tooltips.Signs
import dev.omega24.geode.module.tooltips.Size
import net.minecraft.nbt.TagParser
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class TooltipLookTest {
    /** Null when there is nothing to do. */
    private fun carry(json: String) = OldSettings.carry(JsonParser.parseString(json).asJsonObject)?.toString()

    @TestFactory
    fun `what was set before the designs stays set`() = table(
        """{"bars.x":1,"tooltips.size":85}""" gives """{"bars.x":1,"tooltips.size":"85%"}""",
        """{"tooltips.scroll":false}""" gives """{"tooltips.scroll":"off"}""",
        """{"tooltips.rarity":"bar","tooltips.line":"bar"}""" gives
            """{"tooltips.line":"bar","tooltips.rarity":"border"}""",
        """{"tooltips.layout":"game"}""" gives """{"tooltips.layout":"list"}""",
        """{"menu.shift":false,"menu.where":false}""" gives """{"tooltips.wornSet":false,"tooltips.where":false}""",
        """{"tooltips.size":"85%","tooltips.scroll":"off","tooltips.layout":"list"}""" gives null,
        "{}" gives null,
        rule = ::carry,
    )

    /** The others come along, and all of them fit what there is today. */
    @TestFactory
    fun `what does not fit costs only itself`() =
        each(listOf("{}", "[70]", "null", "\"abc\""), { "only $it" }) { broken ->
            carry("""{"tooltips.size":$broken}""")
        } + each(listOf("{}", "[70]", "null")) { broken ->
            carry("""{"tooltips.size":$broken,"tooltips.scroll":false,"menu.where":$broken}""")
                .takeIf { it != """{"tooltips.size":$broken,"tooltips.scroll":"off"}""" }
        } + each(listOf("\"abc\"", "72", "5"), { "size $it" }) { broken ->
            carry("""{"tooltips.size":$broken,"menu.shift":false}""")
                .takeIf { it != """{"tooltips.size":$broken,"tooltips.wornSet":false}""" }
        } + each(listOf("\"abc\"", "72", "5"), { "switch $it" }) { broken ->
            carry("""{"menu.shift":$broken,"menu.where":false}""").takeIf { it != """{"tooltips.where":false}""" }
        }

    private val waited = "brackets, enchants, click, tier, help, limit, reforge, soulbound, rarity, date"
    private val always = listOf("click", "tier", "help", "limit", "reforge", "soulbound", "date")
        .associateWith { "always" }
    private val long = always + mapOf("calm" to "false", "enchantTexts" to "true", "layout" to "list")

    private fun read(json: String) = JsonParser
        .parseString(carry(json))
        .asJsonObject
        .entrySet()
        .associate { it.key.removePrefix("tooltips.") to it.value.asString }

    @TestFactory
    fun `what waited for Alt has a setting for each section`() = table(
        Case("all of it", """{"tooltips.hidden":"$waited"}""", emptyMap()),
        Case("nothing of it", """{"tooltips.hidden":""}""", long),
        Case("the switch for that and the parts", """{"tooltips.compact":false}""", long + ("partTexts" to "true")),
        Case(
            "all but the limit",
            """{"tooltips.hidden":"${waited.replace("limit, ", "")}"}""",
            mapOf("limit" to "always"),
        ),
        Case(
            "all but the enchants",
            """{"tooltips.hidden":"${waited.replace("enchants, ", "")}"}""",
            mapOf("enchantTexts" to "true"),
        ),
        Case(
            "who turned the date off does not get it back",
            """{"tooltips.hidden":"","tooltips.date":false}""",
            long + ("date" to "never"),
        ),
        Case("the date on", """{"tooltips.date":true}""", emptyMap()),
        Case(
            "items became two switches",
            """{"tooltips.items":false}""",
            mapOf("altItems" to "false", "partItems" to "false"),
        ),
        Case(
            "missing became two switches",
            """{"tooltips.missing":false}""",
            mapOf("missingEnchants" to "false", "missingBoosters" to "false"),
        ),
        rule = ::read,
    )

    @TestFactory
    fun `the second start finds nothing to do`() =
        each(listOf("hidden\":\"", "compact\":\"false", "date\":\"false", "items\":\"false")) { old ->
            carry(carry("""{"tooltips.$old"}""")!!)
        }

    @TestFactory
    fun `each design says all, and no two are alike`() = each(Design.ALL.entries, { it.key }) { (name, design) ->
        fun looks(one: Design) = listOf(one.stats, one.rarity, one.scroll)
        val twin = (Design.ALL - name).entries.find { looks(it.value) == looks(design) }?.key
        twin ?: "${design.sizes}".takeIf { design.sizes.keys != Size.entries.toSet() }
    }

    @Test
    fun `at the start it is our design, and no card names keys`() {
        assertEquals("geode", Options().design)
        assertFalse(Options().hasHint)
    }

    /** Of a box of 11: with an odd size the same is left on both sides, in whole pixels at each scale. */
    @TestFactory
    fun `the sign of a gem stands in the middle of its box`() = each(
        "⚔✦❂☠☤✎❤\uE003\uE007\uE008\uE00C\uE00D\uE010\uE015\uE01C\uE027\uE051\uE053\uE054".toList(),
        { "%04X".format(it.code) },
    ) { sign ->
        val icon = Signs.slot(sign) ?: return@each "it has none"
        "${icon.width} x ${icon.height}".takeIf { icon.width % 2 == 0 || icon.height % 2 == 0 }
    }

    private fun installed(data: String) = Installed(TagParser.parseCompoundFully(data))

    private val drill = installed(
        """{drill_part_engine:"titanium_drill_engine",gems:{AMBER_0:{quality:"FLAWLESS"},JADE_0:"FINE",""" +
            """MINING_0:"FLAWLESS",MINING_0_gem:"TOPAZ"}}""",
    )
    private val pet = installed("""{petInfo:'{"tier":"MYTHIC","heldItem":"BEJEWELED_COLLAR"}'}""")

    @TestFactory
    fun `the gems of the drill`() = table(
        Case("one with its quality in a list", 0, "FLAWLESS_AMBER_GEM"),
        Case("one with its quality alone", 1, "FINE_JADE_GEM"),
        Case("one in a slot for several kinds", 2, "FLAWLESS_TOPAZ_GEM"),
        Case("an empty slot", 3, null),
        rule = { at -> drill.gems(listOf("§5[§6\uE015§5]", "§9[§a\uE053§9]", "§5[§e✦§5]", "§8[§8\uE053§8]"))[at] },
    )

    @TestFactory
    fun `the parts of the drill and what a pet holds`() = table(
        Case("engine", drill to "Engine", "TITANIUM_DRILL_ENGINE"),
        Case("no tank", drill to "Tank", null),
        Case("a drill holds nothing", drill to "Held", null),
        Case("a pet", pet to "Held", "BEJEWELED_COLLAR"),
        rule = { (item, part) -> item.part(part) },
    )

    @Test
    fun `the data says the tier of a pet`() = assertEquals(Rarity.MYTHIC, pet.tier)
}
