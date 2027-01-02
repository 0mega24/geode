package dev.omega24.geode.module.dungeons

import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.Tools
import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.DungeonRoom
import dev.omega24.geode.game.DungeonRooms.dungeonRooms
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.RoomCell
import dev.omega24.geode.game.RouteUpdater
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.packet
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.together.Fact
import dev.omega24.geode.together.Finds
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.level.block.ChestBlock
import net.minecraft.world.level.block.state.properties.BlockStateProperties

/** Leads you to the secrets of the rooms that you have been in, one after the other and step by step. */
class SecretGuide {
    private val hunts = HashMap<DungeonRoom, SecretHunt>()
    private val items = HashMap<Int, BlockPos>()
    private val way = RouteUpdater()
    private var here: DungeonRoom? = null
    private var clicked: BlockPos? = null
    private var tools = Tools.NONE

    /** Whether you see the line to the next step. */
    var hasLine = true

    /** Where the block of TNT goes. */
    private var charge: BlockPos? = null

    /** The steps to the next secret, such as `Lever > Chest`; null when there is none. */
    var row: String? = null
        private set
    var marks = emptyList<Waypoint>()
        private set

    fun Scope.listen() {
        dungeonRooms { room ->
            here = room
            val secrets = room?.takeIf { it.plan.kind != PUZZLE }?.let { RoomSecrets.all[it.id] }
            if (secrets != null && room !in hunts) hunts[room] = SecretHunt(secrets)
            hunts[room]?.retry()
        }
        GameEvents.usedBlock.listen { at ->
            clicked = at
            take(at) { used(it) }
        }
        Chats.heard.listen { line -> if (SEARCHED.matches(line.plain)) clicked?.let { at -> take(at) { opened(it) } } }
        packet<ClientboundBlockEventPacket> {
            val isOpening = it.block is ChestBlock && it.b0 == 1 && it.b1 > 0
            if (isOpening) take(it.pos) { at -> opened(at) }
        }
        packet<ClientboundSoundPacket> {
            val isBat = it.sound.value() == SoundEvents.BAT_DEATH && it.volume == SECRET_BAT
            if (isBat) take(BlockPos.containing(it.x, it.y, it.z)) { at -> died(at) }
        }
        packet<ClientboundTakeItemEntityPacket> {
            items.remove(it.itemId)?.let { at -> take(at) { own -> picked(own) } }
        }
    }

    fun forget() {
        hunts.clear()
        items.clear()
        here = null
        clicked = null
        clear()
    }

    private fun clear() {
        way.forget()
        row = null
        marks = emptyList()
        charge = null
    }

    /** What is taken in any room where you have been, by you or by others. */
    private fun take(at: BlockPos, how: SecretHunt.(BlockPos) -> List<Int>) {
        val cell = RoomCell.of(at.x, at.z)
        val (room, hunt) = hunts.entries.firstOrNull { cell in it.key.cells } ?: return
        tell(room, hunt.how(room.own(at)))
    }

    private fun tell(room: DungeonRoom, taken: List<Int>) {
        val name = room.plan.odin ?: return
        for (number in taken) Finds.seen.send(Fact("dungeon", "secret", "$name/$number", 1))
    }

    fun tick(game: Minecraft, tools: Tools, isOn: Boolean) {
        val room = here.takeIf { isOn }
        val hunt = hunts[room]
        val level = game.level
        val player = game.player
        if (room == null || hunt == null || level == null || player == null) return clear()
        if (tools != this.tools) {
            this.tools = tools
            hunt.retry()
            way.forget()
        }
        if (player.tickCount % OFTEN == 0) look(level, room, hunt)
        val feet = room.own(player.blockPosition())
        val number = hunt.next(feet) ?: return clear()
        val goal = room.place(
            hunt
                .steps(number)
                .first()
                .second.at,
        )
        way.tick(game, goal, FAR, tools)
        way.route?.let { if (it.end == null) hunt.block(number, it.needs) else hunt.retry(number) }
        if (hunt.next(feet) == number) show(level, room, hunt, number)
    }

    /** What lies there or has changed at a place that is known. */
    private fun look(level: ClientLevel, room: DungeonRoom, hunt: SecretHunt) {
        for (mark in hunt.blocks) {
            val at = room.place(mark.at)
            if (!level.isLoaded(at)) continue
            val state = level.getBlockState(at)
            val isOn = state.getValueOrElse(BlockStateProperties.POWERED, false)
            tell(room, hunt.look(mark, state.isAir, isOn))
        }
        for (thing in level.entitiesForRendering()) {
            if (thing !is ItemEntity || thing.id in items) continue
            if (ITEMS.containsMatchIn(thing.item.hoverName.plain)) items[thing.id] = thing.blockPosition()
        }
    }

    private fun show(level: ClientLevel, room: DungeonRoom, hunt: SecretHunt, number: Int) {
        val steps = hunt.steps(number)
        val isRow = hunt.secrets.steps(number).size > 1
        val route = way.route
        val words = when {
            hunt.isBlocked(number) -> {
                listOf(hunt.needs(number)?.let { "Needs ${it.tool}" } ?: "No way yet")
            }

            route == null -> {
                emptyList()
            }

            else -> {
                (route.hops.values.map { it.word } + listOfNotNull("Break".takeIf { route.breaks.isNotEmpty() }))
                    .distinct()
            }
        } + steps.map { it.second.task.word }
        row = "§e${words.first()}" + words.drop(1).joinToString("") { " §8> §7$it" }
        marks = steps.mapIndexed { i, (place, mark) ->
            val word = if (i == 0) mark.task.now else mark.task.word
            Waypoint(
                if (isRow) "$place $word" else word,
                room.place(mark.at),
                if (i == 0) Theme.yellow else Theme.quiet,
            )
        } + (hunt.open - number).flatMap { other -> hunt.steps(other).takeLast(1) }.map { (_, mark) ->
            Waypoint(mark.task.word, room.place(mark.at), Theme.quiet, isOneOfMany = true).apply { isSilent = true }
        }
        if (hasLine) marks.first().line = SecretDrawing.end(way)
        val first = steps.first().second
        charge = if (first.task == Task.SUPERBOOM) charge(level, room.place(first.at)) else null
    }

    /** The free block in front of the wall, on the side from which you come. */
    private fun charge(level: ClientLevel, wall: BlockPos): BlockPos? {
        val end = way.route?.points?.lastOrNull() ?: return null
        return Direction.entries
            .map(wall::relative)
            .filter { level.getBlockState(it).getCollisionShape(level, it).isEmpty }
            .minByOrNull { it.distToCenterSqr(end.add(0.0, 1.0, 0.0)) }
    }

    fun draw(brush: Brush, hasMarks: Boolean) {
        if (hasLine) SecretDrawing.way(brush, way)
        if (hasMarks) charge?.let { SecretDrawing.charge(brush, it) }
    }

    private companion object {
        /** So loud is only a bat that is a secret; from `EventDispatcher` of Odin (BSD-3-Clause). */
        const val SECRET_BAT = 0.1f

        /** Blocks of the line that you see, and ticks between two looks at the places. */
        const val FAR = 64

        /** There [PuzzleRooms] says what to do. */
        const val PUZZLE = "puzzle"
        const val OFTEN = 5
        val SEARCHED by HypixelValues.pattern("dungeon.searched")
        val ITEMS by HypixelValues.pattern("dungeon.secret_items")
    }
}
