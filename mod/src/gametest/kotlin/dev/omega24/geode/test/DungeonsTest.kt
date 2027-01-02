package dev.omega24.geode.test

import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.Hud
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.core.component.DataComponents
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.saveddata.maps.MapDecoration
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes
import net.minecraft.world.level.saveddata.maps.MapId
import net.minecraft.world.level.saveddata.maps.MapItemSavedData
import java.util.Optional

/** A dungeon in a made room: the card, the map, the line with what to do next, and the end of the run in the chat. */
class DungeonsTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            this.context = context
            fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bVillage")
            fake.tab("Area: §bHub")
            // The third field from the left in the second row of the map.
            world.server.runCommand("tp @p -120 ~ -152")
            context.waitTick()
            world.connection.waitForClientboundPackets()
            world.connection.waitForChunksDownload()
            build(world)
            context.window(2576, 1415, 4)
            context.whole()
            check(context.on { shown() }.isEmpty()) { "outside a dungeon there is a part" }
            run("Fighting", 12, 80, "3/7")
            context.command("dungeons off")
            context.settle()
            context.takeScreenshot("dungeon-before")
            context.command("dungeons on")
            run("Fighting", 12, 80, "3/7")
            wait("the card and the line") { shown() == setOf("dungeons", "next") }
            context.takeScreenshot("dungeon-no-map")
            val map = MadeMap(fake)
            map.send()
            wait("the map too") { shown() == PARTS }
            wait("the secrets only once") { ScreenTextReader.left?.string?.contains("Secrets") == false }
            says("3/7 secrets", "4 secrets left in this room")
            // The game tells of a recipe for the map.
            context.on { it.gui.toastManager().clear() }
            context.takeScreenshot("dungeon")
            grows(map)
            context.command("dungeons next off")
            fake.actionBar(bar("4/7"))
            wait("no line") { shown() == setOf("dungeons", "rooms") }
            context.command("dungeons map off")
            wait("only the card") { shown() == setOf("dungeons") }
            context.command("dungeons next on")
            context.command("dungeons map on")
            end()
            wait("no map after the end") { "rooms" !in shown() }
            fake.sidebar(" §7⏣ §bDungeon Hub")
            wait("empty after the dungeon") { shown().isEmpty() }
        }
    }

    /** With a bow in the hand there is an arrow in the slot of the map, and the map goes on. A score screen is none. */
    private fun grows(map: MadeMap) {
        fun width() = context.on {
            Hud.taken.entries
                .first { it.key.name == "rooms" }
                .value
                .width()
        }
        val before = width()
        fake.give(8, ItemStack(Items.ARROW))
        map.room(4, 1, MadeMap.BROWN)
        map.send()
        wait("wider by a room") { width() > before }
        val after = width()
        map.score()
        context.settle()
        check(width() == after) { "the score screen is a map" }
        context.on { it.gui.toastManager().clear() }
        context.takeScreenshot("dungeon-bow")
    }

    private fun shown() = Hud.drawn.keys
        .map { it.name }
        .filterTo(HashSet()) { it in PARTS }

    private fun wait(what: String, done: () -> Boolean) = waitFor(context, { "not $what: ${shown()}" }, done)

    private fun says(vararg words: String) = words.forEach {
        check(Fits.says(context, it)) { "not '$it': ${Fits.all(context)}" }
    }

    private fun bar(secrets: String) = "§c1,900/1,900❤     §a336§a❈ Defense     §b848/848✎ Mana     §7$secrets Secrets"

    private fun run(puzzle: String, rooms: Int, cleared: Int, secrets: String) {
        fake.tab(
            "Dungeon: §bCatacombs",
            " Completed Rooms: §d$rooms",
            " Secrets Found: §b8",
            " Secrets Found: §e38.1%",
            " Crypts: §63",
            " Team Deaths: §c0",
            "§b§lPuzzles: §f(2)",
            " $puzzle: §7[§a§l✔§7]",
            " ???: §7[§6§l✦§7]",
        )
        fake.sidebar(
            "§701/01/27 §8lobby-1 30,-420",
            " §7⏣ §cThe Catacombs §7(E)",
            "Keys: §c■ §c✗ §8■ §a0x",
            "Time Elapsed: §a04m 42s",
            "Cleared: §e$cleared% §8(214)",
        )
        fake.actionBar(bar(secrets))
    }

    private fun end() {
        END.forEach(fake::chat)
        wait("the end in one line") { ChatBox.all.any { "Entrance 206 B in 08m 50s" in it.string } }
        check(context.on { ChatBox.all.none { "Team Score" in it.string } }) { "the lines of Hypixel are there too" }
        context.takeScreenshot("dungeon-end")
    }

    private fun build(world: TestSingleplayerContext) {
        fun at(command: String) = world.server.runCommand("execute at @p run $command")
        at("fill ~-10 ~-1 ~-6 ~10 ~-1 ~14 stone_bricks")
        at("fill ~-10 ~ ~-6 ~10 ~9 ~14 stone_bricks outline")
        at("fill ~-9 ~ ~-5 ~9 ~8 ~13 air")
        for (x in listOf(-6, 6)) for (z in listOf(3, 9)) at("fill ~$x ~ ~$z ~$x ~8 ~$z polished_andesite")
        at("fill ~-9 ~ ~13 ~-3 ~4 ~13 bookshelf")
        at("setblock ~0 ~1 ~7 chest")
        at("setblock ~0 ~ ~7 chiseled_stone_bricks")
        for (x in listOf(-4, 4)) at("setblock ~$x ~ ~6 lantern")
        at("tp @p ~ ~ ~ 0 0")
    }

    private companion object {
        val PARTS = setOf("dungeons", "next", "rooms")
        val END = listOf(
            "§a§l" + "▬".repeat(64),
            "§f                        §cThe Catacombs §8- §eEntrance",
            "§f                 Team Score: §a206 §f(§eB§f) §d§l(NEW RECORD!)",
            "§f                  §c☠ §eDefeated §cThe Watcher §ein §a08m 50s",
            "§f                             §6> §e§lEXTRA STATS §6<",
            "§f                       §8+§3237 Catacombs Experience",
            "§f                       §8+§3231.4 Berserk Experience",
            "§f                 §8+§357.9 Mage Experience §b(Team Bonus)",
            "§a§l" + "▬".repeat(64),
        )
    }
}

