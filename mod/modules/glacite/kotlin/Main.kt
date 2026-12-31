package dev.omega24.geode.module.glacite

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Weight
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.approach
import net.minecraft.util.Util

/** The Glacite Tunnels and the Mineshafts: ice on the screen while you get cold, and one alert before you freeze. */
class Main : Module() {
    override val page = SettingsPage.MINING
    override val title = "Glacite and mineshafts"

    private val cold = Cold(Dates::now)
    private var ice = 0f
    private var last = 0L

    override fun Scope.start() {
        val shows by switch("ice", "Ice on the screen when cold")
        val from by setting("from", "Ice starts at this cold", 25, Kind.Number(0..95, 5))
        val most by setting("most", "Strongest ice", 100, Kind.Number(10..100, 10, "%"))
        val tell by setting("cold", "You get cold", Weight.BIG.word, Weight.KIND)
        val limit by setting("limit", "Tell me at this cold", 50, Kind.Number(5..95, 5))
        Boards.sidebarChanged.listen { lines ->
            if (cold.read(lines.map { it.plain }, limit)) {
                Alerts
                    .raise("§bYour cold is at ${cold.degrees}", Weight.of(tell))
            }
        }
        Chats.heard.listen { cold.hear(it.plain) }
        GameEvents.world.listen { cold.warm() }
        look(WorldRenderTweaks::ice) {
            val now = Util.getNanos()
            val seconds = ((now - last) / 1e9f).coerceIn(0f, LONGEST)
            last = now
            val wanted = if (shows) (cold.degrees - from).coerceAtLeast(0) / (100f - from) * most / 100 else 0f
            ice = approach(ice, wanted, seconds, RATE)
            ice
        }
    }

    private companion object {
        /** A frame after a break is not a jump. */
        const val LONGEST = 0.1f
        const val RATE = 3f
    }
}
