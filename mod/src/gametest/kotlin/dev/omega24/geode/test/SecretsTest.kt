package dev.omega24.geode.test

import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.Hop
import dev.omega24.geode.data.Pathfinder
import dev.omega24.geode.data.Tools
import dev.omega24.geode.game.Blocks
import dev.omega24.geode.game.RoomCell
import dev.omega24.geode.game.RoomTurn
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.ahead
import dev.omega24.geode.together.Finds
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.core.BlockPos
import net.minecraft.core.Holder
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.phys.Vec3
import net.minecraft.world.level.block.Blocks as GameBlocks

/** From secret to secret of one room: what to do stands in the line of the HUD and at each place, until it is done. */
class SecretsTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var world: TestSingleplayerContext
    private lateinit var fake: FakeSkyBlock
    private lateinit var room: MadeRoom

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.window(2576, 1415, 4)
        context.worldBuilder().create().use { world ->
            this.context = context
            this.world = world
            fake = FakeSkyBlock(context, world)
            room = MadeRoom(world, "draw-bridge-6", RoomTurn.NE, RoomCell(2, 2))
            val taken = ArrayList<String>()
            val scope = Scope("test")
            context.on { with(scope) { Finds.seen.listen { taken += it.key } } }
            rules()
            enter()
            secrets()
            tools()
            context.on { scope.stop() }
            check(taken == listOf("Pirate/5", "Pirate/6", "Pirate/2", "Pirate/1", "Pirate/4", "Pirate/3")) { "$taken" }
        }
    }

    private fun rules() {
        world.server.runCommand("gamerule send_command_feedback false")
        world.server.runCommand("gamerule random_tick_speed 0")
        world.server.runCommand("gamemode creative @a")
        world.server.runCommand("effect give @a night_vision infinite 1 true")
        context.command("light on")
    }

    private fun enter() {
        room.stand(DOOR, DOOR.south())
        room.build()
        place(LEVER, "lever[face=floor]")
        for (chest in listOf(BEHIND_LEVER, HIGH, BEHIND_WALL)) place(chest, "chest")
        for (x in -1..1) for (y in -1..1) place(WALL.offset(x, y, 0), "cracked_stone_bricks")
        place(SKULL, "wither_skeleton_skull")
        summon("bat", BAT, "{NoAI:1b}")
        val name = """components:{"minecraft:custom_name":"Spirit Leap"}"""
        summon("item", ITEM, """{PickupDelay:32767,Age:-32768,Item:{id:"golden_horse_armor",count:1,$name}}""")
        fake.sidebar("§701/01/27 §8lobby-1 30,-420", " §7⏣ §cThe Catacombs §7(F2)", "Time Elapsed: §a04m 42s")
        fake.tab("Dungeon: §bCatacombs")
        fake.actionBar("§c1,900/1,900❤     §70/6 Secrets")
        context.whole()
    }

    private fun secrets() {
        todo("lever", LEVER, "Lever > Chest")
        place(LEVER, "lever[face=floor,powered=true]")
        todo("chest", BEHIND_LEVER, "Chest")
        open(BEHIND_LEVER)
        todo("high", HIGH, "Chest")
        open(HIGH)
        todo("wall", WALL, "Blow up > Chest")
        for (x in -1..1) for (y in -1..1) place(WALL.offset(x, y, 0), "air")
        todo("behind", BEHIND_WALL, "Chest")
        open(BEHIND_WALL)
        todo("item", ITEM, "Grab item")
        val item = context.on { game ->
            game.level!!
                .entitiesForRendering()
                .first { it is ItemEntity }
                .id
        }
        fake.send(ClientboundTakeItemEntityPacket(item, context.on { it.player!!.id }, 1))
        todo("skull", SKULL, "Click skull")
        place(SKULL, "air")
        todo("bat", BAT, "Kill bat")
        val (x, y, z) = room.room.place(BAT).run { listOf(x.toDouble(), y.toDouble(), z.toDouble()) }
        val sound = Holder.direct(SoundEvents.BAT_DEATH)
        fake.send(ClientboundSoundPacket(sound, SoundSource.NEUTRAL, x, y, z, 0.1f, 1f, 0))
        row("6 secrets left in this room")
    }

    /** A chest that you get to with each of the tools, and not on foot. */
    private fun tools() {
        val cell = RoomCell(4, 4)
        room = MadeRoom(world, "mural-1", RoomTurn.SW, cell)
        room.stand(GATE, LEDGE)
        room.build()
        place(LEDGE, "chest")
        close(cell)
        context.whole()
        tool("teleport", "Teleport > Chest", "etherwarp off", Hop.TELEPORT)
        tool("none", "Needs AOTE or AOTV > Chest", "teleport off")
        tool("etherwarp", "Etherwarp > Chest", "etherwarp on", Hop.ETHERWARP)
        context.command("dungeons etherwarp off")
        tool("breaker", "Break > Chest", "breaker on", Hop.BREAK)
        context.command("dungeons breaker off")
        context.command("dungeons teleport on")
    }

    /** Walls around it, as its doors are open here and there is a way outside. */
    private fun close(cell: RoomCell) {
        val west = cell.west - 1
        val north = cell.north - 1
        val east = west + RoomCell.STEP
        val south = north + RoomCell.STEP
        for (side in listOf(
            "$west $east $north $north",
            "$west $east $south $south",
            "$west $west $north $south",
            "$east $east $north $south",
        )) {
            val (x, toX, z, toZ) = side.split(' ')
            world.server.runCommand("fill $x 40 $z $toX 140 $toZ barrier")
        }
    }

    /** With [hop] it goes to where that begins. */
    private fun tool(name: String, words: String, switch: String, hop: Hop? = null) {
        room.stand(GATE, LEDGE)
        context.command("dungeons $switch")
        row(words)
        if (hop != null) {
            val (from, to) = context.on { game ->
                val ways = Pathfinder(Blocks(game.level!!))
                val door = Vec3.atBottomCenterOf(room.room.place(GATE))
                val route = Routes.find(ways, door, room.room.place(LEDGE), Tools(setOf(hop)))!!
                val land = route.hops.keys.minOrNull()
                val to = land?.let { route.points[it] } ?: Vec3.atBottomCenterOf(route.breaks.first())
                val end = land ?: route.points.indices.minBy { route.points[it].distanceTo(to) }
                val walked = route.points.subList(0, end).reversed()
                (ahead(walked, BEFORE).firstOrNull() ?: walked.last()) to to.add(0.0, 1.0, 0.0)
            }
            stand(from, to)
            row(words)
        }
        context.takeScreenshot("secret-tool-$name")
    }

    /** The line in the world has no state to wait for, and the way from here is looked for anew. */
    private fun stand(from: Vec3, to: Vec3) {
        world.server.runCommand("execute as @p run tp @s ${from.x} ${from.y} ${from.z} facing ${to.x} ${to.y} ${to.z}")
        repeat(8) { context.settle() }
        context.whole()
    }

    /** Goes some steps before the place, and waits until the line says that. */
    private fun todo(name: String, at: BlockPos, row: String) {
        room.stand(at, at)
        repeat(6) { context.settle() }
        context.whole()
        val (from, to) = context.on { game ->
            val ways = Pathfinder(Blocks(game.level!!))
            val route = Routes.find(ways, Vec3.atBottomCenterOf(room.room.place(DOOR)), room.room.place(at), TOOLS)!!
            ahead(route.points.reversed(), BACK).first() to Vec3.atCenterOf(room.room.place(at))
        }
        stand(from, to)
        context.takeScreenshot("secret-$name")
        row(row)
    }

    private fun row(words: String) = check(Fits.says(context, words)) { "not '$words': ${Fits.all(context)}" }

    private fun open(at: BlockPos) = fake.send(ClientboundBlockEventPacket(room.room.place(at), GameBlocks.CHEST, 1, 1))

    private fun place(at: BlockPos, block: String) = world.server.runCommand("setblock ${at.words} $block")

    private fun summon(what: String, at: BlockPos, data: String) =
        world.server.runCommand("summon $what ${at.words} $data")

    private val BlockPos.words get() = room.room.place(this).run { "$x $y $z" }

    /** Places of the stored room, as in `secrets.json`. */
    private companion object {
        val DOOR = BlockPos(15, 69, 3)
        val LEVER = BlockPos(15, 82, 19)
        val BEHIND_LEVER = BlockPos(17, 83, 60)
        val HIGH = BlockPos(46, 84, 57)
        val WALL = BlockPos(16, 61, 41)
        val BEHIND_WALL = BlockPos(15, 60, 46)
        val SKULL = BlockPos(19, 60, 4)
        val BAT = BlockPos(15, 62, 45)
        val ITEM = BlockPos(4, 60, 58)

        /** Those of the other room: where you come in, and its chest. */
        val GATE = BlockPos(14, 70, 2)
        val LEDGE = BlockPos(26, 83, 7)
        val TOOLS = Tools(setOf(Hop.TELEPORT))

        /** Blocks that you stand in front of it. */
        const val BACK = 6.0
        const val BEFORE = 3.0
    }
}
