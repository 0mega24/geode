package dev.omega24.geode.module.paths

import dev.omega24.geode.data.NamedSpot
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.TabList
import dev.omega24.geode.game.VisibleBlocks
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.Waypoints
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.block.BeaconBeamBlock
import net.minecraft.world.level.block.state.BlockState

/** Where a commission can be done: at a vein in sight, or the known place whose name stands in the commission. */
object Work {
    val CODES = Regex("§.")

    /** The Crystal Hollows are made anew each time, so its map knows no places for them. */
    val MAPS = setOf("dwarven_mines", Routes.TUNNELS)

    /**
     * The colour of the glass of each gem. By name, because the game has no other word for it;
     * from OreBlock of SkyHanni (LGPL-2.1).
     */
    private val GEMS = mapOf(
        "Ruby" to DyeColor.RED,
        "Amber" to DyeColor.ORANGE,
        "Sapphire" to DyeColor.LIGHT_BLUE,
        "Jade" to DyeColor.LIME,
        "Amethyst" to DyeColor.PURPLE,
        "Topaz" to DyeColor.YELLOW,
        "Onyx" to DyeColor.BLACK,
        "Aquamarine" to DyeColor.BLUE,
        "Citrine" to DyeColor.BROWN,
        "Peridot" to DyeColor.GREEN,
    )

    /** Blocks: how far a vein is looked for, how many of the nearest are looked at, and how far two veins are apart. */
    private const val FAR = 40
    private const val MOST = 200
    private const val APART = 8.0
    private const val OFTEN = 20

    /** Where the way led to, and where you just finished one: the next one is not there. */
    private val been = ArrayList<BlockPos>()

    /** The place of the map that the way leads to for a gem, and the commission. */
    private var place: Pair<Waypoint, TabList.Commission>? = null
    private var vein: Waypoint? = null

    /** Another world has other veins. */
    fun forget() {
        been.clear()
        place = null
        vein = null
    }

    /** You finished one here, so its vein is mined. */
    fun finished() {
        been += Minecraft.getInstance().player?.blockPosition() ?: return
    }

    /** Whether you can mine the vein that the way leads to. */
    fun isThere(player: Player) =
        vein != null && vein === Waypoints.goal && player.isWithinBlockInteractionRange(vein!!.at, 0.0)

    /** On the way to a place of the map, a vein that comes in sight is nearer. */
    fun tick(player: Player) {
        val (goal, work) = place ?: return
        if (player.tickCount % OFTEN != 0 || goal !== Waypoints.goal) return
        // The place itself is no reason to pass by its own vein.
        val found = seen(listOf(work), been.dropLast(1)) ?: return
        markVein(found.first, work)
    }

    /** The gem that this commission wants, such as `Amber`. */
    fun gem(commission: String) = GEMS.keys.firstOrNull { "$it Gemstone" in commission }

    /** The nearest one that is not where you have been. After all of them it starts again, but not with the last one. */
    fun <T> pick(all: List<T>, been: List<BlockPos>, at: (T) -> BlockPos): T? =
        listOf(been, been.takeLast(1), emptyList()).firstNotNullOfOrNull { left ->
            all.firstOrNull { isNew(at(it), left) }
        }

    private fun isNew(at: BlockPos, been: List<BlockPos>) = been.none { it.closerThan(at, APART) }

    private fun seen(open: List<TabList.Commission>, been: List<BlockPos>): Pair<BlockPos, TabList.Commission>? {
        val game = Minecraft.getInstance()
        val level = game.level ?: return null
        val player = game.player ?: return null
        val wanted = open.mapNotNull { work -> gem(work.name)?.let { GEMS.getValue(it) to work } }.toMap()
        if (Routes.map != Routes.TUNNELS || wanted.isEmpty()) return null
        val here = player.blockPosition()

        fun color(state: BlockState) = (state.block as? BeaconBeamBlock)?.color
        return VisibleBlocks
            .near(level, here, FAR) { color(it) in wanted }
            .filter { isNew(it, been) }
            .sortedBy(here::distSqr)
            .take(MOST)
            .firstOrNull { VisibleBlocks.isSeen(level, player, it) }
            ?.let { it to wanted.getValue(color(level.getBlockState(it))!!) }
    }

