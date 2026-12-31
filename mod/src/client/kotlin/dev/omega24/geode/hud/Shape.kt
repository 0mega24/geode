package dev.omega24.geode.hud

import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.renderpearl.api.pipeline.RenderPipeline
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.item.TrackingItemStackRenderState
import net.minecraft.client.renderer.state.gui.GuiElementRenderState
import net.minecraft.client.renderer.state.gui.GuiItemRenderState
import net.minecraft.client.renderer.state.gui.GuiTextRenderState
import net.minecraft.locale.Language
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.util.ARGB
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.Util
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import org.joml.Matrix3x2f
import org.joml.Matrix3x2fc

/**
 * Many flat rectangles that the game takes as one. Each by itself makes three objects in every frame and is
 * compared with all that was drawn before.
 */
class Shape(val width: Int, val height: Int, private val most: Int) {
    private val numbers = IntArray(most * 5)
    private var size = 0
    private var last: ShapeState? = null

    fun fill(x: Int, y: Int, width: Int, height: Int, color: Int) {
        if (width <= 0 || height <= 0) return
        check(size < most) { "a shape has room for $most rectangles" }
        val at = size++ * 5
        numbers[at] = x
        numbers[at + 1] = y
        numbers[at + 2] = x + width
        numbers[at + 3] = y + height
        numbers[at + 4] = color
    }

    fun clear() {
        size = 0
    }

    /** With its corners taken off; three rectangles. */
    fun spot(x: Int, y: Int, width: Int, height: Int, color: Int) {
        fill(x + 1, y, width - 2, 1, color)
        fill(x, y + 1, width, height - 2, color)
        fill(x + 1, y + height - 1, width - 2, 1, color)
    }

    fun draw(graphics: GuiGraphicsExtractor) {
        val scissor = graphics.scissorStack.peek()
        val state = last?.takeIf { it.isAt(graphics.pose(), scissor) } ?: Matrix3x2f(graphics.pose()).let { pose ->
            ShapeState(pose, scissor, ScreenRectangle(0, 0, width, height).transformMaxBounds(pose)).also { last = it }
        }
        graphics.guiRenderState.addGuiElement(state)
    }

    private inner class ShapeState(
        private val pose: Matrix3x2f,
        private val scissor: ScreenRectangle?,
        all: ScreenRectangle,
    ) : GuiElementRenderState {
        private val bounds = if (scissor == null) all else scissor.intersection(all)

        fun isAt(pose: Matrix3x2fc, scissor: ScreenRectangle?) =
            this.pose.isSame(pose) && this.scissor == scissor

        override fun buildVertices(vertices: VertexConsumer) {
            for (at in 0 until size * 5 step 5) {
                val left = numbers[at].toFloat()
                val top = numbers[at + 1].toFloat()
                val right = numbers[at + 2].toFloat()
                val bottom = numbers[at + 3].toFloat()
                val color = numbers[at + 4]
                vertices.addVertexWith2DPose(pose, left, top).setColor(color)
                vertices.addVertexWith2DPose(pose, left, bottom).setColor(color)
                vertices.addVertexWith2DPose(pose, right, bottom).setColor(color)
                vertices.addVertexWith2DPose(pose, right, top).setColor(color)
            }
        }

        override fun pipeline(): RenderPipeline = RenderPipelines.GUI

        override fun textureSetup(): TextureSetup = TextureSetup.noTexture()

        override fun scissorArea() = scissor

        override fun bounds() = bounds
    }
}

/**
 * The flat areas of bars and buttons: one that stays where it was makes nothing new, and one that moves or grows leaves
 * a shape behind for each place.
 */
internal object Spots {
    private data class SpotKey(val width: Int, val height: Int, val color: Int, val x: Float, val y: Float)

    private const val MOST = 500
    private val shapes = HashMap<SpotKey, Shape>()

    fun draw(graphics: GuiGraphicsExtractor, x: Int, y: Int, width: Int, height: Int, color: Int) {
        if (shapes.size > MOST) shapes.clear()
        val pose = graphics.pose().pushMatrix()
        pose.translate(x.toFloat(), y.toFloat())
        shapes
            .getOrPut(SpotKey(width, height, color, pose.m20(), pose.m21())) {
                Shape(width, height, 3).apply { spot(0, 0, width, height, color) }
            }.draw(graphics)
        pose.popMatrix()
    }
}

/** Its own `equals` says no to the stack that the game draws with, whatever the numbers are. */
private fun Matrix3x2fc.isSame(other: Matrix3x2fc) = equals(other, 0f)

/** A shape that is another one in every frame. The one before may still wait to be drawn, so there are two in turn. */
class MovingShape(width: Int, height: Int, most: Int) {
    private val both = List(2) { Shape(width, height, most) }
    private var turn = 0

    /** An empty one. */
    fun next() = both[turn].also {
        it.clear()
        turn = 1 - turn
    }
}

/**
 * How one item looks. The game works that out again in every frame, which is most of what an item costs. Here it is
 * every second or two, and once a tick for what moves: animated items and the one [isInHand].
 */
