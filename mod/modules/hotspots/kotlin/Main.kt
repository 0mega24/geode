package dev.omega24.geode.module.hotspots

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.Mobs.mobs
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.WorldDrawing.scenery
import dev.omega24.geode.game.skyId
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.DustParticleOptions
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.world.phys.Vec3
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** A place in the water or lava with a bonus, under the text `HOTSPOT`. */
private class Hotspot(val id: Int, val at: Vec3) {
    val edge = Edge()

    /** Such as `+2 Double Hook Chance`; the text right below. */
    var bonus = ""

    /** The height of the last spark on the edge, which is that of the water. */
    var level = at.y
    private var drawn = 0.0
    private var points = emptyList<Vec3>()

    fun has(place: Vec3) = edge.radius?.let { hypot(place.x - at.x, place.z - at.z) <= it } == true

    /** Made once for each size. */
    fun ring(): List<Vec3> {
        val radius = edge.radius ?: return emptyList()
        if (abs(radius - drawn) > 0.05) {
            drawn = radius
            points = (0..PARTS).map {
                val turn = 2 * PI * it / PARTS
                Vec3(at.x + radius * cos(turn), level + LIFT, at.z + radius * sin(turn))
            }
        }
        return points
    }

    private companion object {
        const val PARTS = 48
        const val LIFT = 0.1
    }
}

/** The edge of a hotspot, the place that a radar points to, and a line to share one. */
class Main : Module() {
    override val title = "Fishing hotspots"
    override val help = "The ring is green while your bobber is inside"

    private var spots = emptyMap<Int, Hotspot>()
    private val curve = Curve()
    private var used = 0L
    private var spark = 0L
    private var marked: Waypoint? = null
    private val lastFished = LastFished()

    override fun Scope.start() {
        val ring by setting("ring", "Ring", "pink", COLOR)
        val width by setting("width", "Line width", 10, Kind.Number(1..20))
        val radar by switch("radar", "Waypoint from the Hotspot Radar")
        val key by setting("share", "Share nearest hotspot key", "", Kind.Key)
        val gone by switch("gone", "Tell when your hotspot is gone")
        mobs {
            look()
            aim()
            val player = Minecraft.getInstance().player ?: return@mobs
            val now = Dates.now()
            player.fishing?.position()?.let { hook -> spots.values.firstOrNull { it.has(hook) } }?.let {
                lastFished.see(it.id, it.at, now)
            }
            if (lastFished.isGone(spots.keys, player.position(), now) && gone) Chats.tell("§7Your hotspot is gone")
        }
        GameEvents.world.listen { clear() }
        onStop(::clear)
        GameEvents.used.listen { slot ->
            val stack = Minecraft
                .getInstance()
                .player
                ?.inventory
                ?.getItem(slot) ?: return@listen
            if (stack.skyId != RADAR) return@listen
            val now = Dates.now()
            // A second click while the sparks still fly would take the rest of their curve for a new one.
            if (now - spark < STILL) return@listen
            curve.clear()
            used = now
        }
        GameEvents.packet.listen { packet ->
            if (packet !is ClientboundLevelParticlesPacket || !Boards.place.inSkyBlock) return@listen
            if (spots.isNotEmpty()) widen(packet)
            if (radar && Dates.now() - used < FLIGHT) follow(packet)
        }
        scenery {
            val color = Theme.named(ring) ?: return@scenery
            val hook = game.player?.fishing?.position()
            for (spot in spots.values) {
                val isIn = hook != null && spot.has(hook)
                draw(spot, if (isIn) Theme.green else color, width.toFloat())
            }
        }
        GameEvents.key.listen {
            if (key.isEmpty() || it != key || !Boards.place.inSkyBlock) return@listen
            GameEvents.takeKey()
            Chats.tell(share())
        }
        command("hotspot", "writes the nearest fishing hotspot in the chat; you send it") { share() }
    }

    private fun clear() {
        spots = emptyMap()
        lastFished.forget()
        curve.clear()
        used = 0
    }

    private fun look() {
        spots = Mobs.stands
            .filter { (_, text) -> NAME.matches(text.plain()) }
            .associate { (stand, _) ->
                val spot = spots[stand.id] ?: Hotspot(stand.id, stand.position())
                spot.bonus = Mobs.stands
                    .filter { (other, text) -> other !== stand && BONUS.containsMatchIn(text.plain()) }
                    .minByOrNull { (other, _) -> other.distanceToSqr(stand) }
                    ?.takeIf { (other, _) -> other.distanceTo(stand) < BELOW }
                    ?.second
                    ?.plain()
                    .orEmpty()
                stand.id to spot
            }
    }

