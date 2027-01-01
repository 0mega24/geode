package dev.omega24.geode

import dev.omega24.geode.game.Channel
import dev.omega24.geode.game.PlayerChat
import dev.omega24.geode.module.nucleus.Compass
import dev.omega24.geode.module.nucleus.Compass.Answer
import dev.omega24.geode.module.nucleus.Detector
import dev.omega24.geode.module.nucleus.HollowsMap
import dev.omega24.geode.module.nucleus.Place
import dev.omega24.geode.module.nucleus.Places
import dev.omega24.geode.module.nucleus.Zone
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** A wrong place costs a long walk. */
class NucleusTest {
    @Test
    fun `each look at the metal detector leaves fewer places`() {
        val detector = Detector()
        val chest = BlockPos(12, -22, 31)

        fun look(x: Double, z: Double) {
            val from = Vec3(x, -20.0, z)
            detector.measure(from, from.distanceTo(Vec3.atLowerCornerOf(chest.above())), BlockPos.ZERO)
        }
        look(0.0, 0.0)
        check(chest in detector.spots) { detector.spots }
        look(20.0, -5.0)
        look(-9.0, 14.0)
        assertEquals(listOf(chest), detector.spots)
        // A distance that fits nowhere starts all over.
        detector.measure(Vec3.ZERO, 900.0, BlockPos.ZERO)
        assertEquals(emptyList(), detector.spots)
        assertEquals(1, detector.misses)
    }

    /** The game writes one decimal, so 0.2 m more is another place. */
    @Test
    fun `a distance that is a little off is another chest`() {
        val detector = Detector()
        val eye = Vec3(0.0, -20.0, 0.0)
        val metres = eye.distanceTo(Vec3(12.0, -21.0, 31.0)) + 0.2
        detector.measure(eye, metres, BlockPos.ZERO)
        check(BlockPos(12, -22, 31) !in detector.spots) { detector.spots }
    }

    private val compass = Compass()

    /** A use at [eye] whose particles go to [place]. */
    private fun use(eye: Vec3, place: Vec3 = PLACE): Answer {
        compass.use(eye)
        val way = place.subtract(eye).normalize()
        return (1..25).map { compass.particle(eye.add(way.scale(it * 0.5))) }.last()
    }

    @Test
    fun `two lines of the compass meet at the place`() {
        assertEquals(Answer.AGAIN, use(Vec3(250.0, 80.0, 300.0)))
        assertEquals(Answer.TOO_NEAR, use(Vec3(252.0, 80.0, 300.0)))
        assertEquals(Answer.FOUND, use(Vec3(280.0, 85.0, 300.0)))
        check(compass.found!!.distanceTo(PLACE) < 0.1) { "${compass.found}" }
        assertEquals(Answer.NONE, compass.particle(PLACE))
    }

    @Test
    fun `a line of another part of the Hollows does not count`() {
        assertEquals(Answer.AGAIN, use(Vec3(250.0, 80.0, 300.0)))
        assertEquals(Answer.AGAIN, use(Vec3(600.0, 80.0, 300.0)))
    }

    @Test
    fun `a wrong line costs one more use and not two`() {
        assertEquals(Answer.AGAIN, use(Vec3(250.0, 80.0, 300.0), Vec3(210.0, 180.0, 210.0)))
        assertEquals(Answer.MISSED, use(Vec3(280.0, 85.0, 300.0)))
        assertEquals(Answer.FOUND, use(Vec3(320.0, 85.0, 300.0)))
        check(compass.found!!.distanceTo(PLACE) < 0.1) { "${compass.found}" }
    }

    @Test
    fun `nothing is outside of the Hollows`() {
        val outside = Vec3(150.0, 90.0, 300.0)
        assertEquals(Answer.AGAIN, use(Vec3(250.0, 80.0, 300.0), outside))
        assertEquals(Answer.MISSED, use(Vec3(250.0, 80.0, 330.0), outside))
    }

    private class Goal(val zone: Zone, val tab: String, val hasKey: Boolean, val name: String)

    /** The lines of the tab list are those that Skyblocker looks for. */
    @TestFactory
    fun `the compass leads to what you still need`() = each(
        listOf(
            Goal(Zone.JUNGLE, " Amethyst: ✖ Not Found", true, Zone.TEMPLE),
            Goal(Zone.JUNGLE, " Amethyst: ✖ Not Found", false, "Odawa"),
            Goal(Zone.JUNGLE, " Amethyst: ✔ Found", true, Zone.UNKNOWN),
            Goal(Zone.PRECURSOR, " Sapphire: ✖ Not Found", false, Zone.UNKNOWN),
        ),
        { "${it.zone} ${it.tab} ${it.hasKey}" },
    ) { row -> row.zone.target(PLACE, listOf(row.tab), row.hasKey).takeIf { it != row.name } }

