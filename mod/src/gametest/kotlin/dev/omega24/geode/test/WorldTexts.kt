package dev.omega24.geode.test

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import java.util.concurrent.ConcurrentHashMap

/** The texts that are drawn in the world. */
object WorldTexts {
    /** Whether all that has a name is drawn as EntityCulling draws what is behind a wall. */
    @JvmField
    var isCulled = false
    private val seen = ConcurrentHashMap.newKeySet<String>()

    @JvmStatic
    fun add(text: String) {
        seen += text
    }

    fun now(context: ClientGameTestContext): Set<String> {
        seen.clear()
        context.settle()
        return seen.toSet()
    }
}
