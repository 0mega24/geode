package dev.omega24.geode.game

import com.mojang.blaze3d.platform.NativeImage
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.log
import dev.omega24.geode.mixin.FontsAccessor
import net.minecraft.client.Minecraft
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.repository.BuiltInPackSource
import net.minecraft.server.packs.resources.PreparableReloadListener
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.util.Util
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean

/** The picture that the game cuts its letters from. One module can put another in its place while the game runs. */
object FontTextureSwap {
    private val FILE = Identifier.withDefaultNamespace("textures/font/ascii.png")

    /** Makes a new picture out of that of the game, on any thread; null for the game's own letters. */
    var draw: ((NativeImage) -> NativeImage)? = null

    /** What the letters on the screen were made with. Only changes while nothing loads, so all fonts agree. */
    @Volatile
    private var shown = draw
    private var isLoading = false
    private val hasFailed = AtomicBoolean()

    /** After the modules. The game loads its fonts later by itself, but new code in a running game must ask for it. */
    fun start(core: Scope, isRunning: Boolean) {
        shown = draw
        if (isRunning) load(Minecraft.getInstance())
        with(core) {
            GameEvents.tick.listen {
                // A reload of all resources lies under this overlay; it ends with the letters that it began with.
                if (draw != shown && !isLoading && it.gui.overlay() == null) load(it)
            }
        }
    }

    /** The game reads on other threads and shows the new letters all at once, between two frames. */
    private fun load(game: Minecraft) {
        val from = System.nanoTime()
        isLoading = true
        shown = draw
        (game as FontsAccessor)
            .`geode$fonts`()
            .reload(PreparableReloadListener.SharedState(game.resourceManager), Util.backgroundExecutor(), NoWait) {
                game.schedule(it)
            }.whenCompleteAsync({ _, error ->
                isLoading = false
                if (error != null) log.error("The letters did not change", error)
                if (error == null) log.info("New letters in {} ms", (System.nanoTime() - from) / 1_000_000)
            }) { game.schedule(it) }
    }

    /** [plain] or what stands in its place. Letters of a resource pack stay as they are. */
    fun picture(manager: ResourceManager, file: Identifier, plain: NativeImage): NativeImage {
        val draw = shown ?: return plain
        if (file != FILE) return plain
        val pack = manager.getResource(file).map { it.sourcePackId() }.orElse(null)
        if (pack != BuiltInPackSource.VANILLA_ID) return plain
        return try {
            draw(plain).also { plain.close() }
        } catch (e: Exception) {
            failed(plain, e)
        } catch (e: LinkageError) {
            // Some builds of Java come without the part that draws.
            failed(plain, e)
        }
    }

    private fun failed(plain: NativeImage, error: Throwable): NativeImage {
        // Each font that uses the picture asks for it, at the same time as the others.
        if (!hasFailed.getAndSet(true)) {
            log.warn("The letters could not be drawn, so those of the game stay: {}", "$error")
        }
        return plain
    }

    private object NoWait : PreparableReloadListener.PreparationBarrier {
        override fun <T : Any> wait(t: T): CompletableFuture<T> = CompletableFuture.completedFuture(t)
    }
}
