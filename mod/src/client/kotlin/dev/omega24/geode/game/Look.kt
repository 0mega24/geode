package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.log
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.entity.Entity
import kotlin.reflect.KMutableProperty0

/** What the game asks while it draws the world. Each value belongs to one module and is as in vanilla without it. */
object Look {
    // First, because the values below start with them.
    private val NO_LIGHT = { 0f }
    private val REAL_TIME = { -1L }
    private val YES = { true }
    private val ONE = { 1f }
    private val NOTHING: (Any) -> Boolean = { false }

    /** Added to the brightness of the game; 1 is the most that vanilla can do. */
    var light: () -> Float = NO_LIGHT

    /** The time that the sky shows, in ticks of a day; negative for the real one. */
    var skyTime: () -> Long = REAL_TIME
    var hasFrontView: () -> Boolean = YES

    /** The field of view is divided by it. */
    var zoom: () -> Float = ONE

    /** How large the big texts of the server are; 0 hides them. */
    var titleSize: () -> Float = ONE

    fun titles() = if (Boards.place.inSkyBlock) titleSize() else 1f

    /** Returns true when the wheel moved something of ours. */
    var wheel: (Double) -> Boolean = { false }
    var hand: Hand? = null
    var hidesEntity: (Entity) -> Boolean = NOTHING
    var hidesParticle: (String) -> Boolean = NOTHING

    /** The name of the sound, such as `entity.phantom.ambient`. */
    var mutes: (String) -> Boolean = NOTHING

    class Hand(val x: Float, val y: Float, val z: Float, val size: Float, val swingTicks: Int)

    /** Sets a value for as long as the module runs. A mistake in it stops the module, not the game. */
    fun <T> Scope.look(property: KMutableProperty0<T>, value: T) {
        val before = property.get()
        property.set(value)
        onStop { property.set(before) }
    }

    fun hides(particle: ParticleOptions) =
        Boards.place.inSkyBlock &&
            hidesParticle(
                BuiltInRegistries.PARTICLE_TYPE
                    .getKey(particle.type)
                    .toString()
                    .substringAfter(':'),
            )

    fun hides(entity: Entity) = Boards.place.inSkyBlock && try {
        hidesEntity(entity)
    } catch (e: RuntimeException) {
        log.error("Could not tell whether to hide {}", entity, e)
        false
    }

    /** The sounds of the last moments, newest last, to find the name of one that you want to mute. */
    val lastSounds = LinkedHashSet<String>()

    fun mutes(sound: SoundInstance): Boolean {
        if (!Boards.place.inSkyBlock) return false
        val name = sound.identifier.path
        lastSounds.remove(name)
        lastSounds += name
        if (lastSounds.size > 12) lastSounds.remove(lastSounds.first())
        return mutes(name)
    }
}
