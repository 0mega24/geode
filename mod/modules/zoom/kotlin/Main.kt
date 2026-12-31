package dev.omega24.geode.module.zoom

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look
import dev.omega24.geode.hud.approach
import net.minecraft.util.Util

class Main : Module() {
    override val page = SettingsPage.LOOK
    override val title = "Zoom"
    override val help = "Scroll to zoom more"

    private var level = 1f
    private var shown = 1f
    private var lastFrame = 0L

    override fun Scope.start() {
        val key by setting("key", "Zoom key", "key.keyboard.c", Kind.Key)
        val start by setting("start", "Zoom", 4, Kind.Number(2..10, unit = "x"))

        look(WorldRenderTweaks::zoom) {
            val held = GameEvents.isHeld(key)
            if (!held) level = start.toFloat()
            val now = Util.getNanos()
            // Asked more than once in a frame; the time since the last call keeps the speed the same.
            val seconds = ((now - lastFrame) / 1e9f).coerceIn(0f, 0.1f)
            lastFrame = now
            shown = approach(shown, if (held) level else 1f, seconds, 18f)
            shown
        }
        look(WorldRenderTweaks::wheel) { turn ->
            val held = GameEvents.isHeld(key)
            if (held) level = (level * if (turn > 0) 1.2f else 1 / 1.2f).coerceIn(1.5f, 40f)
            held
        }
    }
}
