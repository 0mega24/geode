package dev.omega24.geode.game

import com.mojang.blaze3d.platform.NativeImage
import dev.omega24.geode.core.log
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.Entity
import java.io.IOException
import kotlin.math.roundToInt

/**
 * Mobs in one colour. The texture is made nearly white first and then painted, so any mob gets the colour that was
 * asked for, and as much of its own light and shade as [detail] says. Without that it would be a blot.
 */
object Bodies {
    /** The colour of the body; 0 for its own. */
    var color: (Entity) -> Int = { 0 }

    /** How much of the texture stays, from 0 to 1. */
    var detail = 0.5f
        set(new) {
            if (new == field) return
            field = new
            // Modules start before the game has textures; then there is nothing to give back.
            plain.values.filterNotNull().forEach { Minecraft.getInstance().textureManager.release(it) }
            plain.clear()
        }

    private val BODY: RenderStateDataKey<Int> = RenderStateDataKey.create { "geode body" }
    private val plain = HashMap<Identifier, Identifier?>()

    fun extract(entity: Entity, state: EntityRenderState) {
        val now = if (Boards.place.inSkyBlock) color(entity) else 0
        // The game uses one state for many mobs.
        if (now != 0 || state.getData(BODY) != null) state.setData(BODY, now)
    }

    private val EntityRenderState.body get() = getData(BODY) ?: 0

    fun color(state: EntityRenderState, tint: Int) = state.body.let { if (it == 0) tint else it }

    fun texture(state: EntityRenderState, texture: Identifier) =
        if (state.body == 0) texture else plain.getOrPut(texture) { make(texture) } ?: texture

    /** Null for what is not in a resource pack, such as the skin of a player: that is only painted over. */
    private fun make(texture: Identifier): Identifier? {
        val game = Minecraft.getInstance()
        val file = game.resourceManager.getResource(texture).orElse(null) ?: return null
        return try {
            val image = file.open().use(NativeImage::read)
            whiten(image)
            Identifier.fromNamespaceAndPath("geode", "plain/${texture.namespace}/${texture.path}").also {
                game.textureManager.register(it, DynamicTexture({ it.path }, image))
            }
        } catch (e: IOException) {
            log.warn("Could not read {}", texture, e)
            null
        }
    }

    private fun whiten(image: NativeImage) {
        val pixels = image.pixels
        // Dark mobs, such as an enderman, have hardly any light; their brightest dot counts as white.
        val most = pixels.filter { it ushr 24 > 0 }.maxOfOrNull(::light)?.coerceAtLeast(1f) ?: return
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val pixel = image.getPixel(x, y)
                val white = (255 * (1 - detail + detail * light(pixel) / most)).roundToInt().coerceIn(0, 255)
                image.setPixel(x, y, (pixel and 0xFF000000.toInt()) or (white * 0x010101))
            }
        }
    }

    private fun light(argb: Int) =
        0.3f * (argb shr 16 and 255) + 0.59f * (argb shr 8 and 255) + 0.11f * (argb and 255)
}
