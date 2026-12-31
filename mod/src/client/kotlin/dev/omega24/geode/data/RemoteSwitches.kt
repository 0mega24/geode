package dev.omega24.geode.data

import com.google.gson.JsonParser
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.core.log
import net.minecraft.client.Minecraft
import java.util.concurrent.CompletableFuture
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * Reads `switches.json` of the Geode repo at each start: modules that must stay off, with the reason. It is for the
 * day that a game update or a new rule makes one of them a risk. It can only switch off.
 */
object RemoteSwitches {
    private const val URL = "https://raw.githubusercontent.com/0mega24/geode/main/switches.json"

    /** The file from last time counts until the new one is here, or for good without internet. */
    fun start() {
        val file = dataDir.resolve("switches.json")
        try {
            if (file.exists()) Modules.block(read(file.readText()))
        } catch (e: RuntimeException) {
            log.warn("{} could not be read", file, e)
        }
        if (Web.isOff) return
        CompletableFuture
            .runAsync {
                val text = Web.text(URL)
                val reasons = read(text)
                file.parent.createDirectories()
                file.writeText(text)
                Minecraft.getInstance().execute { Modules.block(reasons) }
            }.exceptionally {
                log.warn("No new switches: {}", it.toString())
                null
            }
    }

    /** `{ "beams": "the reason" }` */
    fun read(text: String) =
        JsonParser
            .parseString(text)
            .asJsonObject
            .entrySet()
            .associate { it.key to it.value.asString }
}
