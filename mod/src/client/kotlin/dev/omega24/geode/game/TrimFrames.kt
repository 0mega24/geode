package dev.omega24.geode.game

import com.google.gson.JsonParseException
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection
import net.minecraft.server.packs.resources.ResourceMetadata
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.inputStream
import kotlin.io.path.name

/** Which of the [count] pictures in a file is seen when. Each is in [shown] with the time at which the next one comes. */
class TrimFrames private constructor(val count: Int, private val shown: List<FrameTime>) {
    private class FrameTime(val frame: Int, val until: Long)

    fun at(millis: Long): Int {
        if (shown.size == 1) return shown[0].frame
        val now = millis % shown.last().until
        return shown.first { now < it.until }.frame
    }

    companion object {
        val STILL = TrimFrames(1, listOf(FrameTime(0, 1)))
        private const val TICK_MS = 50L

        /** As in a resource pack: `Fire.png.mcmeta` tells how `Fire.png` moves. */
        fun besides(picture: Path): Path = picture.resolveSibling("${picture.name}.mcmeta")

        /** Null for a picture that stands still. */
        fun told(picture: Path): AnimationMetadataSection? = try {
            besides(picture)
                .takeIf { it.exists() }
                ?.inputStream()
                ?.use(ResourceMetadata::fromJsonStream)
                ?.getSection(AnimationMetadataSection.TYPE)
                ?.orElse(null)
        } catch (e: JsonParseException) {
            throw IOException("${besides(picture)} cannot be read", e)
        }

        /** The frames lie under each other, each half as high as it is wide. One that is not there is left out. */
        fun of(picture: Path, width: Int, height: Int): TrimFrames {
            val told = told(picture) ?: return STILL
            val count = height / (width / 2)
            val order = told.frames
                .orElse(null)
                ?.filter { it.index < count }
                ?.ifEmpty { null }
                ?.map { it.index to it.timeOr(told.defaultFrameTime) }
                ?: List(count) { it to told.defaultFrameTime }
            var end = 0L
            return TrimFrames(
                count,
                order.map { (frame, ticks) -> FrameTime(frame, (ticks * TICK_MS + end).also { end = it }) },
            )
        }
    }
}
