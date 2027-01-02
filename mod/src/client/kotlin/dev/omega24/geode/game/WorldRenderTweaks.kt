package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.log
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.loader.MixinCalls
import dev.omega24.geode.mixin.OverlayAccessor
import it.unimi.dsi.fastutil.ints.Int2IntMap
import net.minecraft.client.CameraType
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB
import net.minecraft.world.entity.Entity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.Vec3
import kotlin.reflect.KMutableProperty0

/** What the game asks while it draws the world. Each value belongs to one module and is as in vanilla without it. */
object WorldRenderTweaks {
    // First, because the values below start with them.
    private val NO_LIGHT = { 0f }
    private val REAL_TIME = { -1L }
    private val ONE = { 1f }
    private val AS_IT_IS: (String) -> Float = { 1f }
    private val NOTHING: (Any) -> Boolean = { false }
    private val STAY: (Vec3) -> Vec3 = { it }
    private val NONE = { -1f }
    private val SAME: () -> Int? = { null }
    private val OF_THE_GAME: (Float) -> Float? = { null }

    /** Added to the brightness of the game; 1 is the most that vanilla can do. */
    var light: () -> Float = NO_LIGHT

    /** The time that the sky shows, in ticks of a day; negative for the real one. */
    var skyTime: () -> Long = REAL_TIME

    /** Whether the front view comes with Shift and the camera key, and never without Shift. */
    var isFrontWithShift: () -> Boolean = { false }

    /** The camera key goes to its view, and from there back to first person. */
    fun view(now: CameraType, next: CameraType): CameraType {
        if (!isFrontWithShift()) return next
        val isShift = Minecraft.getInstance().hasShiftDown()
        val view = if (isShift) CameraType.THIRD_PERSON_FRONT else CameraType.THIRD_PERSON_BACK
        return if (now == view) CameraType.FIRST_PERSON else view
    }

    /** How high the flames before your eyes are: 1 as in the game, 0 for none. */
    var fire: () -> Float = ONE

    /** Whether you see far in water and lava. */
    var isClear: () -> Boolean = { false }

    /** The field of view is divided by it. */
    var zoom: () -> Float = ONE

    /** How large the big texts of the server are; 0 hides them. */
    var titleSize: () -> Float = ONE

    fun titles() = if (Boards.place.inSkyBlock) titleSize() else 1f

    /** Returns true when the wheel moved something of ours. */
    var wheel: (Double) -> Boolean = { false }

    /** Gets how far the mouse would turn you, in x and y. Returns true when the view must stay. */
    var turn: (Double, Double) -> Boolean = { _, _ -> false }
    var hand: MixinCalls.Hand? = null

    /** How far your swing is, from 0 to 1; null for that of the game. */
    var swing: (Float) -> Float? = OF_THE_GAME

    /** Whether the hand stays up when only the text of the item in it changes, such as the fuel of a drill. */
    var holdsStill: () -> Boolean = { false }

    fun isSame(old: ItemStack, now: ItemStack) =
        holdsStill() && old.uuid.isNotEmpty() && old.uuid == now.uuid && old.item == now.item

    /** The colour over a mob that was hit, with its strength; null for the red of the game. */
    var hitColor: Int? = null
        set(new) {
            field = new
            val texture = (Minecraft.getInstance().gameRenderer.overlayTexture() as OverlayAccessor).`geode$texture`()
            for (y in 0 until 8) for (x in 0 until 16) texture.pixels.setPixel(x, y, new ?: RED)
            texture.upload()
        }
    private const val RED = -1291911168
    var hidesEntity: (Entity) -> Boolean = NOTHING
    var hidesParticle: (String) -> Boolean = NOTHING

    /** How loud a sound such as `entity.phantom.ambient` is: 0 is silent, 1 is as the game has it. */
    var loudness: (String) -> Float = AS_IT_IS

    /** Returns true for a sound that must not play now; whoever kept it can play it later. */
    var keepsSound: (SoundInstance) -> Boolean = NOTHING

    /** More than one module draws outlines. */
    private var glows = emptyList<Int2IntMap>()

    /** Not a colour that anyone would write: it changes with the time. */
    const val RAINBOW = 1

    /**
     * Outlines around the entities whose numbers are in [lit], each in its colour. The module fills it when it looks
     * around: the game asks for each entity in each frame, so nothing is worked out then. The first module wins.
     */
    fun Scope.glow(lit: Int2IntMap) {
        glows += lit
        onStop { glows = glows.filter { it !== lit } }
    }

