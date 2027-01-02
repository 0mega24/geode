package dev.omega24.geode.test

import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.DungeonRoom
import dev.omega24.geode.game.DungeonRooms
import dev.omega24.geode.game.DungeonRooms.dungeonRooms
import dev.omega24.geode.game.RoomCell
import dev.omega24.geode.game.RoomTurn
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.core.BlockPos

/** You walk through a dungeon, and Geode says which room you are in and how it is turned. */
class DungeonRoomsTest : FabricClientGameTest {
    private val door = BlockPos(15, 69, 3)
    private val middle = BlockPos(15, 69, 15)

    private fun where(room: DungeonRoom?) = room?.run { listOf(id, turn, cornerX, cornerZ) }

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.window(1920, 1056, 3)
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            world.server.runCommand("gamemode creative @a")
            fake.sidebar(" §7⏣ §cThe Catacombs §7(F7)", PURSE)
            fake.tab("Dungeon: §bCatacombs")
            val small = MadeRoom(world, "andesite-2", RoomTurn.NE, RoomCell(2, 2))
            val large = MadeRoom(world, "altar-6", RoomTurn.SW, RoomCell(4, 2))
            val entered = ArrayList<String?>()
            val scope = Scope("test")

            fun see(name: String, room: MadeRoom?) =
                waitFor(context, { "$name: ${DungeonRooms.here}" }) { where(DungeonRooms.here) == where(room?.room) }

            listOf(small, large).forEach(MadeRoom::build)
            small.stand(door, middle)
            context.settle()
            check(DungeonRooms.here == null) { "nobody asks, but it looked for the room" }
            context.on { with(scope) { dungeonRooms { entered += it?.id } } }
            see("small", small)
            context.takeScreenshot("dungeon-room-small")
            large.stand(door, middle)
            see("large", large)
            val last = large.room.plan.cells
                .last()
            large.stand(door.offset(last.x * RoomCell.STEP, 0, last.z * RoomCell.STEP), middle)
            see("other end of the large one", large)
            world.server.runCommand("execute as @p run tp @s -185 80 -185")
            see("a cell with nothing known", null)
            small.stand(door, middle)
            see("back", small)
            context.on { scope.stop() }
            see("nobody asks any more", null)
            check(entered == listOf("andesite-2", null, "altar-6", null, "andesite-2")) { "entered $entered" }
        }
    }
}
