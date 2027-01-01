package dev.omega24.geode

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Settings
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Location
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Layout
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.TestFactory
import java.nio.file.Files
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

/** Who says how a part looks: the last of shipped, theme, everywhere, its kind, the part, and the part on an island. */
class LookOrderTest {
    private class Lines(override val hasCard: Boolean = true) : HudPart("lines", Zone.LEFT, 0) {
        override val kind get() = PartKind.LIST
        override val width get() = 0
        override val height get() = 0

        override fun Canvas.draw() = Unit
    }

    private val folder = Files.createTempDirectory("geode")
    private val scope = Scope("test")

    @AfterEach
    fun back() {
        scope.stop()
        folder.resolve("theme.json").writeText("{}")
        Theme.load(folder.resolve("theme.json"))
        Theme.use(Theme.DARK)
    }

    private fun settings(text: String) = Settings(folder.resolve("settings.json").apply { writeText(text) })

    private fun layout(settings: Settings, part: HudPart = Lines()): Layout {
        Style.start(Scope("theme").also { scope.onStop(it::stop) }, settings)
        return Layout(settings, Scope("lines").also { scope.onStop(it::stop) }, part)
    }

    private fun theme(corners: Int?) {
        folder.resolve("theme.json").writeText("{}")
        Theme.load(folder.resolve("theme.json"))
        val file = folder.resolve("themes").createDirectories().resolve("test.json")
        file.writeText(if (corners == null) "{}" else """{"look": {"corners": $corners}}""")
        Theme.use("test")
    }

    private data class Told(val theme: Int?, val settings: String, val island: String = "")

    /** Only the sidebar and the tab list of a server say where you are. */
    private fun stand(island: String) =
        Boards::class.java
            .getDeclaredField("place")
            .apply { isAccessible = true }
            .set(Boards, Location(island = island))

    @AfterEach
    fun leave() = stand("")

    @TestFactory
    fun `the last one that says something wins`() = table(
        Case("nobody", Told(null, "{}"), 3),
        Case("the theme", Told(2, "{}"), 2),
        Case("everywhere", Told(2, """{"theme.corners": 1}"""), 1),
        Case("its kind", Told(2, """{"theme.corners": 1, "theme.listCorners": 0}"""), 0),
        Case("another kind", Told(2, """{"theme.valueCorners": 0}"""), 2),
        Case("the part", Told(2, """{"theme.corners": 1, "theme.listCorners": 0, "lines.corners": 2}"""), 2),
        Case("the part, as Geode comes", Told(2, """{"theme.corners": 1, "lines.corners": 3}"""), 3),
        Case("what nobody can read", Told(2, """{"lines.corners": "round"}"""), 2),
        Case("the part here", Told(2, """{"lines.corners": 0, "lines.corners@The_Park": 1}""", "The Park"), 1),
        Case("the part on another island", Told(2, """{"lines.corners": 0, "lines.corners@Hub": 1}""", "The Park"), 0),
        Case("an island where you are not", Told(null, """{"lines.corners@Hub": 1}"""), 3),
    ) { (theme, settings, island) ->
        stand(island)
        theme(theme)
        layout(settings(settings)).look.corners
    }

    @TestFactory
    fun `a part without a ground gets one only when you say so`() = table(
        Case("as Geode comes", "{}", false),
        Case("everywhere", """{"theme.card": true}""", true),
        Case("the part", """{"lines.card": true}""", true),
        Case("everywhere, but not the part", """{"theme.card": true, "lines.card": false}""", false),
    ) { text ->
        theme(null)
        layout(settings(text), Lines(hasCard = false)).look.hasCard
    }

    @TestFactory
    fun `a part has a color and a width of its own, and the rest stays as the theme`() = table(
        Case("as Geode comes", "{}", listOf("B0121216", "FFFFFFFF", "1.0", "1.0")),
        Case("a hex", """{"lines.ground": "#ff8800"}""", listOf("B0FF8800", "FFFFFFFF", "1.0", "1.0")),
        Case("letters by name", """{"lines.ink": "pink"}""", listOf("B0121216", "FFFF8CF5", "1.0", "1.0")),
        Case("its kind", """{"theme.listGround": "#102030"}""", listOf("B0102030", "FFFFFFFF", "1.0", "1.0")),
        Case(
            "the theme again",
            """{"theme.listGround": "#102030", "lines.ground": "theme"}""",
            listOf("B0121216", "FFFFFFFF", "1.0", "1.0"),
        ),
        Case("no color", """{"lines.ground": "#12"}""", listOf("B0121216", "FFFFFFFF", "1.0", "1.0")),
        Case(
            "wider and lower",
            """{"lines.wide": 150, "lines.tall": 80}""",
            listOf("B0121216", "FFFFFFFF", "1.5", "0.8"),
        ),
    ) { text ->
        theme(null)
        val part = object : HudPart("lines", Zone.LEFT, 0) {
            override val kind get() = PartKind.LIST
            override val width get() = 0
            override val height get() = 0
            override val comes get() = TEXT + (Style.WIDE to "100") + (Style.TALL to "100")

            override fun Canvas.draw() = Unit
        }
        val look = layout(settings(text), part).look
        listOf("%08X".format(look.ground), "%08X".format(look.ink), "${look.wide}", "${look.tall}")
    }

    /** The words that stood in the file before there was a style are read as they were, and only a change is written. */
    @Test
    fun `a part keeps only what is different, and gives it back`() {
        theme(null)
        val settings = settings("""{"lines.card": false, "lines.size": "small"}""")
        val layout = layout(settings)
        assertEquals("small" to false, layout.look.size to layout.look.hasCard)
        layout.size.set("large")
        assertEquals("large", layout.look.size)
        layout.all.forEach { it.set("reset") }
        assertEquals("normal" to true, layout.look.size to layout.look.hasCard)
        assertEquals("{}\n", folder.resolve("settings.json").readText())
    }

    @TestFactory
    fun `a clock and a number stand as you like them`() = table(
        Case("evening in short", """{"lines.hours": "12 h"}""" to "19:40", "7:40pm"),
        Case("midnight in short", """{"lines.hours": "12 h"}""" to "00:05", "12:05am"),
        Case("noon in short", """{"lines.hours": "12 h"}""" to "12:00", "12:00pm"),
        Case("evening of Hypixel", "{}" to "7:40pm", "19:40"),
        Case("midnight of Hypixel", "{}" to "12:05am", "00:05"),
        Case("no time", "{}" to "soon", "soon"),
        Case("full", "{}" to "§6123,456,789.5", "§6123,456,789.5"),
        Case("short", """{"lines.numbers": "short"}""" to "§6123,456,789.5", "§6123M"),
        Case("short and small", """{"lines.numbers": "short"}""" to "1,234", "1.2k"),
    ) { (text, said) ->
        theme(null)
        val part = object : HudPart("lines", Zone.LEFT, 0) {
            override val kind get() = PartKind.LIST
            override val width get() = 0
            override val height get() = 0
            override val comes get() = TEXT + (Style.NUMBERS to "full") + (Style.CLOCK to "24 h")

            override fun Canvas.draw() = Unit
        }
        val look = layout(settings(text), part).look
        look.numbers(look.clock(said))
    }
}
