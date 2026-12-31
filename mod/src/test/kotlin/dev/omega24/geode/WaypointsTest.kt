package dev.omega24.geode

import dev.omega24.geode.game.Sign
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
        assertEquals(groups, Formats.read(Formats.write(groups), "The End"))
        assertEquals(groups, Groups.read(Groups.write(groups)))
    }

    /** The text, on the island where you are. */
    @TestFactory
    fun `texts of other mods are read`() = table(
        Case("Skytils", pack(SKYTILS) to "Hub", CAT),
        Case("Skytils with its name", "<Skytils-Waypoint-Data>(V1):" + pack(SKYTILS) to "Hub", CAT),
        Case(
            "Coleweight",
            """[{"x":64,"y":78,"z":28,"r":0,"g":1,"b":0,"options":{"name":"1"}},
            {"x":6,"y":7,"z":8,"r":0,"g":1,"b":0}]""" to "Crystal Hollows",
            "Crystal Hollows ordered #00FF00: 1 at 64, 78, 28; 2 at 6, 7, 8",
        ),
        Case(
            "Skyblocker",
            "[Skyblocker::OrderedWaypoints::v1]" + pack(
                """{"flower":{"name":"flower","enabled":true,"waypoints":[
                {"pos":[46,169,44],"colorComponents":[]}]}}""",
            ) to "The Park",
            "The Park ordered: 1 at 46, 169, 44",
        ),
        Case("in a fence, with colours", "§7```json\n$PLAIN\n```" to "Hub", ONE),
        Case("with a sentence around it", "[MVP+] try this: $PLAIN have fun" to "Hub", ONE),
        Case(
            "in lines",
            "Mine:\n<Skytils-Waypoint-Data>(V1):\n" + pack(SKYTILS).chunked(40).joinToString("\n") + "\n```" to "Hub",
            CAT,
        ),
        Case(
            "an island that we do not know",
            SKYTILS.replace("mining_3", "kuudra") to "Hub",
            CAT.replace("Dwarven Mines", "kuudra"),
        ),
        Case(
            "an island without a name",
            SKYTILS.replace("mining_3", "unknown") to "Hub",
            CAT.replace("Dwarven Mines", "Hub"),
        ),
    ) { (text, island) -> Formats.read(text, island).single().show() }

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
        listOf("", "hello there", "[]", "{}", """[{"x":1}]""", pack("no json"), "[Skyblocker-Waypoint-Data-V1]xx"),
        { it.ifEmpty { "nothing" } },
    ) { bad -> runCatching { Formats.read(bad, "Hub") }.getOrNull()?.toString() }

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
        const val CAT = "Dwarven Mines: one at 0, 1, -1 #0080FF; 2 at 1, 2, 3"
    }
}
