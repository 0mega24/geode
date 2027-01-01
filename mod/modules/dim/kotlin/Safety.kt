package dev.omega24.geode.module.dim

import dev.omega24.geode.core.Dates
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.plain
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.decoration.ArmorStand

/** Whether nothing can hurt you while you look at a menu. It is asked in each frame of one, and looks around twice a second. */
class Safety {
    private var menu = 0
    private var next = 0L
    private var isSafe = true

    /** A place that became dangerous stays so until the next menu, so that nothing behind it flickers. */
    fun isSafe(): Boolean {
        val game = Minecraft.getInstance()
        val open = System.identityHashCode(game.gui.screen())
        val now = Dates.now()
        if (open != menu) isSafe = true
        if (open != menu || (isSafe && now >= next)) {
            menu = open
            next = now + EVERY
            isSafe =
                isSafe(Boards.place.island, Boards.sidebar.map { it.plain }) && tags(game).none(LEVEL::containsMatchIn)
        }
        return isSafe
    }

    private fun tags(game: Minecraft): List<String> {
        val player = game.player ?: return emptyList()
        return player
            .level()
            .getEntitiesOfClass(ArmorStand::class.java, player.boundingBox.inflate(NEAR, HIGH, NEAR))
            .mapNotNull { it.customName?.plain }
    }

    companion object {
        private val RUN by HypixelValues.pattern("islands.run")
        private val BOSS by HypixelValues.pattern("sidebar.slay")
        private val LEVEL by HypixelValues.pattern("mobs.level")
        private const val EVERY = 500L
        private const val NEAR = 24.0
        private const val HIGH = 8.0

        /** No island that is made for one run, and no boss of yours that lives. */
        fun isSafe(island: String, sidebar: List<String>) = !RUN.matches(island) && sidebar.none(BOSS::matches)
    }
}
