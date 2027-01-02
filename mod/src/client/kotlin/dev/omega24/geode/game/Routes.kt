package dev.omega24.geode.game

import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.log
import dev.omega24.geode.data.Cell
import dev.omega24.geode.data.Graph
import dev.omega24.geode.data.Ground
import dev.omega24.geode.data.Hop
import dev.omega24.geode.data.NamedSpot
import dev.omega24.geode.data.Pathfinder
import dev.omega24.geode.data.Tools
import dev.omega24.geode.data.Walk
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.tags.BlockTags
import net.minecraft.tags.FluidTags
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.block.DoorBlock
import net.minecraft.world.level.block.FenceGateBlock
import net.minecraft.world.level.block.StairBlock
import net.minecraft.world.level.block.TrapDoorBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.LevelChunk
import net.minecraft.world.level.chunk.status.ChunkStatus
import net.minecraft.world.phys.Vec3
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors

/**
 * A line to follow. [left] is the length of the whole way, [isWhole] whether [points] go to its end. [end] is the middle
 * of the block that it leads to, when a way on foot ends at it.
 */
class Route(val points: List<Vec3>, val left: Float, val isWhole: Boolean, val end: Vec3? = null) {
    /** With [Tools]: the pieces that you jump, by the point where you land, and the blocks to break. */
    var hops = emptyMap<Int, Hop>()
        private set
    var breaks = emptyList<BlockPos>()
        private set

    /** Without an [end]: the tool that is off and would lead there; null when none does. */
    var needs: Hop? = null
        private set

    companion object {
        fun of(walk: Walk, end: Vec3?, needs: Hop? = null) = Route(walk.points, walk.length, true, end).apply {
            hops = walk.hops
            breaks = walk.breaks
            this.needs = needs
        }
    }
}

/**
 * The way from you to a place: over the map of the island where there is one, and over the blocks around you
 * for each piece of it. It is only a picture; nothing here moves you.
 */
object Routes {
    /** The map of this island; null while it loads and where there is none. */
    var graph: Graph? = null
        private set

