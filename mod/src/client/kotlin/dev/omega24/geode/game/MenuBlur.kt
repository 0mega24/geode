package dev.omega24.geode.game

import com.mojang.blaze3d.framegraph.FrameGraphBuilder
import com.mojang.blaze3d.pipeline.RenderTarget
import com.mojang.blaze3d.resource.GraphicsResourceAllocator
import com.mojang.blaze3d.resource.RenderTargetDescriptor
import com.mojang.blaze3d.resource.RenderTargetDescriptor.TextureProperties
import com.mojang.blaze3d.resource.ResourceHandle
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.renderpearl.api.GpuFormat
import com.mojang.renderpearl.api.pipeline.BindGroupLayout
import com.mojang.renderpearl.api.pipeline.ColorTargetState
import com.mojang.renderpearl.api.pipeline.RenderPipeline
import com.mojang.renderpearl.api.pipeline.UniformType
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.renderer.PostPass
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.UniformValue
import net.minecraft.resources.Identifier
import org.joml.Vector4f

/**
 * A dual Kawase blur of the world behind a menu: it halves the picture a few times and doubles it again. That reads
 * about 12 points for each pixel at any strength, where the blur of the game reads 66 at 10.
 */
object MenuBlur {
    private val WHOLE = listOf(Vector4f(0f, 0f, 1f, 1f))
    private val down by lazy { pipeline("blur_down") }
    private val up by lazy { pipeline("blur_up") }
    private var strength = 0
    private var passes = emptyList<PostPass>()
    private var isWanted = false

    /** Only there the picture is blurred: one or two places, from 0 to 1 as the shader counts. */
    private var places = WHOLE

    /**
     * A menu in this frame wants [strength], as in the video settings of the game, and only in one or two [places] of the
     * screen when it has some. Nothing is kept at 0.
     */
    fun ask(strength: Int, places: List<ScreenRectangle> = emptyList()): Int {
        val now = if (places.isEmpty()) WHOLE else places.map(::share)
        if (strength != this.strength || now != this.places) {
            passes.forEach(PostPass::close)
            passes = emptyList()
            this.strength = strength
            this.places = now
        }
        isWanted = strength > 0
        return strength
    }

    /** False when no menu asked, and the blur is one of the game itself. */
    fun draw(main: RenderTarget, pool: GraphicsResourceAllocator): Boolean {
        val projection = RenderSystem.getProjectionMatrixBuffer()
        if (!isWanted || projection == null) return false
        isWanted = false
        val halvings = halvings()
        if (passes.isEmpty()) passes = passes(main, halvings)
        val frame = FrameGraphBuilder()
        val targets = HashMap<Identifier, ResourceHandle<RenderTarget>>()
        targets[target(0)] = frame.importExternal("main", main)
        for (level in 1..halvings) {
            val size = RenderTargetDescriptor(half(main.width, level), half(main.height, level), COLOR, null)
            targets[target(level)] = frame.createInternal("blur $level", size)
        }
        for (pass in passes) pass.addToFrame(frame, targets, projection)
        frame.execute(pool)
        return true
    }

    /** The shader counts from below. */
    private fun share(place: ScreenRectangle): Vector4f {
        val window = Minecraft.getInstance().window
        val (wide, high) = window.width.toFloat() / window.guiScale to window.height.toFloat() / window.guiScale
        return Vector4f(
            place.left() / wide,
            1 - place.bottom() / high,
            place.right() / wide,
            1 - place.top() / high,
        )
    }

    private fun halvings() = when {
        strength <= 2 -> 1
        strength <= 5 -> 2
        else -> 3
    }

    private fun half(size: Int, level: Int) = (size shr level).coerceAtLeast(1)

    private fun passes(main: RenderTarget, halvings: Int): List<PostPass> {
        val spread = strength + 0.5f
        val reach = 1 + (spread / SPREADS[halvings - 1] - 1) / SPREAD_OF_REACH

        /** The next picture also reads around the places; the last one is on the screen, and there it ends with them. */
        fun pass(pipeline: RenderPipeline, from: Int, to: Int): PostPass {
            val around = if (to == 0) 0f else AROUND
            val (wide, high) = around / half(main.width, to) to around / half(main.height, to)
            val there = listOf(places.first(), places.last()).map {
                UniformValue.Vec4Uniform(Vector4f(it).add(-wide, -high, wide, high))
            }
            val uniforms = mapOf("Blur" to there + UniformValue.FloatUniform(reach))
            val input = PostPass.TargetInput("In", target(from), false, true)
            return PostPass(pipeline, target(to), uniforms, listOf(input))
        }
        return (1..halvings).map { pass(down, it - 1, it) } + (halvings downTo 1).map { pass(up, it, it - 1) }
    }

    private fun target(level: Int) = Identifier.fromNamespaceAndPath("geode", "blur_$level")

    private fun pipeline(shader: String) = RenderPipeline
        .builder(RenderPipelines.POST_PROCESSING_SNIPPET)
        .withLocation(Identifier.fromNamespaceAndPath("geode", shader))
        .withVertexShader("core/screenquad")
        .withFragmentShader(Identifier.fromNamespaceAndPath("geode", "post/$shader"))
        .withBindGroupLayout(
            BindGroupLayout
                .builder()
                .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                .withUniform("SamplerInfo", UniformType.UNIFORM_BUFFER)
                .withUniform("Blur", UniformType.UNIFORM_BUFFER)
                .build(),
        ).withColorTargetState(ColorTargetState.DEFAULT)
        .build()

    private val COLOR = TextureProperties(Vector4f(), GpuFormat.RGBA8_UNORM)

    /** How many pixels one, two and three halvings spread a point, and how much of that comes with more reach. */
    private val SPREADS = listOf(1.44f, 3.23f, 6.61f)
    private const val SPREAD_OF_REACH = 0.81f

    /** More pixels than one picture after the other reads beside a place. */
    private const val AROUND = 32f
}
