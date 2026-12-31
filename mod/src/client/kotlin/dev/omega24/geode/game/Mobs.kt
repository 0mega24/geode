package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.player.Player

/** A mob with the text that Hypixel hangs over it. The text is a stand of its own that floats there. */
class Mob(val entity: LivingEntity, val stand: ArmorStand, val coded: String) {
    val text = coded.plain

    /** Between the level and the health: `[Lv55] ✯ Zealot 12k/13k❤` is `Zealot`. */
    val name = NAME.replace(text, "").trim()

    private companion object {
        val NAME by HypixelValues.pattern("mobs.around_name")
    }
}

/** Who is around. Nothing is looked up while no module asks. */
object Mobs {
    private const val EVERY = 4
    private var askers = 0
    private var ticks = 0

    /** All mobs with a text, as of the last look. */
    var all = emptyList<Mob>()
        private set

    /** Texts that float, such as `Spawned by: you`, and what holds them. */
    var stands = emptyList<Pair<ArmorStand, String>>()
        private set

    /** Runs [seen] after each look, five times a second. */
    fun Scope.mobs(seen: () -> Unit) {
        askers++
        onStop { askers-- }
        GameEvents.tick.listen { if (ticks % EVERY == 0) seen() }
    }

    internal fun start(scope: Scope) = with(scope) {
        GameEvents.tick.listen { game ->
            if (++ticks % EVERY == 0) {
                if (askers > 0 && Boards.place.inSkyBlock) look(game) else clear()
            }
        }
        GameEvents.world.listen { clear() }
    }

    private fun clear() {
        all = emptyList()
        stands = emptyList()
    }

    private fun look(game: Minecraft) {
        val level = game.level ?: return clear()
        stands = level
            .entitiesForRendering()
            .filterIsInstance<ArmorStand>()
            .mapNotNull { stand -> stand.customName?.takeIf { stand.isCustomNameVisible }?.let { stand to it.coded } }
        all = stands.mapNotNull { (stand, text) -> under(stand)?.let { Mob(it, stand, text) } }
    }

    /** The server makes the text right after the mob, so its number is one higher. After Skyblocker (LGPL-3.0). */
    fun under(stand: ArmorStand, distance: Int = 1): LivingEntity? {
        above(stand, distance)?.let { return it }
        return stand
            .level()
            .getEntities(stand, stand.boundingBox.inflate(0.3, 2.0, 0.3)) { it.isMob }
            .minByOrNull { it.distanceToSqr(stand) } as? LivingEntity
    }

    /** The mob that this text was made for, only by its number: cheap enough for each frame. */
    fun above(stand: ArmorStand, distance: Int = 1): LivingEntity? = stand
        .level()
        .getEntity(stand.id - distance)
        ?.takeIf { it.isMob && it.distanceToSqr(stand) < CLOSE } as? LivingEntity

    /** What the text over it calls it; null without one. */
    fun name(entity: LivingEntity): String? {
        val level = entity.level()
        val own = level.getEntity(entity.id + 1) as? ArmorStand
        val near = level.getEntitiesOfClass(ArmorStand::class.java, entity.boundingBox.inflate(0.3, 2.0, 0.3))
        return (listOfNotNull(own) + near)
            .filter { it.isCustomNameVisible && it.distanceToSqr(entity) < CLOSE }
            .mapNotNull { stand -> stand.customName?.coded?.let { Mob(entity, stand, it) } }
            .firstOrNull { '❤' in it.text && it.name.isNotEmpty() }
            ?.name
    }

    private val Entity.isMob get() = this is LivingEntity && this !is ArmorStand && !(this is Player && isLocalPlayer)
    private const val CLOSE = 16.0

    /** Real players have a random id; those that Hypixel makes to talk to have a number of their own. */
    fun isNpc(entity: Entity) = entity is Player && entity.uuid.version() == NPC

    private const val NPC = 2

    /** Nothing that Geode marks may tell you more than your eyes do. */
    fun canSee(entity: Entity) =
        Minecraft.getInstance().player?.hasLineOfSight(entity) == true && !entity.isInvisible
}
