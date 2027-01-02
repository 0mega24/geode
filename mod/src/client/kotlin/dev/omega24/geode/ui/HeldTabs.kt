package dev.omega24.geode.ui

import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.ChatInput
import dev.omega24.geode.hud.ChatTab
import dev.omega24.geode.hud.OpenTabs
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen

/** The tabs of the open chat stay below the mouse while you click through them or choose from their list. */
internal object HeldTabs {
    /** What stood in the line and in the search in the last frame. */
    private var wrote: Any? = null

    /** At the end of a frame, so that all of it has one height. When you write they come down to the messages. */
    fun look(screen: Screen, x: Int, y: Int) {
        val words = screen.children().firstNotNullOf { it as? EditBox }.value to ChatBox.words
        if (words == wrote) hold(screen, x, y) else ChatInput.hold(false)
        wrote = words
    }

    fun hold(screen: Screen, x: Int, y: Int) {
        val top = OpenTabs.top(screen.height - ChatInput.HIGH)
        val isOnTabs = OpenTabs.areShown && x < ChatBox.right && y in top until top + ChatTab.PITCH
        ChatInput.hold(isOnTabs || DropDown.isOpen)
    }
}
