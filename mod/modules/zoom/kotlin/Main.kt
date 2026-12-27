package dev.omega24.geode.module.zoom

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Look.look
import dev.omega24.geode.hud.approach
import net.minecraft.client.Minecraft

class Main : Module() {
    override val page = Page.LOOK
    override val title = "Zoom"
    override val help = "Hold the key to zoom in and turn the wheel for more. Your hotbar slot stays"

    private var level = 1f
    private var shown = 1f
    private var lastFrame = 0L

    override fun Scope.start() {
        val key by setting("key", "Key to hold", "key.keyboard.c", Kind.Key)
        val start by setting("start", "Zoom when you press it", 4, Kind.Number(2..10, unit = "x"))

        fun isHeld(): Boolean {
            if (Minecraft.getInstance().gui.screen() != null || key.isEmpty()) return false
            val code = InputConstants.getKey(key)
            return code.type == InputConstants.Type.KEYBOARD && InputConstants.isKeyDown(code.value)
        }
        look(Look::zoom) {
            val held = isHeld()
            if (!held) level = start.toFloat()
            val now = System.nanoTime()
            // Asked more than once in a frame; the time since the last call keeps the speed the same.
            val seconds = ((now - lastFrame) / 1e9f).coerceIn(0f, 0.1f)
            lastFrame = now
            shown = approach(shown, if (held) level else 1f, seconds, 18f)
            shown
        }
        look(Look::wheel) { turn ->
            val held = isHeld()
            if (held) level = (level * if (turn > 0) 1.2f else 1 / 1.2f).coerceIn(1.5f, 40f)
            held
        }
    }
}
