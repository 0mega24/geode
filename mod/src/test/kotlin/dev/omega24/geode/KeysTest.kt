package dev.omega24.geode

import dev.omega24.geode.game.Hint
import dev.omega24.geode.game.Warps
import dev.omega24.geode.module.keys.Bind
import dev.omega24.geode.module.keys.Binds
import dev.omega24.geode.module.keys.DUNGEONS
import dev.omega24.geode.module.keys.fit
import dev.omega24.geode.module.sounds.Loudness
import dev.omega24.geode.module.wheel.Memory
import dev.omega24.geode.module.wheel.Wheel
import kotlin.io.path.createTempDirectory
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A wrong key sends a wrong command to the server. */
class KeysTest {
    private fun binds() = Binds(createTempDirectory().resolve("keys.json"))

    @Test
    fun `a key with another held down goes first`() {
        val binds = binds()
        val c = "key.keyboard.c"
        val alt = "key.keyboard.left.alt"
        binds.set(
            listOf(
                Bind(c, line = "/craft"),
                Bind(c, alt, "/sacks", Bind.Place.NOT_DUNGEONS),
                Bind("key.keyboard.v", alt, "/pets"),
            ),
        )
        assertEquals("/craft", binds.find(c, false) { false }?.line)
        assertEquals("/sacks", binds.find(c, false) { it == alt }?.line)
        assertEquals("/craft", binds.find(c, true) { it == alt }?.line)
        assertNull(binds.find("key.keyboard.v", false) { false })
        assertEquals(c to alt, Binds.keys("alt+c"))
    }

    @Test
    fun `what is saved comes back`() {
        val file = createTempDirectory().resolve("keys.json")
        val bind = Bind("key.mouse.4", "", "/a | /b", Bind.Place.DUNGEONS, true, Bind.Winner.MINE)
        Binds(file).set(listOf(bind), mapOf("h" to "warp hub"))
        assertEquals(listOf(bind), Binds(file).keys)
        assertEquals(mapOf("h" to "warp hub"), Binds(file).words)
        assertEquals(listOf("/a", "/b"), bind.lines)
    }

    @Test
    fun `keys of CommandKeys come over, but not what sends more than one line`() {
        fun macro(key: String, mode: String, vararg lines: String) =
            """{"conflictStrategy":"VETO","sendMode":"$mode","keybind":{"keyName":"$key","limitKeyName":"key.keyboard.unknown"},
            "altKeybind":{"keyName":"key.keyboard.unknown","limitKeyName":"key.keyboard.unknown"},
            "messages":[${lines.joinToString(",") { """{"string":"$it"}""" }}]}"""

        val macros = listOf(
            macro("key.keyboard.c", "SEND", "/craft"),
            macro("key.keyboard.x", "SEND", "/one", "/two"),
            macro("key.keyboard.y", "CYCLE", "/one", "/two"),
            macro("key.keyboard.z", "REPEAT", "/one"),
        )
        val got = Binds.commandKeys("""{"profiles":[{"macros":[${macros.joinToString(",")}]}]}""")
        assertEquals(
            listOf(
                Bind("key.keyboard.c", line = "/craft", winner = Bind.Winner.MINE),
                Bind("key.keyboard.y", line = "/one | /two", winner = Bind.Winner.MINE),
            ),
            got,
        )
    }

    @Test
    fun `the pointer of the wheel nears the ring and is gone when an entry lights up`() {
        assertEquals(0f to 0f, Wheel.pointer(0f, 0f, 12, 32))
        assertEquals(-16f to 0f, Wheel.pointer(-6f, 0f, 12, 32))
        // From there on the name stands in the middle, and nothing may touch that.
        repeat(8) {
            val turn = PI * it / 4

            fun at(far: Double) = Wheel.pointer((sin(turn) * far).toFloat(), (-cos(turn) * far).toFloat(), 12, 32)
            assertTrue(at(11.9) != null)
            assertNull(at(12.1))
            assertNull(at(24.0))
        }
    }

