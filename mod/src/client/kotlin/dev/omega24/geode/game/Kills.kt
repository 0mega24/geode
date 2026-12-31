package dev.omega24.geode.game

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.loader.SwappableListener
import net.fabricmc.fabric.api.event.player.AttackEntityCallback
import net.minecraft.client.Minecraft
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.EntityEvent
import net.minecraft.world.entity.LivingEntity

/**
 * The mobs that you kill, by name. One counts when you hit it yourself a moment before, or when the line about combat
 * XP stands over the hotbar, because an arrow or a spell is no hit that the game knows of.
 */
object Kills {
    val killed = Signal<String>()
    private val hits = HashMap<Int, Long>()
    private val waiting = ArrayList<Pair<String, Long>>()

    internal fun start(scope: Scope) = with(scope) {
        SwappableListener.of(AttackEntityCallback.EVENT).register { _, level, _, entity, _ ->
            if (level.isClientSide && Boards.place.inSkyBlock) hits[entity.id] = Dates.now()
            InteractionResult.PASS
        }
        GameEvents.packet.listen { packet ->
            if (packet is ClientboundEntityEventPacket && packet.eventId == EntityEvent.DEATH) died(packet)
        }
        ScreenTextReader.actionBarChanged.listen { bar ->
            if (bar.skill?.name != "Combat") return@listen
            waiting.forEach { killed.send(it.first) }
            waiting.clear()
        }
        GameEvents.tick.listen {
            if (waiting.isEmpty()) return@listen
            val now = Dates.now()
            waiting.removeIf { now - it.second > LINE }
        }
        GameEvents.world.listen {
            hits.clear()
            waiting.clear()
        }
    }

    private fun died(packet: ClientboundEntityEventPacket) {
        if (!Boards.place.inSkyBlock) return
        val level = Minecraft.getInstance().level ?: return
        val entity = packet.getEntity(level) as? LivingEntity ?: return
        val now = Dates.now()
        val hit = hits.remove(entity.id)
        val name = Mobs.name(entity) ?: return
        if (hit != null && now - hit < HIT) killed.send(name) else waiting += name to now
    }

    /** Milliseconds from your hit to its death, and from its death to the line about the XP. */
    private const val HIT = 10_000L
    private const val LINE = 1_200L
}
