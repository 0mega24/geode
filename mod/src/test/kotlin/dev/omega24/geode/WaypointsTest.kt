package dev.omega24.geode

import dev.omega24.geode.game.Sign
import dev.omega24.geode.module.waypoints.Form
import dev.omega24.geode.module.waypoints.Formats
import dev.omega24.geode.module.waypoints.Group
import dev.omega24.geode.module.waypoints.Groups
import dev.omega24.geode.module.waypoints.Point
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import org.junit.jupiter.api.TestFactory
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals

/** People share these texts, and yours must never be lost by a bad one. */
class WaypointsTest {
    private val groups = listOf(
        Group("Mine", "Dwarven Mines", 0x8EF08E, true, true, listOf(Point("Ruby", BlockPos(-5, 100, 30)))),
        Group(
            "Two colours",
            "Hub",
            points = listOf(Point("a", BlockPos(1, 2, 3), 0xFF0000), Point("b", BlockPos(4, 5, 6), 0x0000FF)),
        ),
    )

    private fun pack(text: String) = Base64.getEncoder().encodeToString(text.toByteArray())

    @Test
    fun `what is exported comes back the same, and so does the file`() {
        assertEquals(groups, read(Form.SKYBLOCKER.write(groups), "The End").groups)
        assertEquals(groups, Groups.read(Groups.write(groups)))
    }

    private fun read(text: String, island: String) = Formats.read(text, Formats.Here(island, BlockPos(100, 70, -100)))

    /** What each mod keeps of a route: Firmament has no names and colours, and SkyHanni counts. */
    @TestFactory
    fun `what is written for another mod is read as its own`() = table(
        Case("Skyblocker", Form.SKYBLOCKER, "Skyblocker, $MINE"),
        Case("Skytils", Form.SKYTILS, "Skytils, ${MINE.replace(" ordered", "")}"),
        Case("SkyHanni", Form.SKYHANNI, "SkyHanni or Coleweight, ${MINE.replace("Ruby", "1")}"),
        Case("Firmament", Form.FIRMAMENT, "Firmament, Dwarven Mines ordered: 1 at -5, 100, 30"),
        Case("Odin", Form.ODIN, "Odin, ${MINE.replace(" ordered", "")}"),
    ) { form -> read(form.write(groups.take(1)), "Dwarven Mines").show() }

    /** The text, on the island where you are. Each has the form of a real one of that mod, with places of our own. */
    @TestFactory
    fun `texts of other mods are read`() = table(
        Case("Skytils", pack(SKYTILS) to "Hub", "Skytils, $CAT"),
        Case("Skytils with its name", "<Skytils-Waypoint-Data>(V1):" + pack(SKYTILS) to "Hub", "Skytils, $CAT"),
        Case("Skytils, second form", "<Skytils-Waypoint-Data>(V2):$SKYTILS_BROTLI" to "Hub", "Skytils, $CAT #FF0000"),
        Case(
            "Coleweight",
            """[{"x":64,"y":78,"z":28,"r":0,"g":1,"b":0,"options":{"name":"1"}},
            {"x":6,"y":7,"z":8,"r":0,"g":1,"b":0}]""" to "Crystal Hollows",
            "SkyHanni or Coleweight, Crystal Hollows ordered #00FF00: 1 at 64, 78, 28; 2 at 6, 7, 8",
        ),
        Case(
            "a route of Soopy with a gap",
            """[{"x":null,"y":null,"z":null,"options":{"name":"1"}},{"x":6,"y":7,"z":8,"options":{"name":"2"}}]""" to
                "Hub",
            "SkyHanni or Coleweight, Hub ordered: 2 at 6, 7, 8",
        ),
        Case(
            "Skyblocker, old form",
            "[Skyblocker::OrderedWaypoints::v1]" + pack(
                """{"flower":{"name":"flower","enabled":true,"waypoints":[
                {"pos":[46,169,44],"colorComponents":[]}]}}""",
            ) to "The Park",
            "Skyblocker, The Park ordered: 1 at 46, 169, 44",
        ),
    ) { (text, island) -> read(text, island).show() }

