package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.log
import dev.omega24.geode.loader.SwappableListener
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.blockentity.BeaconRenderer
import net.minecraft.world.entity.Entity

/** A thin light that stands on an entity. Walls hide it as they hide the entity. */
class Beam(val entity: Entity, val color: Int, val height: Int)

/** Lights in the world, drawn as SkyHanni does it (LGPL-2.1), with the beam of the beacon. */
object Beams {
    private val sources = LinkedHashMap<Scope, () -> List<Beam>>()

    /** [list] is asked in every frame, so it should only hand out what is known. */
    fun Scope.beams(list: () -> List<Beam>) {
        sources[this] = list
        onStop { sources.remove(this) }
    }

    internal fun start() =
        SwappableListener.of(LevelRenderEvents.COLLECT_SUBMITS).register { context ->
            if (sources.isEmpty() || !Boards.place.inSkyBlock) return@register
            val game = Minecraft.getInstance()
            val part = game.deltaTracker.getGameTimeDeltaPartialTick(true)
            val time = Math.floorMod(game.level?.gameTime ?: 0L, 40).toFloat() + part
            val eye = game.gameRenderer.mainCamera().position()
            val pose = context.poseStack()
            for ((scope, list) in sources.toList()) {
                try {
                    for (beam in list()) {
                        if (beam.entity.isRemoved) continue
                        val at = beam.entity.getPosition(part).subtract(eye)
                        pose.pushPose()
                        // The beam of a beacon stands in the middle of its block.
                        pose.translate(at.x - 0.5, at.y, at.z - 0.5)
                        BeaconRenderer.submitBeaconBeam(
                            pose,
                            context.submitNodeCollector(),
                            BeaconRenderer.BEAM_LOCATION,
                            1f,
                            time,
                            0,
                            beam.height,
                            beam.color,
                            INNER,
                            OUTER,
                        )
                        pose.popPose()
                    }
                } catch (e: RuntimeException) {
                    log.error("The beams of {} failed", scope.name, e)
                    scope.fail(e)
                }
            }
        }

    private const val INNER = 0.03f
    private const val OUTER = 0.07f
}
