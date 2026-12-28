package dev.omega24.geode.module.nucleus

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.Values
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.Waypoints.waypoints
import dev.omega24.geode.game.plain
import dev.omega24.geode.game.skyId
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.phys.Vec3

/** Works out where to go from what the tools of the Crystal Hollows tell you. */
class Main : Module() {
    override val page = Page.MINING
    override val title = "Crystal Nucleus"
    override val help = "Places from the metal detector and the Wishing Compass. You still walk and dig yourself"
    override val onByDefault get() = false

    private val detector = Detector()
    private val compass = Compass()
    private var middle: BlockPos? = null
    private var signs = emptyList<Waypoint>()

    override fun Scope.start() {
        val metal by switch("detector", "Where the treasure can be. Stand still for a moment to read it")
        val wish by switch("compass", "Where a Wishing Compass leads, after two uses")
        var before = Vec3.ZERO
        var still = 0
        Incoming.tick.listen { game ->
            val at = game.player?.position() ?: return@listen
            still = if (at == before) still + 1 else 0
            before = at
        }
        Stats.actionBarChanged.listen { bar ->
            if (!metal || still < STILL || Boards.place.area != "Mines of Divan") return@listen
            val metres = (bar.notes + bar.rest).firstNotNullOfOrNull { TREASURE.find(it) } ?: return@listen
            detector.measure(before, metres.groupValues[1].toDouble(), middle ?: middle() ?: return@listen)
            show()
        }
        Chats.heard.listen { message ->
            if (message.plain.startsWith("You found ")) forget()
            if (message.plain == "The Wishing Compass can't seem to locate anything!") compass.clear()
        }
        Incoming.used.listen { slot ->
            val player = Minecraft.getInstance().player ?: return@listen
            val isCompass = player.inventory.getItem(slot).skyId == "WISHING_COMPASS"
            if (wish && isCompass && Boards.place.island == "Crystal Hollows") compass.use(player.eyePosition)
        }
        Incoming.packet.listen { packet ->
            if (packet is ClientboundLevelParticlesPacket && packet.particle().type == ParticleTypes.HAPPY_VILLAGER) {
                tell(compass.particle(Vec3(packet.x(), packet.y(), packet.z())))
            }
        }
        Incoming.world.listen {
            middle = null
            compass.clear()
            forget()
        }
        waypoints { signs }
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
                Chats.tell("§eThe two lines do not meet. Both uses start again")
            }

            Compass.Answer.FOUND -> {
                val at = BlockPos.containing(compass.found!!)
                val name = name(Minecraft.getInstance().player!!.position())
                Waypoints.mark(name, at)
                Chats.tell("§f$name §7is at §b${at.x} ${at.y} ${at.z}")
            }
        }
    }

    /** It leads to what the part of the Hollows that you are in is known for. */
    private fun name(from: Vec3) = when {
        from.y < MAGMA -> "Khazad-dûm"
        from.x < CENTRE && from.z < CENTRE -> "Jungle Temple or Odawa"
        from.z < CENTRE -> "Mines of Divan"
        from.x < CENTRE -> "Goblin Queen or King Yolkar"
        else -> "Precursor City"
    }

    private companion object {
        val TREASURE by Values.pattern("action_bar.treasure")
        const val STILL = 10
        const val MOST = 8
        const val MAGMA = 64
        const val CENTRE = 513
    }
}