    /** Where the camera stands, when that is not where the player is. */
    var camera: (Vec3) -> Vec3 = STAY

    /** The line around the block that you look at; null for that of the game. */
    var outline: MixinCalls.Outline? = null

    /** How large all names over heads are. */
    var nameSize: () -> Float = ONE
    var hasOwnName = false

    /** How large you see yourself. */
    var ownSize: () -> Float = ONE

    /** How dark the world is under the HUD, from 0 to 1. */
    var worldDim: () -> Float = NO_LIGHT

    /** How much ice is on the edges of the screen, from 0 to 1. */
    var ice: () -> Float = NO_LIGHT

    /** How dark the world is behind a menu; negative for that of the game. */
    var menuDim: () -> Float = NONE

    /** How blurred it is there, as in the video settings of the game; 0 is not at all. */
    var menuBlur: () -> Int = { 0 }

    /** The GUI scale while a menu with items is open; null for that of the game. */
    var menuScale: () -> Int? = SAME

    /** What the game should use for [screen], when its own choice is [normal]. */
    fun guiScale(screen: Screen?, normal: Int) =
        (if (screen is AbstractContainerScreen<*> && Boards.place.inSkyBlock) menuScale() else null) ?: normal

    fun glows(entity: Entity): Int {
        if (!Boards.place.inSkyBlock) return 0
        for (i in glows.indices) {
            val color = glows[i].get(entity.id)
            if (color != 0) return if (color == RAINBOW) Theme.rainbow() else color
        }
        return 0
    }

    internal fun dim(graphics: GuiGraphicsExtractor) {
        val dark = if (Boards.place.inSkyBlock) worldDim() else 0f
        if (dark > 0) graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), (dark * 255).toInt() shl 24)
    }

    /** What the game draws for powder snow, under the HUD. */
    internal fun freeze(graphics: GuiGraphicsExtractor) {
        val ice = if (Boards.place.inSkyBlock) ice().coerceIn(0f, 1f) else 0f
        if (ice == 0f) return
        val width = graphics.guiWidth()
        val height = graphics.guiHeight()
        val white = ARGB.white(ice)
        graphics.blit(RenderPipelines.GUI_TEXTURED, ICE, 0, 0, 0f, 0f, width, height, width, height, white)
    }

    private val ICE = Identifier.withDefaultNamespace("textures/misc/powder_snow_outline.png")

    /** Sets a value for as long as the module runs. A mistake in it stops the module, not the game. */
    fun <T> Scope.look(property: KMutableProperty0<T>, value: T) {
        val before = property.get()
        property.set(guard(value, before))
        onStop { property.set(before) }
    }

    /** [value], but when it fails the scope hears of it and [before] answers. */
    @Suppress("UNCHECKED_CAST")
    private fun <T> Scope.guard(value: T, before: T): T = when {
        before == null -> value
        value is Function0<*> -> guard0(value, before as () -> Any?) as T
        value is Function1<*, *> -> guard1(value as (Any?) -> Any?, before as (Any?) -> Any?) as T
        value is Function2<*, *, *> -> guard2(value as (Any?, Any?) -> Any?, before as (Any?, Any?) -> Any?) as T
        else -> value
    }

    private fun Scope.guard0(run: () -> Any?, before: () -> Any?) = { attempt({ run() }) { before() } }

    private fun Scope.guard1(run: (Any?) -> Any?, before: (Any?) -> Any?) =
        { a: Any? -> attempt({ run(a) }) { before(a) } }

    private fun Scope.guard2(run: (Any?, Any?) -> Any?, before: (Any?, Any?) -> Any?) =
        { a: Any?, b: Any? -> attempt({ run(a, b) }) { before(a, b) } }

    private inline fun Scope.attempt(run: () -> Any?, instead: () -> Any?) = try {
        run()
    } catch (e: Throwable) {
        fail(e)
        instead()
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

    /** The sounds of the last moments, newest last, each with where it came from. */
    val lastSounds = LinkedHashMap<String, Vec3>()

    /** Whether a sound must not even start; one that is only silent does, so that others hear of it. */
    fun mutes(sound: SoundInstance): Boolean {
        if (!Boards.place.inSkyBlock) return false
        val name = sound.identifier.path
        lastSounds.remove(name)
        lastSounds[name] = Vec3(sound.x, sound.y, sound.z)
        if (lastSounds.size > 12) lastSounds.remove(lastSounds.keys.first())
        return keepsSound(sound)
    }

    fun loudness(sound: SoundInstance) = if (Boards.place.inSkyBlock) loudness(sound.identifier.path) else 1f
}