    /** The name of that map. */
    var map: String? = null
        private set
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "Geode routes").apply { isDaemon = true } }

    /** The known places of this island, all or with this tag, such as `npc` or `fairy_soul`. */
    fun spots(tag: String? = null): List<NamedSpot> = graph?.spots.orEmpty().filter { tag == null || tag in it.tags }

    /** Where most ways start and end: how far each known place is from here on foot. */
    fun distances(from: Vec3): FloatArray? = graph?.let { it.from(it.nearest(from, 1).firstOrNull() ?: return null) }

    fun stop() = worker.shutdown()

    internal fun start(scope: Scope) = with(scope) {
        Boards.placeChanged.listen { load(fileOf(it)) }
    }

    /** The sidebar tells the tunnels from the Dwarven Mines, as in SkyHanni (LGPL-2.1). */
    fun fileOf(place: Location) = if (place.area in IN_TUNNELS) TUNNELS else MAPS[place.island]

    private fun load(file: String?) {
        if (file == map) return
        map = file
        graph = null
        if (file == null) return
        CompletableFuture
            .supplyAsync({ Perf.work("Loading map $file") { read(file) } }, worker)
            .whenCompleteAsync({ found: Graph?, error: Throwable? ->
                if (error != null) log.error("The map {} could not be read", file, error)
                if (map == file) graph = found
            }, Minecraft.getInstance())
    }

    fun read(file: String): Graph =
        Routes::class.java
            .getResourceAsStream("/assets/geode/routes/$file.json")!!
            .bufferedReader()
            .use(Graph::read)

    /** Looks for the way beside the game and hands it over in the game. [ahead] blocks of it are worked out. */
    fun find(level: ClientLevel, from: Vec3, to: BlockPos, ahead: Int, done: (Route?) -> Unit) {
        val graph = graph
        beside(done) { find(Pathfinder(Blocks(level)), graph, from, to, ahead) }
    }

    /** The same over the blocks alone, and the way may need [tools]. */
    fun find(level: ClientLevel, from: Vec3, to: BlockPos, tools: Tools, done: (Route?) -> Unit) =
        beside(done) { find(Pathfinder(Blocks(level)), from, to, tools) }

    private fun beside(done: (Route?) -> Unit, find: () -> Route?) {
        CompletableFuture
            .supplyAsync(find, worker)
            .whenCompleteAsync({ route: Route?, error: Throwable? ->
                if (error != null) log.error("No way found", error)
                done(route)
            }, Minecraft.getInstance())
    }

    /**
     * On foot where that leads there, else with the [tools] that you have. When they do not do it either, it goes on foot
     * as far as it can and names the tool that would.
     */
    fun find(steps: Pathfinder, from: Vec3, to: BlockPos, tools: Tools): Route? {
        val feet = BlockPos.containing(from.add(0.0, 0.01, 0.0))

        fun way(with: Tools) = steps.find(feet, to, if (with == Tools.NONE) MOST else HARDER, with)

        val walk = way(Tools.NONE) ?: return null
        if (steps.leads(walk, to)) return Route.of(walk, to.middle)
        if (tools != Tools.NONE) {
            way(tools)?.takeIf { steps.leads(it, to) }?.let { return Route.of(it, to.middle) }
        }
        val needs = Hop.entries.firstOrNull { hop ->
            val more = tools + hop
            more != tools && way(more)?.let { steps.leads(it, to) } == true
        }
        return Route.of(walk, null, needs)
    }

    /** [from] is where your feet are. */
    fun find(steps: Pathfinder, graph: Graph?, from: Vec3, to: BlockPos, ahead: Int): Route? {
        val feet = BlockPos.containing(from.add(0.0, 0.01, 0.0))
        val target = Vec3.atBottomCenterOf(to)
        val isNear = from.distanceTo(target) <= NEAR
        val direct = if (isNear || graph == null) steps.find(feet, to, if (isNear) MOST else FAR) else null
        if (direct != null && steps.leads(direct, to)) return Route(direct.points, direct.length, true, to.middle)
        val goal = graph?.nearest(target, 1)?.firstOrNull()
        if (graph == null || goal == null) {
            val points = direct?.points.orEmpty().ifEmpty { listOf(from) }
            return Route(points + target, direct?.length.or0() + points.last().distanceTo(target).toFloat(), true)
        }

        val way = graph.to(goal)
        val eyes = from.add(0.0, 1.62, 0.0)
        val starts = graph
            .nearest(eyes, AROUND)
            .filter { way.left[it] < Float.MAX_VALUE }
            .sortedBy {
                way.left[it] + graph.spots[it]
                    .at.middle
                    .distanceTo(eyes)
            }.take(TRIES)
        // The nearest place may be behind a wall or on another floor, so the walk there counts.
        val (start, first) = starts
            .map { it to steps.find(feet, ground(graph.spots[it]), SHORT) }
            .filter { it.second?.reached == true }
            .minByOrNull { it.second!!.length + way.left[it.first] }
            ?: ((starts.firstOrNull() ?: return null) to null)
        val line = RouteLine(steps, from)
        if (first != null) line.add(first) else line.add(stand(graph.spots[start]))
        for ((a, b) in way.from(start).zipWithNext()) {
            val here = graph.spots[a]
            val next = graph.spots[b]
            // A pad takes you there, so there is nothing to follow until you stand at its other end.
            if (line.length > ahead || (PAD in here.tags && PAD in next.tags)) return line.route(way.left[a], false)
            line.add(steps.find(ground(here), ground(next), SHORT)?.takeIf { it.reached }, stand(next))
        }
        val last = graph.spots[goal]
            .at.middle
            .distanceTo(to.middle)
        if (last <= REACH) return line.route(0f, true, to.middle)
        val walk = steps.find(ground(graph.spots[goal]), to, MOST)
        if (walk == null || !steps.leads(walk, to)) {
            line.add(walk, target)
            return line.route(0f, true)
        }
        line.add(walk)
        return line.route(0f, true, to.middle)
    }

    /** Puts the walks from one place of the map to the next together, with no bend at a place where none is needed. */
    private class RouteLine(private val steps: Pathfinder, from: Vec3) {
        private val points = arrayListOf(from)
        private val places = ArrayList<BlockPos>()

        /** About how long it is so far. */
        var length = 0f
            private set

        fun add(walk: Walk) {
            if (places.isNotEmpty() && places.last() != walk.places.first()) flush()
            places += if (places.isEmpty()) walk.places else walk.places.drop(1)
            length += walk.length
        }

        /** Where no way over the blocks is found it is a straight piece. */
        fun add(end: Vec3) {
            flush()
            length += points.last().distanceTo(end).toFloat()
            points += end
        }

        fun add(walk: Walk?, end: Vec3) {
            if (walk != null) add(walk)
            if (walk == null || walk.points.last().distanceTo(end) > REACH) add(end)
        }

        private fun flush() {
            if (places.isEmpty()) return
            val line = steps.line(places)
            // You stand at its start already.
            if (points.size == 1) points[0] = line[0]
            points += line.drop(1)
            places.clear()
        }

        fun route(rest: Float, isWhole: Boolean, end: Vec3? = null): Route {
            flush()
            return Route(points, points.zipWithNext { a, b -> a.distanceTo(b) }.sum().toFloat() + rest, isWhole, end)
        }
    }

    private val BlockPos.middle get() = Vec3.atCenterOf(this)

    private fun Float?.or0() = this ?: 0f

    /** The maps have the block of the eyes. */
    private fun ground(spot: NamedSpot) = spot.at.below()

    private fun stand(spot: NamedSpot) = Vec3.atBottomCenterOf(spot.at.below())

    private const val PAD = "teleport_pad"
    private const val NEAR = 48.0
    private const val REACH = 2.5
    private const val AROUND = 8
    private const val TRIES = 3
    private const val MOST = 40_000
    private const val FAR = 20_000

    /** With tools each place has many more that it leads to. */
    private const val HARDER = 15_000
    private const val SHORT = 6_000

    /** The map of the Glacite Tunnels, which the tab list calls Dwarven Mines too. */
    const val TUNNELS = "glacite_tunnels"
    private val IN_TUNNELS =
        setOf("Glacite Tunnels", "Dwarven Base Camp", "Great Glacite Lake", "Fossil Research Center")

    /** What the tab list calls an island, and its map. */
    val MAPS = mapOf(
        "Hub" to "hub",
        "The Farming Islands" to "the_farming_islands",
        "The Park" to "the_park",
        "Moonglade Marsh" to "galatea",
        "Galatea" to "galatea",
        "Golemforge" to "gold_mines",
        "Gold Mine" to "gold_mines",
        "Deep Caverns" to "deep_caverns",
        "Dwarven Mines" to "dwarven_mines",
        "Crystal Hollows" to "crystal_hollows",
        "Spider's Den" to "spider_den",
        "The End" to "the_end",
        "Crimson Isle" to "crimson_isle",
        "Dungeon Hub" to "dungeon_hub",
        "Jerry's Workshop" to "winter",
        "The Rift" to "the_rift",
        "Backwater Bayou" to "backwater_bayou",
        "Lotus Atoll" to "lotus_atoll",
        "Torrhus Canyon" to "torrhus_canyon",
        "Critter Safari" to "safari",
    )
}