    /**
     * The longest name says the most: `Goblin Raid` and not `Goblin`. It has to be the first word too, because a
     * `Golden Goblin` is not where the goblins are. People are no place to mine, and a raid is each time elsewhere.
     */
    fun spots(commission: String, all: List<NamedSpot>): List<NamedSpot> {
        val fitting = all.filter { spot ->
            val name = spot.name.replace(CODES, "")
            name.length > 3 && "npc" !in spot.tags && " $name " in " $commission "
        }
        val longest = fitting.maxOfOrNull { it.name.replace(CODES, "").length }
        return fitting.filter { spot ->
            val name = spot.name.replace(CODES, "")
            name.length == longest && commission.startsWith("$name ") && "dev" !in spot.tags
        }
    }

    /**
     * Marks a vein in sight or else the nearest place on foot for one that is open, or an emissary when one is
     * ready and none is open. Each time it is another one.
     */
    fun next(typed: String): String {
        if (Routes.map !in MAPS) return "§cOnly in the Dwarven Mines and the Glacite Tunnels"
        val feet = Minecraft.getInstance().player?.position() ?: return "§cYou are nowhere"
        val all = ScreenTextReader.tab.commissions.filter { it.name.contains(typed, ignoreCase = true) }
        if (all.isEmpty()) return "§cNo such commission in the tab list"
        val (done, open) = all.partition { it.percent >= 100 }
        val spots = Routes.spots()
        val far = Routes.distances(feet) ?: return "§7The map is not ready yet"

        seen(open, been)?.let { (at, work) -> return markVein(at, work) }
        val places = open
            .flatMap { work -> spots(work.name, spots).map { work to it } }
            .sortedBy { (_, spot) -> far[spots.indexOf(spot)] }
        val found = pick(places, been) { (_, spot) -> spot.at }
        if (found != null) {
            // All were shown once, so it starts again.
            if (!isNew(found.second.at, been)) been.subList(0, been.size - 1).clear()
            been += found.second.at
            val answer = mark(found.second, found.first)
            place = Waypoints.goal?.takeIf { gem(found.first.name) != null }?.let { it to found.first }
            return answer
        }
        if (done.isEmpty()) return "§7No known place for §f${open.joinToString { it.name }}"
        return toNearest(emissaries(done, spots), far) ?: "§7No emissary on this map"
    }

    fun toEmissary(): String {
        val work = ScreenTextReader.tab.commissions
        if (work.none { it.percent >= 100 }) return "§7No commission is done"
        val far = Minecraft.getInstance().player?.let { Routes.distances(it.position()) }
        return toNearest(emissaries(work, Routes.spots()), far ?: return "§7The map is not ready yet")
            ?: "§7No emissary on this map"
    }

    /** Where you can claim what is done: nowhere while nothing is. */
    fun emissaries(work: List<TabList.Commission>, spots: List<NamedSpot>) =
        if (work.none { it.percent >= 100 }) emptyList() else spots.filter { "mines_emissary" in it.tags }

    /** Marks the emissary with the shortest way on foot; null without one. */
    fun toNearest(emissaries: List<NamedSpot>, far: FloatArray): String? {
        val spots = Routes.spots()
        return emissaries.minByOrNull { far[spots.indexOf(it)] }?.let { mark(it, null) }
    }

    private fun markVein(at: BlockPos, work: TabList.Commission): String {
        been += at
        place = null
        val name = "${gem(work.name)} Gemstone"
        vein = Waypoints.mark(name, at, where = Boards.place.island, untilThere = true)
        return "§7To §f$name§7 in sight for §f${work.name}"
    }

    private fun mark(spot: NamedSpot, work: TabList.Commission?): String {
        val name = spot.name.replace(CODES, "")
        Waypoints.mark(name, spot.at.below(), where = Boards.place.island, untilThere = true)
        return if (work == null) "§7To §f$name§7 to claim" else "§7To §f$name §7for §f${work.name}"
    }
}
