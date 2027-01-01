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
    private val down by lazy { pipeline("blur_down") }
    private val up by lazy { pipeline("blur_up") }
    private var strength = 0
    private var passes = emptyList<PostPass>()
    private var isWanted = false

    /** A menu in this frame wants [strength], as in the video settings of the game. Nothing is kept at 0. */
    fun ask(strength: Int): Int {
        if (strength != this.strength) {
            passes.forEach(PostPass::close)
            passes = emptyList()
            this.strength = strength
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
        if (passes.isEmpty()) passes = passes(halvings)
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

    private fun halvings() = when {
        strength <= 2 -> 1
        strength <= 5 -> 2
        else -> 3
    }

    private fun half(size: Int, level: Int) = (size shr level).coerceAtLeast(1)

    private fun passes(halvings: Int): List<PostPass> {
        val spread = strength + 0.5f
        val reach = 1 + (spread / SPREADS[halvings - 1] - 1) / SPREAD_OF_REACH
        val uniforms = mapOf("Blur" to listOf<UniformValue>(UniformValue.FloatUniform(reach)))

        fun pass(pipeline: RenderPipeline, from: Int, to: Int) =
            PostPass(pipeline, target(to), uniforms, listOf(PostPass.TargetInput("In", target(from), false, true)))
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
}
