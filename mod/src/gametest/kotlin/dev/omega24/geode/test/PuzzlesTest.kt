package dev.omega24.geode.test

import dev.omega24.geode.game.RoomCell
import dev.omega24.geode.game.RoomTurn
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.protocol.common.ClientboundPingPacket
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket
import net.minecraft.world.entity.PositionMoveRotation
import net.minecraft.world.entity.decoration.ItemFrame
import net.minecraft.world.item.MapItem
import net.minecraft.world.phys.Vec3

/** You walk into each puzzle room of the Catacombs, and Geode shows what to do there. */
class PuzzlesTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var world: TestSingleplayerContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.window(1920, 1056, 3)
        context.worldBuilder().create().use { world ->
            this.world = world
            fake = FakeSkyBlock(context, world)
            world.server.runCommand("gamemode spectator @a")
            world.server.runCommand("effect give @a night_vision infinite 0 true")
            fake.sidebar(" §7⏣ §cThe Catacombs §7(F7)", PURSE)
            fake.tab("Dungeon: §bCatacombs")
            val all = listOf(
                ::boulder,
                ::ticTacToe,
                ::beams,
                ::blazesUnder,
                ::blazesOver,
                ::iceFill,
                ::icePath,
                ::maze,
                ::water,
                ::quiz,
                ::weirdos,
            )
            val bad =
                all.mapNotNull { part -> runCatching(part).exceptionOrNull()?.let { "${part.name}: ${it.message}" } }
            check(bad.isEmpty()) { bad.joinToString("\n") }
        }
    }

    private fun stage(id: String, turn: RoomTurn, x: Int, z: Int) = PuzzleStage(
        context,
        world,
        id,
        turn,
        RoomCell(x, z),
    )

    private fun boulder() = with(stage("boxes-room", RoomTurn.SE, 0, 0)) {
        fill(BlockPos(5, 65, 8), BlockPos(25, 68, 25), "air")
        val rows = listOf("1100011", "1011101", "1010001", "1001111", "1110001", "1000001")
        for ((row, boxes) in rows.withIndex()) {
            for (column in boxes.indices.filter { boxes[it] == '1' }) {
                val middle = BlockPos(24 - 3 * column, 66, 24 - 3 * row)
                fill(middle.offset(-1, -1, -1), middle.offset(1, 1, 1), "birch_planks")
            }
        }
        enter(BlockPos(18, 70, 27), BlockPos(17, 65, 17))
        shows("both boxes", "now 15 65 14", "after 19 65 21")
        check(texts() == listOf("1", "2")) { "no order: ${texts()}" }
        shot()
        context.command("dungeons boulder off")
        shows("off")
        context.command("dungeons boulder reset")
        shows("on again", "now 15 65 14", "after 19 65 21")
        click(15, 65, 13)
        shows("one is pushed", "now 19 65 21")
    }

    private fun weirdos() = with(stage("three-chests", RoomTurn.NE, 1, 0)) {
        val people = listOf(Triple("Baxter", 13, 24), Triple("Hope", 15, 25), Triple("Ardis", 17, 24))
        for ((name, x, z) in people) {
            summon("villager", x, 69, z)
            name(name, x, 69, z)
            block(x + 1, 69, z, "chest")
        }
        enter(BlockPos(15, 69, 18), BlockPos(16, 69, 25))
        fake.chat("§e[NPC] §cBaxter§f: One of us is telling the truth!")
        fake.chat("§e[NPC] §cHope§f: My chest has the reward and I'm telling the truth!")
        shows("the one with the reward", "now 16 69 25")
        shot()
        click(16, 69, 25)
        shows("it is open")
    }

    /** A sign of the board, [color] being the one of its middle; null for one whose picture never comes. */
    private fun PuzzleStage.sign(row: Int, column: Int, color: Int?) = world.server.runOnServer<RuntimeException> {
        val level = it.overworld()
        val map = MapItem.create(level, 0, 0, 0, false, false)
        if (color != null) {
            val picture = checkNotNull(MapItem.getSavedData(map, level))
            for (dot in 0 until 128 * 128) picture.setColor(dot % 128, dot / 128, color.toByte())
        }
        val at = room.place(BlockPos(8, 72 - row, 17 - column))
        level.addFreshEntity(ItemFrame(level, at, Direction.EAST).apply { setItem(map, true) })
    }

    private fun ticTacToe() = with(stage("tic-tac-toe-1", RoomTurn.NW, 2, 0)) {
        fill(BlockPos(7, 69, 13), BlockPos(7, 73, 19), "stone")
        fill(BlockPos(8, 69, 13), BlockPos(13, 73, 19), "air")
        enter(BlockPos(13, 69, 16), BlockPos(8, 70, 16))
        sign(1, 1, X)
        shows("the enemy has the middle", "now 8 72 17")
        sign(0, 0, O)
        shows("not your turn")
        sign(0, 1, X)
        shows("the enemy would win", "now 8 70 16")
        shot()
        sign(2, 1, O)
        sign(1, 2, null)
        shows("a sign without its picture")
    }

    private fun beams() = with(stage("creeper-room", RoomTurn.NE, 3, 0)) {
        val first = listOf(BlockPos(25, 76, 23), BlockPos(6, 74, 5))
        val second = listOf(BlockPos(18, 82, 8), BlockPos(10, 69, 27))
        val wrong = BlockPos(2, 71, 13)
        for (at in first + second + wrong + BlockPos(15, 74, 15)) block(at.x, at.y, at.z, "sea_lantern")
        summon("creeper", 15, 75, 15)
        enter(BlockPos(4, 78, 16), BlockPos(16, 75, 15))
        shows("two pairs", "now 25 76 23", "now 6 74 5", "after 18 82 8", "after 10 69 27")
        shot()
        first.forEach { block(it.x, it.y, it.z, "prismarine") }
        shows("one is hit", "now 18 82 8", "now 10 69 27")
    }

    private fun PuzzleStage.blaze(y: Int, health: String) {
        summon("blaze", 15, y, 15)
        name("§8[§7Lv15§8] §c♨ Blaze §a$health§f/§a$health§c❤", 15, y + 2, 15)
    }

    /** The names are those of Skyblocker, for the door: the blazes of the high room are under it. */
    private fun blazesUnder() = with(stage("blaze-room-1-high", RoomTurn.SW, 4, 0)) {
        listOf(44 to "5,000", 48 to "12,500", 52 to "800").forEach { (y, health) -> blaze(y, health) }
        enter(BlockPos(12, 48, 11), BlockPos(15, 47, 15))
        shows("the strongest first", "now 15 48 15", "after 15 44 15")
        shot()
        val at = room.place(BlockPos(15, 48, 15))
        run("kill @e[type=blaze,sort=nearest,limit=1,x=${at.x},y=${at.y},z=${at.z}]")
        shows("it is dead", "now 15 44 15", "after 15 52 15")
        run("kill @e[type=!player]")
    }

    private fun blazesOver() = with(stage("blaze-room-1-low", RoomTurn.NE, 5, 1)) {
        listOf(84 to "5,000", 88 to "12,500", 92 to "800").forEach { (y, health) -> blaze(y, health) }
        enter(BlockPos(12, 88, 11), BlockPos(15, 87, 15))
        shows("the weakest first", "now 15 92 15", "after 15 84 15")
        run("kill @e[type=!player]")
    }

    private fun quiz() = with(stage("trivia-room", RoomTurn.SE, 5, 0)) {
        enter(BlockPos(15, 71, 15), BlockPos(15, 69, 9))
        val offers = listOf("§6     ⓐ §aStalker", "§6     ⓑ §aMaster Necromancer", "§6     ⓒ §aProfessor")
        fake.chat("§6§l                 What is the status of Livid?")
        offers.forEach(fake::chat)
        shows("the right one", "now 15 69 9")
        shot()
        fake.chat("§6§l                 Who is that?")
        offers.forEach(fake::chat)
        shows("nobody knows it")
    }

    private fun PuzzleStage.floor(corner: Triple<Int, Int, Int>, rows: List<String>) {
        val (x, y, z) = corner
        for (at in 0 until rows.size * rows.size) {
            val row = at / rows.size
            val column = at % rows.size
            block(x - column, y - 1, z - row, "ice")
            block(x - column, y, z - row, if (rows[row][column] == '#') "stone" else "air")
        }
    }

    private fun iceFill() = with(stage("ice-path", RoomTurn.NW, 0, 1)) {
        val floors = listOf(
            Triple(16, 70, 9) to listOf("#..", "...", "..#"),
            Triple(17, 71, 16) to List(5) { "....." },
            Triple(18, 72, 25) to
                listOf("..#....", ".......", "...##..", ".......", ".......", ".......", "#......"),
        )
        for ((_, y, z) in floors.map { it.first }) fill(BlockPos(6, y, z - 6), BlockPos(24, y + 3, z), "air")
        enter(BlockPos(15, 74, 4), BlockPos(15, 69, 12))
        shows("nothing is there yet")
        for ((corner, rows) in floors) floor(corner, rows)
        waitFor(context, { "no way: ${heights()}" }) { heights() == listOf(70) }
        shot()
        fill(BlockPos(14, 69, 7), BlockPos(16, 69, 9), "packed_ice")
        waitFor(context, { "the first floor is done: ${heights()}" }) { heights() == listOf(71) }
    }

    private fun icePath() = with(stage("ice-silverfish-room", RoomTurn.NE, 1, 1)) {
        fill(BlockPos(7, 67, 8), BlockPos(23, 68, 24), "air")
        for ((row, column) in listOf(15 to 10, 16 to 2, 0 to 5, 2 to 4, 1 to 1, 11 to 2, 10 to 10)) {
            block(23 - column, 67, 24 - row, "quartz_block")
        }
        summon("silverfish", 8, 67, 9)
        enter(BlockPos(14, 74, 18), BlockPos(13, 67, 10))
        waitFor(context, { "no order: ${texts()}" }) { texts() == listOf("1", "2") }
        check(heights() == listOf(67)) { "the way is at ${heights()}" }
        shot()
        run("kill @e[type=silverfish]")
        waitFor(context, { "the way of a dead fish: ${texts()}" }) { texts().isEmpty() && heights().isEmpty() }
    }

    private fun PuzzleStage.land(x: Int, z: Int, look: BlockPos) {
        enter(BlockPos(x + 1, 69, z), look)
        val at = Vec3.atBottomCenterOf(room.place(BlockPos(x + 1, 69, z))).add(0.0, 0.5, 0.0)
        val to = Vec3.atBottomCenterOf(room.place(look)).subtract(at)
        val yaw = Math.toDegrees(kotlin.math.atan2(to.z, to.x)).toFloat() - 90
        hear(ClientboundPlayerPositionPacket(1, PositionMoveRotation(at, Vec3.ZERO, yaw, 0f), emptySet()))
    }

    private fun maze() = with(stage("teleport-pad-room", RoomTurn.NW, 2, 1)) {
        val out = BlockPos(26, 69, 14)
        land(4, 6, out)
        waitFor(context, { "no pad in this cell: ${boxes()}" }) { boxes().singleOrNull()?.startsWith("now") == true }
        land(4, 28, out)
        waitFor(context, { "the way out is not known: ${boxes()}" }) { "after 26 69 14" in boxes() }
        land(20, 20, out)
        shows("the way out is here", "now 26 69 14")
        shot()
    }

    /** Board 2 with the doors 0, 3 and 4 shut, as in `watertimes.json` of Skyblocker. */
    private fun water() = with(stage("water-puzzle", RoomTurn.SE, 3, 1)) {
        val levers = mapOf(
            "coal" to BlockPos(20, 61, 10),
            "quartz" to BlockPos(20, 61, 20),
            "emerald" to BlockPos(10, 61, 15),
            "water" to BlockPos(15, 60, 5),
        )
        fill(BlockPos(6, 58, 26), BlockPos(24, 81, 27), "air")
        fill(BlockPos(9, 60, 4), BlockPos(21, 64, 21), "air")
        fill(BlockPos(15, 57, 15), BlockPos(15, 57, 19), "air")
        listOf(15, 16, 19).forEach { block(15, 57, it, "gold_block") }
        block(14, 78, 26, "quartz_block")
        block(16, 78, 27, "emerald_block")
        block(17, 77, 27, "coal_block")
        block(18, 76, 26, "gold_block")
        block(13, 77, 26, "diamond_block")
        block(15, 75, 27, "terracotta")

        fun lever(name: String, isDown: Boolean) = levers.getValue(name).let {
            block(it.x, it.y - 1, it.z, "stone")
            block(it.x, it.y, it.z, "lever[face=floor,powered=$isDown]")
        }
        levers.keys.forEach { lever(it, false) }
        enter(BlockPos(15, 63, 2), BlockPos(15, 61, 15))
        shows("coal is first", "now 20 61 10", "after 20 61 20")
        val all = listOf("Click", "2", "3", "4", "5  1.2s", "6  9.4s")
        check(texts() == all) { "the order is ${texts()}" }
        shot()
        for (name in listOf("coal", "quartz", "emerald")) {
            lever(name, true)
            context.settle()
        }
        shows("now the water", "now 15 60 5", "after 10 61 15")
        lever("water", true)
        context.settle()
        repeat(10) { hear(ClientboundPingPacket(it + 1)) }
        waitFor(context, { "it does not count down: ${texts()}" }) { texts() == listOf("1  0.7s", "2  8.9s") }
        lever("emerald", false)
        waitFor(context, { "emerald is done: ${texts()}" }) { texts() == listOf("1  8.9s") }
        lever("water", false)
        levers.keys.forEach { lever(it, false) }
        waitFor(context, { "it does not begin again: ${texts()}" }) { texts() == all }
    }

    private companion object {
        const val X = 114
        const val O = 33
    }
}
