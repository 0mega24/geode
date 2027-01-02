package dev.omega24.geode.game

import com.mojang.blaze3d.buffers.Std140Builder
import com.mojang.blaze3d.framegraph.FrameGraphBuilder
import com.mojang.blaze3d.pipeline.RenderTarget
import com.mojang.blaze3d.resource.GraphicsResourceAllocator
import com.mojang.blaze3d.resource.RenderTargetDescriptor
import com.mojang.blaze3d.resource.RenderTargetDescriptor.TextureProperties
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.renderpearl.api.GpuFormat
import com.mojang.renderpearl.api.buffers.GpuBuffer
import com.mojang.renderpearl.api.pipeline.BindGroupLayout
import com.mojang.renderpearl.api.pipeline.ColorTargetState
import com.mojang.renderpearl.api.pipeline.RenderPipeline
import com.mojang.renderpearl.api.pipeline.UniformType
import com.mojang.renderpearl.api.textures.FilterMode
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier
import org.joml.Vector4f
import org.lwjgl.system.MemoryStack
import java.util.Optional

/**
 * A dual Kawase blur of the world behind a menu: it halves the picture a few times and doubles it again. That reads
 * about 12 points for each pixel at any strength, where the blur of the game reads 66 at 10.
 */
object MenuBlur {
    private val down by lazy { pipeline("blur_down") }
    private val up by lazy { pipeline("blur_up") }
    private var strength = 0
    private var reach: GpuBuffer? = null
    private var isWanted = false

    /** Only there the picture is blurred; all of it without any. */
    private var places = emptyList<ScreenRectangle>()

    /**
     * A menu in this frame wants [strength], as in the video settings of the game, and only in these [places] of the
     * screen when it has some. Nothing is kept at 0.
     */
    fun ask(strength: Int, places: List<ScreenRectangle> = emptyList()): Int {
        if (strength != this.strength) {
            reach?.close()
            reach = null
            this.strength = strength
        }
        this.places = places
        isWanted = strength > 0
        return strength
    }

    /** False when no menu asked, and the blur is one of the game itself. */
    fun draw(main: RenderTarget, pool: GraphicsResourceAllocator): Boolean {
        if (!isWanted) return false
        isWanted = false
        val halvings = halvings()
        val reach = reach ?: reach(halvings).also { reach = it }
        val frame = FrameGraphBuilder()
        val targets = arrayListOf(frame.importExternal("main", main))
        for (level in 1..halvings) {
            val size = RenderTargetDescriptor(half(main.width, level), half(main.height, level), COLOR, null)
            targets += frame.createInternal("blur $level", size)
        }

        fun pass(pipeline: RenderPipeline, from: Int, to: Int) {
            val pass = frame.addPass("blur $from to $to")
            val source = targets[from].also(pass::reads)
            val goal = pass.readsAndWrites(targets[to])
            targets[to] = goal
            pass.executes { goal.get().draw(pipeline, source.get(), reach, cuts(main, to)) }
        }
        for (level in 1..halvings) pass(down, level - 1, level)
        for (level in halvings downTo 1) pass(up, level, level - 1)
        frame.execute(pool)
        return true
    }

    private fun RenderTarget.draw(
        pipeline: RenderPipeline,
        from: RenderTarget,
        reach: GpuBuffer,
        cuts: List<ScreenRectangle>,
    ) {
        val encoder = RenderSystem.getDevice().createCommandEncoder()
        encoder.createRenderPass({ "Geode blur" }, checkNotNull(colorTextureView), Optional.empty()).use { pass ->
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline))
            RenderSystem.bindDefaultUniforms(pass)
            pass.setUniform("Blur", reach)
            val sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)
            pass.setUniform("InSampler", from.colorTextureView, sampler)
            for (cut in cuts) {
                pass.enableScissor(cut.left(), cut.top(), cut.width(), cut.height())
                pass.draw(3, 1, 0, 0)
            }
        }
    }

    /**
     * The [places] in the pixels of the picture of this [level], which count from below. The next picture also reads
     * around them; the last one is on the screen, and there it ends with them.
     */
    private fun cuts(main: RenderTarget, level: Int): List<ScreenRectangle> {
        val whole = ScreenRectangle(0, 0, half(main.width, level), half(main.height, level))
        if (places.isEmpty()) return listOf(whole)
        val scale = Minecraft.getInstance().window.guiScale
        val around = if (level == 0) 0 else AROUND
        return places.mapNotNull {
            val (left, low) = (it.left() * scale shr level) - around to
                (main.height - it.bottom() * scale shr level) - around
            val (wide, high) = (it.width() * scale shr level) + 2 * around to
                (it.height() * scale shr level) + 2 * around
            ScreenRectangle(left, low, wide, high).intersection(whole)
        }
    }

    private fun halvings() = when {
        strength <= 2 -> 1
        strength <= 5 -> 2
        else -> 3
    }

    private fun half(size: Int, level: Int) = (size shr level).coerceAtLeast(1)

    /** How far apart the points are that the shader reads. */
    private fun reach(halvings: Int): GpuBuffer {
        val spread = strength + 0.5f
        val reach = 1 + (spread / SPREADS[halvings - 1] - 1) / SPREAD_OF_REACH
        return MemoryStack.stackPush().use {
            val bytes = Std140Builder.onStack(it, Float.SIZE_BYTES).run {
                putFloat(reach)
                get()
            }
            RenderSystem.getDevice().createBuffer({ "Geode blur" }, GpuBuffer.USAGE_UNIFORM, bytes)
        }
    }

    private fun pipeline(shader: String) = RenderPipeline
        .builder(RenderPipelines.POST_PROCESSING_SNIPPET)
        .withLocation(Identifier.fromNamespaceAndPath("geode", shader))
        .withVertexShader("core/screenquad")
        .withFragmentShader(Identifier.fromNamespaceAndPath("geode", "post/$shader"))
        .withBindGroupLayout(
            BindGroupLayout
                .builder()
                .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                .withUniform("Blur", UniformType.UNIFORM_BUFFER)
                .build(),
        ).withColorTargetState(ColorTargetState.DEFAULT)
        .build()

    private val COLOR = TextureProperties(Vector4f(), GpuFormat.RGBA8_UNORM)

    /** How many pixels one, two and three halvings spread a point, and how much of that comes with more reach. */
    private val SPREADS = listOf(1.44f, 3.23f, 6.61f)
    private const val SPREAD_OF_REACH = 0.81f

    /** More pixels than one picture after the other reads beside a place. */
    private const val AROUND = 8
}