    @Test
    fun `only the direction counts on the wheel`() {
        fun pick(x: Float, y: Float) = Wheel.pick(x, y, 8, 12)
        assertEquals(Wheel.CENTRE, pick(0f, 0f))
        assertEquals(Wheel.CENTRE, pick(8f, -8f))
        val round =
            listOf(0f to -13f, 10f to -10f, 13f to 0f, 10f to 10f, 0f to 13f, -10f to 10f, -13f to 0f, -10f to -10f)
        assertEquals((0..7).toList(), round.map { (x, y) -> pick(x, y) })
        assertEquals(0, pick(-1f, -20f), "just left of the top is the top still")
        assertEquals(listOf(0, 1, 2), listOf(pick(0f, -99f), Wheel.pick(9f, 9f, 3, 12), Wheel.pick(-9f, 9f, 3, 12)))
    }

    @Test
    fun `warps are found and their locks are read`() {
        assertEquals("forge", Warps.find("forg").first().word)
        assertEquals("nucleus", Warps.find("nuc").first().word)
        assertEquals("crystals", Warps.find("hollows").first().word)
        assertEquals(emptyList(), Warps.find("xyz"))
        val barn =
            listOf(
                "/warp barn",
                "",
                "Main skill: Farming",
                "",
                "Scroll crafted from recipe!",
                "Collection: Potato VI",
                "",
                "Warp not unlocked!",
            )
        assertEquals("barn" to "Scroll crafted from recipe! Collection: Potato VI", Warps.read(barn))
        assertEquals("dwarves" to "", Warps.read(listOf("/warp dwarves", "", "Click to warp!")))
        assertNull(Warps.read(listOf("Explore more of SkyBlock to find this")))
    }

    @Test
    fun `pets and loadouts are told from the buttons around them`() {
        val (pets, loadouts) = Memory.Kind.entries
        assertEquals("Level 100", pets.note(10, "[Lvl 100] Mithril Golem", emptyList()))
        assertNull(pets.note(48, "Go Back", emptyList()))
        val lore =
            listOf("Helmet: Wise Yog Helmet ✦", "Pet: [Lvl 100] Bal", "HOTM: Heart of the Mountain 1", "HOTF: None")
        assertEquals("Bal, HotM 1", loadouts.note(15, "Gemstone Mining", lore))
        assertNull(loadouts.note(25, "Loadout 6", lore + "You must customize this loadout"))
        assertNull(loadouts.note(20, "Wise Yog Chestplate", listOf("Health: +137")))
        // The most used, in the order of the menu.
        assertEquals(
            listOf("b", "d"),
            Memory.often(listOf("a", "b", "c", "d"), 2) { mapOf("d" to 5, "b" to 1)[it] ?: 0 },
        )
    }

    @Test
    fun `tab finds a place by its title and puts the exact start first`() {
        val hints = listOf(Hint("crystals", "Crystal Hollows"), Hint("hub", "Hub"), Hint("dungeon_hub", "Dungeon Hub"))
        assertEquals(listOf("crystals"), hints.fit("hollows").map { it.text })
        assertEquals(listOf("hub", "dungeon_hub"), hints.fit("hub").map { it.text })
        assertEquals(listOf("MASTER_CATACOMBS_FLOOR_FIVE"), DUNGEONS.fit("m5").map { it.text })
    }

    @Test
    fun `a sound follows the longest name that fits`() {
        val list = Loudness(
            "entity.phantom, minecraft:entity.phantom.bite 30%, block.anvil 500, block.anvil in The Park 40%, note in Hub",
        )

        fun of(name: String, island: String = "Hub") = list.of(name, island)
        assertEquals(0f, of("entity.phantom.ambient"))
        assertEquals(.3f, of("entity.phantom.bite"))
        assertEquals(2f, of("block.anvil.land"))
        assertEquals(.4f, of("block.anvil.land", "The Park"))
        assertEquals(1f, of("entity.phantomer"))
        assertEquals(listOf(0f, 1f), listOf(of("note"), of("note", "The Park")))
    }
}