/** The map item of a dungeon with some rooms in it, a mate in one of them, and you. */
private class MadeMap(private val fake: FakeSkyBlock) {
    private val colors = ByteArray(SIDE * SIDE)

    init {
        room(0, 0, GREEN)
        room(1, 0, BROWN, WHITE)
        room(2, 0, BROWN)
        fill(at(2) - GAP, at(0), GAP, SIZE, BROWN)
        room(0, 1, BROWN, GREEN)
        room(0, 2, BROWN)
        room(1, 2, BROWN)
        fill(at(0), at(2) - GAP, SIZE, GAP, BROWN)
        fill(at(1) - GAP, at(2), GAP, SIZE, BROWN)
        room(1, 1, PURPLE, GREEN)
        room(2, 1, BROWN)
        room(3, 1, GREY, BLACK)
        room(2, 2, PINK)
        room(2, 3, GREY, BLACK)
        fill(at(1) - GAP, at(0) + 6, GAP, 6, BROWN)
        fill(at(3) - GAP, at(1) + 6, GAP, 6, BLACK)
        for ((x, y, color) in DOORS) fill(at(x) + 6, at(y) - GAP, 6, GAP, color)
        fake.give(8, ItemStack(Items.FILLED_MAP).apply { set(DataComponents.MAP_ID, ID) })
    }

    fun room(x: Int, y: Int, color: Int, sign: Int = color) {
        fill(at(x), at(y), SIZE, SIZE, color)
        fill(at(x) + 7, at(y) + 7, 4, 4, sign)
    }

    fun send() = send(colors)

    fun score() = send(ByteArray(SIDE * SIDE) { GREEN.toByte() })

    private fun send(colors: ByteArray) {
        val marks = listOf(
            MapDecoration(MapDecorationTypes.FRAME, -12, -50, 8, Optional.empty()),
            MapDecoration(MapDecorationTypes.BLUE_MARKER, -12, -100, 4, Optional.empty()),
        )
        val patch = MapItemSavedData.MapPatch(0, 0, SIDE, SIDE, colors.copyOf())
        fake.send(ClientboundMapItemDataPacket(ID, 0, false, marks, patch))
    }

    private fun at(field: Int) = 5 + field * (SIZE + GAP)

    private fun fill(left: Int, top: Int, width: Int, height: Int, color: Int) {
        for (y in top until top + height) colors.fill(color.toByte(), y * SIDE + left, y * SIDE + left + width)
    }

    companion object {
        const val BROWN = 63
        private const val GREEN = 30
        private const val WHITE = 34
        private const val PURPLE = 66
        private const val PINK = 82
        private const val GREY = 85
        private const val BLACK = 119
        private const val SIDE = 128
        private const val SIZE = 18
        private const val GAP = 4
        private val ID = MapId(1000)
        private val DOORS = listOf(
            Triple(0, 1, BROWN),
            Triple(1, 1, PURPLE),
            Triple(2, 1, BROWN),
            Triple(2, 2, PINK),
            Triple(2, 3, GREY),
        )
    }
}
