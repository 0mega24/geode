package dev.omega24.geode.ui.options

import dev.omega24.geode.core.Setting
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.short
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen

/** A text, which you write in the chat line: that has history, copy and paste already. */
internal fun Canvas.chatText(clicks: Clickable, setting: Setting<*>, place: OptionPlace) {
    val value = font.short(setting.shown.ifEmpty { "write.." }, place.width - 8)
    with(clicks) {
        button(value, place.x, place.line, place.width, 14) {
            Minecraft
                .getInstance()
                .gui
                .setScreen(ChatScreen("/geode ${setting.key.replace('.', ' ')} ${setting.shown}", false))
        }
    }
}