    @TestFactory
    fun `files and lists of other mods are read`() = table(
        Case(
            "Skyblocker, its file",
            """[{"name":"Route","island":"foraging_1","waypoints":[{"pos":[30,80,40],"name":{"text":"First"},
            "colorComponents":[1.0,0.5,0.0],"alpha":0.75,"shouldRender":true}],"ordered":true}]""" to "Hub",
            "Skyblocker, The Park ordered #FF8000: First at 30, 80, 40",
        ),
        Case(
            "Firmament",
            pack("""FIRM_WAYPOINTS/{"label":"Way","id":"way","waypoints":[{"x":1,"y":64,"z":2}],"isOrdered":true}""") to
                "Hub",
            "Firmament, Hub ordered: 1 at 1, 64, 2",
        ),
        Case(
            "Firmament, from where you stand",
            pack(
                """FIRM_WAYPOINTS/{"label":"Way","id":"way","isRelativeTo":"the chest",
                "waypoints":[{"x":1,"y":2,"z":3}],"isOrdered":false}""",
            ) to "Hub",
            "Firmament, Hub: 1 at 101, 72, -97",
        ),
        Case(
            "Odin",
            """[{"area":"ISLAND_DwarvenMines","blockPos":{"x":12.0,"y":140.0,"z":-48.0},
            "endPos":{"x":13.0,"y":141.0,"z":-47.0},"label":"§bStart","color":"#55FFFFFF","trigger":"VISUAL"},
            {"area":"F7_STORM","blockPos":{"x":70.0,"y":220.0,"z":30.0},"endPos":{"x":74.0,"y":224.0,"z":36.0},
            "label":"","color":"#FF5555FF","trigger":"PROXIMITY","radius":2.5,"enabled":false}]""" to "Hub",
            "Odin, Dwarven Mines #55FFFF: Start at 12, 140, -48 / F7_STORM #FF5555: 1 at 72, 220, 33",
        ),
        Case(
            "Soopy",
            SOOPY to "The End",
            "Soopy, Crystal Hollows #FE7E00: Vein at 46, 169, -44 / Hub #007EFE: b2 at -7, 70, 9",
        ),
        Case(
            "Skysoft",
            "SKYSOFT:" + pack(
                """{"formatVersion":1,"type":"waypoints","schemaVersion":2,"payload":"{\"version\":2,\"groups\":
                [{\"name\":\"Way\",\"island\":\"the_farming_islands\",\"route\":true,
                \"points\":[{\"name\":\"a\",\"x\":1,\"y\":2,\"z\":3,\"color\":255}]}]}"}""".replace("\n", ""),
            ) to "Hub",
            "Skysoft, The Farming Islands ordered #0000FF: a at 1, 2, 3",
        ),
        Case(
            "coordinates, a line for each",
            "x: 1, y: 70, z: -3 | Mines of Divan\nno place\nRuby 12 71 4\n(5, 72, 6)" to "Hub",
            "the coordinates, Hub: Mines of Divan at 1, 70, -3; Ruby at 12, 71, 4; 3 at 5, 72, 6",
        ),
    ) { (text, island) -> read(text, island).show() }

    @TestFactory
    fun `what a copy from a chat has around it does no harm`() = table(
        Case("in a fence, with colours", "§7```json\n$PLAIN\n```" to "Hub", "Skytils, $ONE"),
        Case("with a sentence around it", "[MVP+] try this: $PLAIN have fun" to "Hub", "Skytils, $ONE"),
        Case(
            "in lines",
            "Mine:\n<Skytils-Waypoint-Data>(V1):\n" + pack(SKYTILS).chunked(40).joinToString("\n") + "\n```" to "Hub",
            "Skytils, $CAT",
        ),
        Case(
            "an island that we do not know",
            SKYTILS.replace("mining_3", "atlantis") to "Hub",
            "Skytils, ${CAT.replace("Dwarven Mines", "atlantis")}",
        ),
        Case(
            "an island without a name",
            SKYTILS.replace("mining_3", "unknown") to "Hub",
            "Skytils, ${CAT.replace("Dwarven Mines", "Hub")}",
        ),
    ) { (text, island) -> read(text, island).show() }

    private fun Formats.Found.show() = "$form, " + groups.joinToString(" / ") { it.show() }

    private fun Group.show(): String {
        val hue = if (color == Group("", "").color) "" else " #%06X".format(color)
        return "$island${if (ordered) " ordered" else ""}$hue: " + points.joinToString("; ") { point ->
            "${point.name} at ${point.at.toShortString()}" + (point.color?.let { " #%06X".format(it) } ?: "")
        }
    }

    /** Places ten blocks apart, and where you are on that line. */
    @TestFactory
    fun `a route goes on, also when you jumped over a place`() = table(
        Case("nobody is there", 0 to 5.0, 0),
        Case("at the place", 0 to 0.0, 1),
        Case("already at the next", 0 to 10.0, 2),
        Case("two further is no jump", 0 to 20.0, 0),
        Case("from the last to the first", 3 to 0.0, 1),
    ) { (now, x) ->
        val points = List(4) { Point("$it", BlockPos(10 * it, 0, 0)) }
        Group("a", "Hub", points = points).turn(now, Vec3(x + 0.5, 0.5, 0.5), 3.0)
    }