class ItemPicture {
    private var stack: ItemStack? = null
    private var made = 0L
    private var until = 0L
    private var state = TrackingItemStackRenderState()
    private var last: GuiItemRenderState? = null

    fun draw(
        graphics: GuiGraphicsExtractor,
        new: ItemStack,
        x: Int,
        y: Int,
        seed: Int = 0,
        owner: LivingEntity? = null,
        isInHand: Boolean = false,
    ) {
        if (new.isEmpty) return
        val now = ShapeCache.tick()
        if (stack !== new || now !in made until until || (isInHand && now > made)) {
            // The old state may still be waiting to be drawn, so it is not used again.
            state = TrackingItemStackRenderState()
            val game = Minecraft.getInstance()
            game.itemModelResolver.updateForTopItem(state, new, ItemDisplayContext.GUI, game.level, owner, seed)
            stack = new
            made = now
            until = now + if (state.isAnimated) 1 else ShapeCache.life()
        }
        val scissor = graphics.scissorStack.peek()
        val ready = last?.takeIf {
            it.itemStackRenderState() === state && it.x() == x && it.y() == y && it.scissorArea() == scissor &&
                it.pose().isSame(graphics.pose())
        } ?: GuiItemRenderState(Matrix3x2f(graphics.pose()), state, x, y, scissor).also { last = it }
        graphics.guiRenderState.addItem(ready)
    }
}

/**
 * Text that is laid out every second or two and not in every frame, which is most of what a text costs. Text that flickers
 * is laid out every time.
 */
object Texts {
    /** Tests look here whether a text runs out of its part. */
    var seen: ((Any, GuiTextRenderState) -> Unit)? = null

    private data class ShapeKey(
        var text: Any,
        var x: Int,
        var y: Int,
        var color: Int,
        var hasShadow: Boolean,
        val pose: Matrix3x2f,
        var scissor: ScreenRectangle?,
    )

    /** Only to look with, so that finding a text makes nothing new. */
    private val asked = ShapeKey("", 0, 0, 0, false, Matrix3x2f(), null)

    private class Ready(val state: GuiTextRenderState, val made: Long, val until: Long)

    private val ready = HashMap<ShapeKey, Ready>()
    private var cleaned = 0L

    /** [text] is a String, a Component or the parts of one. */
    fun draw(
        graphics: GuiGraphicsExtractor,
        font: Font,
        text: Any,
        x: Int,
        y: Int,
        color: Int,
        hasShadow: Boolean,
    ) {
        if (ARGB.alpha(color) == 0) return
        val now = ShapeCache.tick()
        clean(now)
        // A component keeps its parts and they are quick to compare; the component itself is not.
        val content = if (text is Component) text.visualOrderText else text
        asked.text = content
        asked.x = x
        asked.y = y
        asked.color = color
        asked.hasShadow = hasShadow
        asked.pose.set(graphics.pose())
        asked.scissor = graphics.scissorStack.peek()
        val state = ready[asked]?.takeIf { now in it.made until it.until }?.state ?: run {
            val key = asked.copy(pose = Matrix3x2f(asked.pose))
            val parts = content as? FormattedCharSequence
                ?: Language.getInstance().getVisualOrder(FormattedText.of(content as String))
            GuiTextRenderState(font, parts, key.pose, x, y, color, 0, hasShadow, false, key.scissor).also {
                if (parts.accept {
                        _,
                        style,
                        _,
                        ->
                        !style.isObfuscated
                    }
                ) {
                    ready[key] = Ready(it, now, now + ShapeCache.life())
                }
            }
        }
        seen?.invoke(text, state)
        graphics.guiRenderState.addText(state)
    }

    /** Text that moves leaves one entry behind for each place where it was. */
    private fun clean(now: Long) {
        if (ready.size > MOST) ready.clear()
        if (now in cleaned until cleaned + ShapeCache.TICKS) return
        cleaned = now
        ready.values.removeIf { now !in it.made until it.until }
    }

    /** Finished text holds on to the texture of its letters. */
    fun forget() = ready.clear()

    private const val MOST = 2000
}

object Layers {
    @JvmField
    internal var isFlat = false

    /**
     * All that [draw] adds goes into one new layer, above what is there. The order inside is not fixed, so nothing in
     * it may overlap. For hundreds of items this saves most of the time: the game looks at each pair of them.
     */
    fun flat(graphics: GuiGraphicsExtractor, draw: () -> Unit) {
        graphics.guiRenderState.nextStratum()
        isFlat = true
        try {
            draw()
        } finally {
            isFlat = false
            graphics.guiRenderState.nextStratum()
        }
    }
}

/** How long a finished picture or text may be used again, in ticks. */
private object ShapeCache {
    const val TICKS = 20L
    private var ticks = 0L
    private var turn = 0L

    /** One more tick for each in turn, or all that came together would be made again in one frame. */
    fun life() = TICKS + turn++ % TICKS

    /** While resources load, nothing may be kept: its pictures are about to go. */
    fun tick(): Long {
        val game = Minecraft.getInstance()
        if (game.gui.overlay() != null) return ++ticks * 2 * TICKS
        ticks = maxOf(ticks, Util.getMillis() / MILLIS)
        return ticks
    }

    private const val MILLIS = 50
}
