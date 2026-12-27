package dev.omega24.geode.module.links

import com.mojang.blaze3d.platform.NativeImage
import dev.omega24.geode.core.log
import dev.omega24.geode.data.Web
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.Identifier
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.http.HttpResponse
import java.util.concurrent.CompletableFuture
import javax.imageio.ImageIO

/** Pictures from the internet, each loaded once when you first look at it. */
class Pictures {
    class Picture(val id: Identifier, val width: Int, val height: Int)

    private val known = LinkedHashMap<String, Picture?>()
    private var isClosed = false

    /** Null while it loads, and for good when it cannot be shown. */
    fun get(url: String): Picture? {
        if (url in known) return known[url]
        known[url] = null
        if (known.size > MOST) forget(known.keys.first())
        val game = Minecraft.getInstance()
        CompletableFuture
            .supplyAsync {
                read(Web.get(url, HttpResponse.BodyHandlers.ofInputStream()).use { it.readNBytes(LARGEST) })
            }.whenCompleteAsync({ image, error ->
                when {
                    error != null -> {
                        log.warn("No picture: {}", error.toString())
                    }

                    isClosed || url !in known -> {
                        image.close()
                    }

                    else -> {
                        val id = Identifier.fromNamespaceAndPath("geode", "links/${url.hashCode().toUInt()}")
                        game.textureManager.register(id, DynamicTexture({ id.path }, image))
                        known[url] = Picture(id, image.width, image.height)
                    }
                }
            }, game)
        return null
    }

    fun close() {
        isClosed = true
        known.keys.toList().forEach(::forget)
    }

    private fun forget(url: String) {
        known.remove(url)?.let { Minecraft.getInstance().textureManager.release(it.id) }
    }

    /** The size is known before the picture is unpacked, so a small file cannot fill the memory. */
    private fun read(bytes: ByteArray): NativeImage {
        val stream = ImageIO.createImageInputStream(ByteArrayInputStream(bytes))
        val reader = ImageIO.getImageReaders(stream).asSequence().firstOrNull() ?: throw IOException("not a picture")
        try {
            reader.input = stream
            if (reader.getWidth(0) > SIDE || reader.getHeight(0) > SIDE) throw IOException("too large")
            val png = ByteArrayOutputStream()
            ImageIO.write(reader.read(0), "png", png)
            return NativeImage.read(png.toByteArray())
        } finally {
            reader.dispose()
        }
    }

    private companion object {
        const val MOST = 20
        const val LARGEST = 8 shl 20
        const val SIDE = 4096
    }
}