    @TestFactory
    fun `who rules the goblins`() = table(
        "King's Scent I: 12m" gives "Goblin Queen",
        "Active Effects: (2)" gives "King Yolkar",
        "Profile: Apple" gives "Goblin Queen or King Yolkar",
        rule = { Zone.GOBLIN.target(Vec3(300.0, 90.0, 700.0), listOf(it), false) },
    )

    /** The edge comes first, and what is said in the middle moves the sign once. */
    @Test
    fun `a place stands where you were in it`() {
        val places = Places()
        val (edge, middle, later) = List(3) { BlockPos(300 + it, 90, 420) }
        places.hear("  Jade Crystal", edge)
        places.enter("Jungle", edge)
        assertEquals(emptyMap(), places.found)
        places.enter("Mines of Divan", edge)
        places.enter("Mines of Divan", later)
        assertEquals(mapOf(Place.DIVAN to edge), places.found)
        places.hear(" ".repeat(32) + "Jade Crystal", middle)
        places.hear(" ".repeat(32) + "Jade Crystal", later)
        assertEquals(mapOf(Place.DIVAN to middle), places.found)
        assertEquals(listOf("Mines of Divan"), places.signs.map { it.name })
    }

    /** A keeper stands at a side of the mine, and the sign in its middle. */
    @TestFactory
    fun `who you see tells the place`() = table(
        "[NPC] Odawa" gives "Odawa 300",
        "Keeper of Diamond" gives "Mines of Divan 333",
        "[Lv200] Boss Corleone 1M/1M❤" gives "Corleone 300",
        "Professor Robot" gives "Lost Precursor City 300",
        "Bal" gives "Khazad-dûm 300",
        "[Lv100] Golden Dragon" gives "",
        "[Lv100] Bal" gives "",
        "[Lv100] Bal ✦" gives "",
        "Somebody" gives "",
    ) { tag ->
        val places = Places()
        places.see(tag, BlockPos(300, 90, 420)) { false }
        assertEquals(emptyMap(), places.found)
        places.see(tag, BlockPos(300, 90, 420)) { true }
        places.signs.joinToString { "${it.name} ${it.at.x}" }
    }

    @TestFactory
    fun `what players write tells the places`() = table(
        "Jungle Temple: 300 90 400" gives "Jungle Temple? 300 90 400",
        "x: 300, y: 90, z: 400 | Mines of Divan" gives "Mines of Divan? 300 90 400",
        "goblin queen at 300, 90, 400 come" gives "Goblin Queen's Den? 300 90 400",
        "bal is 300 50 400" gives "Khazad-dûm? 300 50 400",
        "\$SBECHWP:Khazad-dûm@-300,50,400\\nFairy Grotto@-700,90,350" gives
            "Khazad-dûm? 300 50 400, Fairy Grotto? 700 90 350",
        "topaz 300 50 400" gives "",
        "Jungle Temple: 30 90 400" gives "",
        "temple 1 5 2" gives "",
        "where is the temple" gives "",
        "balance 300 90 400" gives "",
    ) { text ->
        val places = Places()
        places.told(PlayerChat(Channel.ALL, "Digger", text))
        places.signs.joinToString { "${it.name} ${it.at.x} ${it.at.y} ${it.at.z}" }
    }

    /** One stranger cannot move what a friend wrote, and nobody what you saw. */
    @Test
    fun `only who knows better moves a place`() {
        val places = Places()

        fun tell(channel: Channel, x: Int): String {
            places.told(PlayerChat(channel, "Digger", "temple $x 90 400"))
            return places.signs.single().let { "${it.name} ${it.at.x}" }
        }
        assertEquals("Jungle Temple? 300", tell(Channel.ALL, 300))
        assertEquals("Jungle Temple? 300", tell(Channel.ALL, 301))
        assertEquals("Jungle Temple? 302", tell(Channel.PARTY, 302))
        assertEquals("Jungle Temple? 302", tell(Channel.ALL, 303))
        places.enter("Jungle Temple", BlockPos(304, 90, 400))
        assertEquals("Jungle Temple 304", tell(Channel.PARTY, 305))
        places.see("Kalhuiki Door Guardian", BlockPos(306, 90, 400)) { true }
        places.enter("Jungle Temple", BlockPos(307, 90, 400))
        assertEquals("Jungle Temple 306", tell(Channel.PARTY, 308))
    }

    @TestFactory
    fun `where it stands on the map`() = table(
        202.0 gives 0f,
        512.5 gives 50f,
        823.0 gives 100f,
        900.0 gives 100f,
        rule = HollowsMap::place,
    )

    private companion object {
        val PLACE = Vec3(300.0, 90.0, 420.0)
    }
}
