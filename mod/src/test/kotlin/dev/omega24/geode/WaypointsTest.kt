package dev.omega24.geode

import dev.omega24.geode.game.Sign
import dev.omega24.geode.module.waypoints.Formats
import dev.omega24.geode.module.waypoints.Group
import dev.omega24.geode.module.waypoints.Groups
import dev.omega24.geode.module.waypoints.Point
import net.minecraft.core.BlockPos
import java.util.Base64
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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

    @Test
    fun `texts of other mods are read`() {
        val skytils = """{"categories":[{"name":"cat","island":"mining_3","waypoints":[
            {"name":"§aone","x":0.5,"y":1,"z":-0.5,"enabled":true,"color":-872382209},{"name":2,"x":1,"y":2,"z":3}]}]}"""
        val one = Formats.read(pack(skytils), "Hub").single()
        assertEquals("Dwarven Mines", one.island)
        assertEquals(listOf(Point("one", BlockPos(0, 1, -1), 0x0080FF), Point("2", BlockPos(1, 2, 3))), one.points)
        assertEquals(one, Formats.read("<Skytils-Waypoint-Data>(V1):" + pack(skytils), "Hub").single())

        val route = """[{"x":64,"y":78,"z":28,"r":0,"g":1,"b":0,"options":{"name":"1"}},
            {"x":6,"y":7,"z":8,"r":0,"g":1,"b":0}]"""
        val coleweight = Formats.read(route, "Crystal Hollows").single()
        assertTrue(coleweight.ordered)
        assertEquals("Crystal Hollows", coleweight.island)
        assertEquals(0x00FF00, coleweight.color)
        assertEquals(listOf("1", "2"), coleweight.points.map { it.name })

        val old = """{"flower":{"name":"flower","enabled":true,"waypoints":[
            {"pos":[46,169,44],"colorComponents":[]}]}}"""
        val flower = Formats.read("[Skyblocker::OrderedWaypoints::v1]" + pack(old), "The Park").single()
        assertEquals(
            Group("flower", "The Park", ordered = true, points = listOf(Point("1", BlockPos(46, 169, 44)))),
            flower,
        )
    }

    @Test
    fun `other text is refused`() {
        for (bad in listOf(
            "",
            "hello there",
            "[]",
            "{}",
            "[{\"x\":1}]",
            pack("no json"),
            "[Skyblocker-Waypoint-Data-V1]xx",
        )) {
            assertFails(bad) { Formats.read(bad, "Hub") }
        }
    }

    @Test
    fun `a broken file is never written over`() {
        val file = createTempDirectory().resolve("waypoints.json")
        file.writeText("{ oops")
        assertFalse(Groups(file).change { groups })
        assertEquals("{ oops", file.readText())
    }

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
        Sign.arrange(signs, listOf(Sign.Box(0, 300, 180, 600)))
        assertEquals(
            listOf("near ALL", "far NOTHING", "hidden NOTHING", "same NOTHING"),
            signs.map { "${it.name} ${it.shows}" },
        )
        val apart = mutableListOf(sign("far", 40.0, 680), sign("near", 10.0, 500))
        Sign.arrange(apart, emptyList())
        assertEquals(listOf("near ALL", "far DISTANCE"), apart.map { "${it.name} ${it.shows}" })
    }
}