    @TestFactory
    fun `other text is refused`() = each(
        listOf(
            "",
            "hello there",
            "I have 3 of 12",
            "[]",
            "{}",
            """[{"x":1}]""",
            pack("no json"),
            "[Skyblocker-Waypoint-Data-V1]xx",
            "<Skytils-Waypoint-Data>(V2):ocgHAOA4",
            "<Skytils-Waypoint-Data>(V2):$TOO_LARGE",
        ),
        { it.ifEmpty { "nothing" } },
    ) { bad -> runCatching { read(bad, "Hub") }.getOrNull()?.show() }

    @Test
    fun `the nearer text wins, and none lies under the HUD`() {
        fun sign(name: String, metres: Double, x: Int, y: Int = 500) = Sign(name, "$metres m", 0, metres, x, y).apply {
            nameWidth = 200
            distanceWidth = 60
        }
        val signs =
            mutableListOf(
                sign("far", 40.0, 600),
                sign("near", 10.0, 500),
                sign("hidden", 50.0, 100),
                sign("same", 60.0, 505),
            )
        Sign.arrange(signs, listOf(Sign.ScreenBounds(0, 300, 180, 600)))
        assertEquals(
            listOf("near ALL", "far NOTHING", "hidden NOTHING", "same NOTHING"),
            signs.map { "${it.name} ${it.shows}" },
        )
        val apart = mutableListOf(sign("far", 40.0, 680), sign("near", 10.0, 500))
        Sign.arrange(apart, emptyList())
        assertEquals(listOf("near ALL", "far DISTANCE"), apart.map { "${it.name} ${it.shows}" })
    }

    /** Three emissaries and a place of yours, from left to right. */
    @Test
    fun `only the nearest of many has a text when they have no room`() {
        fun shows(vararg x: Int): String {
            val signs = x.mapIndexedTo(ArrayList()) { i, at ->
                Sign("$i", "", 0, 10.0 * (i + 1), at, 500, isOneOfMany = i < 3).apply { nameWidth = 200 }
            }
            Sign.arrange(signs, emptyList())
            return signs.joinToString { "${it.shows}" }
        }
        assertEquals("ALL, ALL, ALL, ALL", shows(200, 500, 800, 1100))
        assertEquals("ALL, NOTHING, NOTHING, ALL", shows(200, 500, 550, 800))
        // Only yours has no room, so theirs stay.
        assertEquals("ALL, ALL, ALL, DISTANCE", shows(200, 500, 800, 920))
    }

    private companion object {
        const val SKYTILS = """{"categories":[{"name":"cat","island":"mining_3","waypoints":[
            {"name":"§aone","x":0.5,"y":1,"z":-0.5,"enabled":true,"color":-872382209},{"name":2,"x":1,"y":2,"z":3}]}]}"""
        const val PLAIN = """[{"x":1,"y":2,"z":3,"name":"a"}]"""
        const val ONE = "Hub: a at 1, 2, 3"
        const val MINE = "Dwarven Mines ordered #8EF08E: Ruby at -5, 100, 30"

        /** One place, and then four million spaces. */
        const val TOO_LARGE =
            "m10JPSiM1GLNGe4E4rZUz/rhb1kMCoJJk+gVi0VHJ6cHPRg+wKitoAgDS9hyG0NxHG1FUK/ziGCirTq7Ai8K7KvmLn" +
                "Gy55yj9aFVBBx31H/25wL0iAA="
        const val SKYTILS_BROTLI =
            "ocgHAOA4sGOZpY10cHqQg4Bukh//mA1MeE0rbLtUdKfForPu7ge1f9/hp0tbJYWJZWEEQeIBpje8yCWKMLI9uMHyoW" +
                "UwU8EJM/m0tq2t53L0V6O55Off79sMThoVBRet4KYMCWYgfMDAH5RZ6nzmnMkFq94KtKkx6RNj3E0wy+gWL/J5SmdJ" +
                "jD7RXn/1Bw=="
        const val SOOPY =
            "AQAAAAIAAmExQjgAAEMpAADCMAAAfz8AAA9DcnlzdGFsIEhvbGxvd3MAB8KnYVZlaW4AAmIywOAAAEKMAABBEAAAAD" +
                "9/AANIdWIAAA=="
        const val CAT = "Dwarven Mines: one at 0, 1, -1 #0080FF; 2 at 1, 2, 3"
    }
}