    private fun widen(packet: ClientboundLevelParticlesPacket) {
        val type = packet.particle().type
        if (type == ParticleTypes.FISHING || type == ParticleTypes.BUBBLE || type == ParticleTypes.SPLASH) return
        for (spot in spots.values) {
            val away = hypot(packet.x() - spot.at.x, packet.z() - spot.at.z)
            if (away !in NARROW..WIDE || abs(packet.y() - spot.at.y) > HIGH) continue
            val before = spot.edge.radius
            spot.edge.add(away, isOfEdge(packet))
            if (before == null) spot.level = packet.y()
        }
    }

    /** Pink dust over water, still smoke over lava; the numbers are from HotspotFeature of CaribouStonks. */
    private fun isOfEdge(packet: ClientboundLevelParticlesPacket): Boolean {
        val spark = packet.particle()
        return if (spark is DustParticleOptions) {
            packet.count() == 0 && spark.scale == 1f && EDGE.matches(spark.color.hex)
        } else {
            spark.type == ParticleTypes.SMOKE && packet.count() == 5 && packet.xMaxSpeed() == 0f
        }
    }

    /** The place that the radar gives is worked out. Once the text is in sight, the way leads there. */
    private fun aim() {
        val goal = marked?.takeIf { it === Waypoints.goal } ?: return
        val spot = spots.values.minByOrNull { it.at.distanceToSqr(goal.middle) } ?: return
        val at = BlockPos.containing(spot.at)
        if (at != goal.at && spot.at.closerThan(goal.middle, BESIDE)) mark(at)
    }

    private fun mark(at: BlockPos) {
        marked = Waypoints.mark("Hotspot", at, color = Theme.pink, untilThere = true)
    }

    /** The sparks are single flames that stand still, as in FishingHotspotRadar of SkyHanni (LGPL-2.1). */
    private fun follow(packet: ClientboundLevelParticlesPacket) {
        if (packet.particle().type != ParticleTypes.FLAME || packet.count() != 1 || packet.xMaxSpeed() != 0f) return
        spark = Dates.now()
        if (!curve.add(packet.x(), packet.y(), packet.z())) return
        val (x, y, z) = curve.end() ?: return
        val player = Minecraft.getInstance().player ?: return
        // A few points can give any place; one far outside of the island is wrong.
        if (player.distanceToSqr(x, y, z) > FARTHEST * FARTHEST) return
        mark(BlockPos.containing(x, y, z))
    }

    private fun Brush.draw(spot: Hotspot, color: Int, width: Float) {
        val ring = spot.ring()
        for (i in 1..ring.lastIndex) line(ring[i - 1], ring[i], color, width)
    }

    private fun share(): String {
        val game = Minecraft.getInstance()
        val player = game.player ?: return ""
        val spot = spots.values.minByOrNull { player.distanceToSqr(it.at) } ?: return "§cNo hotspot in sight"
        val at = BlockPos.containing(spot.at)
        // The signs of Hypixel's own font are not for a chat line.
        val bonus = spot.bonus.filter { it.code in ' '.code..'~'.code }.trim()
        game.schedule { Chats.write("x: ${at.x}, y: ${at.y}, z: ${at.z} Hotspot $bonus".trim()) }
        return "§7Enter sends it"
    }

    private fun String.plain() = replace(CODE, "").trim()

    private companion object {
        const val RADAR = "HOTSPOT_RADAR"
        val COLOR = Kind.Choice(Theme.names + "off")
        val NAME by HypixelValues.pattern("fishing.hotspot")
        val BONUS by HypixelValues.pattern("fishing.hotspot_bonus")
        val CODE = Regex("§.")

        /** Milliseconds in which the sparks of one use fly, and without a spark until the next use counts. */
        const val FLIGHT = 1_000L
        const val STILL = 200L

        /** Blocks: from the text to the bonus, how wide a hotspot can be, how far its water is, and to its goal. */
        const val BELOW = 1.5
        const val NARROW = 1.5
        const val WIDE = 8.0
        const val HIGH = 5.0
        const val FARTHEST = 600.0
        const val BESIDE = 15.0
        val EDGE by HypixelValues.pattern("fishing.edge_color")
        val Vector3f.hex get() = listOf(x, y, z).joinToString("") { "%02x".format((it * 255).roundToInt()) }
    }
}
