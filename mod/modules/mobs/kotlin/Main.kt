package dev.omega24.geode.module.mobs

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.Party
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.ExperienceOrb
import net.minecraft.world.entity.LightningBolt
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.item.FallingBlockEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.projectile.FishingHook

/** After HidePlayers and RenderOptimizer of Odin (BSD-3-Clause). Hidden things are still there and can be hit. */
class Main : Module() {
    override val title = "Hide mobs and players"
    override val help = "Who is in your co-op is known once you join SkyBlock with this on"
    override val onByDefault get() = false

    override fun Scope.start() {
        val nearNpcs by switch("nearNpcs", "Hide players at NPCs")
        val nearBobber by switch("nearBobber", "Hide players at your bobber", false)
        val near by setting("near", "Hide players closer than", 0, Kind.Number(0..32, unit = " blocks"))
        val rods by switch("rods", "Hide the bobbers of others")
        val keeps by switch("keeps", "Keep party and co-op in sight", false)
        val partners = Partners()
        Chats.heard.listen { partners.read(it.text) }

        fun isKept(player: Player) =
            keeps && player.gameProfile.name.let { it in Party.names || it in partners.names }

        val dying by switch("dying", "Hide dying mobs", false)
        val lightning by switch("lightning", "Hide lightning")
        val orbs by switch("orbs", "Hide experience orbs", false)
        val blocks by switch("blocks", "Hide falling blocks", false)
        var inTheWay = emptySet<Int>()
        var ticks = 0
        GameEvents.tick.listen { game ->
            if (++ticks % 10 != 0) return@listen
            val people = game.level?.players().orEmpty()
            val bobber = if (nearBobber) game.player?.fishing else null
            val npcs = if (nearNpcs) people.filter(Mobs::isNpc) else emptyList()
            inTheWay = if (npcs.isEmpty() && bobber == null) {
                emptySet()
            } else {
                people
                    .filter { isOther(it) && (npcs.any { npc -> npc.distanceToSqr(it) < AT_NPC } || isAt(bobber, it)) }
                    .mapTo(HashSet()) { it.id }
            }
        }
        look(WorldRenderTweaks::hidesEntity) { entity: Entity ->
            when (entity) {
                is Player -> {
                    val isInTheWay = entity.id in inTheWay || isWithin(entity, near)
                    (isInTheWay && isOther(entity) && !isKept(entity)) ||
                        (dying && entity.deathTime > 0 && isNotMe(entity))
                }

                is FishingHook -> {
                    rods && entity.playerOwner?.let { isNotMe(it) && !isKept(it) } == true
                }

                is ArmorStand -> {
                    dying && Mobs.above(entity)?.let { it.deathTime > 0 && isNotMe(it) } == true
                }

                is LivingEntity -> {
                    dying && entity.deathTime > 0
                }

                is LightningBolt -> {
                    lightning
                }

                is ExperienceOrb -> {
                    orbs
                }

                is FallingBlockEntity -> {
                    blocks
                }

                else -> {
                    false
                }
            }
        }
    }

    private fun isAt(bobber: Entity?, player: Player) = bobber != null && bobber.distanceToSqr(player) < AT_BOBBER

    private fun isNotMe(player: LivingEntity) = player !== Minecraft.getInstance().player

    /** Real players have a random id; NPCs and mobs made of players do not. */
    private fun isOther(player: Player) = isNotMe(player) && player.uuid.version() == REAL

    private fun isWithin(player: Player, blocks: Int): Boolean {
        val me = Minecraft.getInstance().player ?: return false
        return blocks > 0 && player.distanceToSqr(me) < blocks * blocks
    }

    private companion object {
        const val REAL = 4
        const val AT_NPC = 4.0
        const val AT_BOBBER = 25.0
    }
}