/** The loaded blocks, read beside the game: chunks are made to be read while the game changes them. */
class Blocks(private val level: ClientLevel) : Ground {
    private val chunks = Long2ObjectOpenHashMap<LevelChunk?>()
    private val cells = Reference2IntOpenHashMap<BlockState>().apply { defaultReturnValue(-1) }
    private val at = BlockPos.MutableBlockPos()

    override fun at(x: Int, y: Int, z: Int): Int {
        val key = ChunkPos.pack(x shr 4, z shr 4)
        val chunk = chunks.get(key) ?: run {
            if (chunks.containsKey(key)) return Cell.NEVER
            level.chunkSource.getChunk(x shr 4, z shr 4, ChunkStatus.FULL, false).also { chunks.put(key, it) }
                ?: return Cell.NEVER
        }
        val state = chunk.getBlockState(at.set(x, y, z))
        val known = cells.getInt(state)
        if (known >= 0) return known
        return read(state).also { if (!state.block.hasDynamicShape()) cells.put(state, it) }
    }

    private fun read(state: BlockState): Int {
        val fluid = state.fluidState
        if (fluid.`is`(FluidTags.LAVA)) return Cell.NEVER
        val block = state.block
        if (state.`is`(BlockTags.CLIMBABLE)) return Cell.CLIMB
        // You can open these by hand.
        if (block is FenceGateBlock || (block is DoorBlock && block.type().canOpenByHand())) return Cell.AIR
        if (block is TrapDoorBlock && state.getValue(TrapDoorBlock.OPEN)) return Cell.AIR
        val shape = state.getCollisionShape(level, at)
        val water = if (fluid.`is`(FluidTags.WATER)) Cell.WATER else 0
        if (shape.isEmpty) return water
        return Cell.solid(
            shape.min(Direction.Axis.Y).coerceIn(0.0, 1.0),
            shape.max(Direction.Axis.Y).coerceIn(0.0, 2.0),
        ) or
            water or
            (if (block is StairBlock) Cell.STAIRS else 0) or
            (if (state.hasBlockEntity() || state.getDestroySpeed(level, at) < 0) Cell.HARD else 0)
    }
}
