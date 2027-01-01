package dev.omega24.geode.module.nucleus

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.Mobs.mobs
import dev.omega24.geode.game.PlayerChat
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.Waypoints.waypoints
import dev.omega24.geode.game.Weight
import dev.omega24.geode.game.plain
import dev.omega24.geode.game.skyId
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.show
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.monster.cubemob.MagmaCube
import net.minecraft.world.phys.Vec3

/** Works out where to go from what the tools of the Crystal Hollows tell you. */
class Main : Module() {
    override val title = "Crystal Nucleus"
    override val onByDefault get() = false

    private val detector = Detector()
    private val compass = Compass()
    private val runs = Runs()
    private val places = Places()
    private var middle: BlockPos? = null
    private var signs = emptyList<Waypoint>()

    /** After a treasure the action bar still has the old distance for a moment. */
    private var quietUntil = 0L
    private var hint = ""

    override fun Scope.start() {
        val metal by switch("detector", "Metal detector treasure")
        val wish by switch("compass", "Wishing Compass target")
        val tips by switch("tips", "Compass tips")
        places()
        var before = Vec3.ZERO
        var still = 0
        GameEvents.tick.listen { game ->
            val at = game.player?.position() ?: return@listen
            still = if (at == before) still + 1 else 0
            before = at
            if (wish && tips) hint(game.player ?: return@listen)
        }
        ScreenTextReader.actionBarChanged.listen { bar ->
            if (!metal || still < STILL || Dates.now() < quietUntil ||
                Boards.place.area != "Mines of Divan"
            ) {
                return@listen
            }
            val metres = (bar.notes + bar.rest).firstNotNullOfOrNull { TREASURE.find(it) } ?: return@listen
            detector.measure(before, metres.groupValues[1].toDouble(), middle ?: middle() ?: return@listen)
            show()
            if (detector.misses == 2) Chats.tell("§eGeode does not know this place. Go where the metres get fewer")
        }
        Chats.heard.listen { message ->
            if (message.plain.startsWith("You found ")) {
                forget()
                quietUntil = Dates.now() + QUIET
            }
            runs.read(message.plain, message.coded, Minecraft.getInstance().user.name)
            if (message.plain == "The Wishing Compass can't seem to locate anything!") compass.clear()
        }
        GameEvents.used.listen { slot ->
            val player = Minecraft.getInstance().player ?: return@listen
            val isCompass = player.inventory.getItem(slot).skyId == COMPASS
            if (wish && isCompass && Boards.place.island == HollowsMap.HOLLOWS) compass.use(player.eyePosition)
        }
        GameEvents.packet.listen { packet ->
            if (packet is ClientboundLevelParticlesPacket && packet.particle().type == ParticleTypes.HAPPY_VILLAGER) {
                tell(compass.particle(Vec3(packet.x(), packet.y(), packet.z())))
            }
        }
        GameEvents.world.listen {
            middle = null
            compass.clear()
            runs.close()
            forget()
        }
        waypoints { signs }
        command("runs", "your runs of the Crystal Nucleus and what they gave") { runs.list() }
    }

    private fun Scope.places() {
        val map by switch("map", "Map of the Hollows", false)
        val shows by switch("places", "Signs at places you found")

        fun feet() = Minecraft.getInstance().player?.blockPosition()
        Boards.settled.listen { if (it.island == HollowsMap.HOLLOWS) places.enter(it.area, feet() ?: return@listen) }
        Chats.heard.listen { message ->
            if (Boards.place.island != HollowsMap.HOLLOWS) return@listen
            places.hear(message.plain, feet() ?: return@listen)
            PlayerChat.read(message.plain)?.let(places::told)
        }
        mobs { if (Boards.place.island == HollowsMap.HOLLOWS) look() }
        GameEvents.world.listen { places.clear() }
        onStop(places::clear)
        waypoints { if (shows) places.signs else emptyList() }
        show(HollowsMap({ map }, places))
    }

    /** Bal has no text of its own, but no other magma cube is as big; after MagmaCubeCompat of waypointer (GPL-3.0). */
    private fun look() {
        val me = Minecraft.getInstance().player ?: return
        for ((stand, text) in Mobs.stands) {
            places.see(text.plain, stand.blockPosition()) { me.hasLineOfSight(stand) }
        }
        me
            .level()
            .getEntitiesOfClass(MagmaCube::class.java, me.boundingBox.inflate(FAR)) { it.size > BIG }
            .forEach { places.see("Bal", it.blockPosition()) { Mobs.canSee(it) } }
    }

    /** Before you click: each use costs a compass. */
    private fun hint(me: LocalPlayer) {
        val isHeld = Boards.place.island == HollowsMap.HOLLOWS && me.mainHandItem.skyId == COMPASS
        val new = when {
            !isHeld -> ""
            Zone.of(me.eyePosition) == Zone.NUCLEUS -> "§eUse the compass outside of the nucleus"
            compass.isTooNear(me.eyePosition) -> "§eWalk 8 blocks to the side before the next use"
            compass.isWaiting -> "§aFar enough for the next use"
            else -> ""
        }
        if (new != hint && new.isNotEmpty()) Alerts.raise(new, Weight.SMALL)
        hint = new
    }

    private fun forget() {
        detector.clear()
        signs = emptyList()
    }

    private fun show() {
        val spots = detector.spots
        signs = when {
            spots.size > MOST -> emptyList()
            spots.size == 1 -> listOf(Waypoint("Treasure", spots[0], Theme.title))
            else -> spots.map { Waypoint("Maybe", it, Theme.text) }
        }
    }

    /** The keepers stand at the same places around it in each world. */
    private fun middle(): BlockPos? = Minecraft
        .getInstance()
        .level
        ?.entitiesForRendering()
        ?.filterIsInstance<ArmorStand>()
        ?.firstNotNullOfOrNull { stand ->
            Detector.KEEPERS[stand.customName?.plain?.trim()]?.let { stand.blockPosition().offset(it) }
        }?.also { middle = it }

    private fun tell(answer: Compass.Answer) {
        when (answer) {
            Compass.Answer.NONE -> {}

            Compass.Answer.AGAIN -> {
                Chats.tell("§7Use it once more from another place, best 20 blocks to the side")
            }

            Compass.Answer.TOO_NEAR -> {
                Chats.tell("§eToo near to the first place. Walk to the side and use it again")
            }

            Compass.Answer.MISSED -> {
                Chats.tell("§eThe lines do not meet. Use it once more from another place")
            }

            Compass.Answer.FOUND -> {
                val me = Minecraft.getInstance().player ?: return
                val hasKey = me.inventory.any { KEY.matches(it.skyId) }
                val goal = compass.found ?: return
                val name = compass.zone.target(goal, Boards.tab.map { it.plain }, hasKey)
                val at = BlockPos.containing(if (name == Zone.TEMPLE) goal.add(Zone.TEMPLE_DOOR) else goal)
                Waypoints.mark(name, at)
                Chats.tell("§f$name §7is at §b${at.x} ${at.y} ${at.z}")
            }
        }
    }

    private companion object {
        val TREASURE by HypixelValues.pattern("action_bar.treasure")
        val KEY by HypixelValues.pattern("mining.jungle_key")
        const val STILL = 10
        const val MOST = 8
        const val QUIET = 1000L
        const val BIG = 10
        const val FAR = 128.0
        const val COMPASS = "WISHING_COMPASS"
    }
}
