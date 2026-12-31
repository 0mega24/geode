package dev.omega24.geode.module.wheel

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.StandsFor
import dev.omega24.geode.game.Warps
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.short
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.OriginalButton
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component

/** All warps. Type a few letters and press Enter, or click one. */
class WarpScreen(private val memory: Memory, private val typed: String = "") :
    CanvasScreen("Warp"),
    CoversHud,
    StandsFor {
    override val command = "/warp"
    override val spare get() = OriginalButton.beside(left, top)
    private lateinit var field: EditBox
    private var found = emptyList<Warps>()
    private val often = Memory
        .often(Warps.entries, GROUPS) { memory.uses(WARPS, it.word) }
        .filter { memory.uses(WARPS, it.word) > 0 }

    private val left get() = (width - WIDTH) / 2
    private val rows get() = Warps.GROUPS.maxOf { group -> Warps.entries.count { it.group == group } }
    private val tall get() = TOP + (if (often.isEmpty()) 0 else HEAD + ROW + 3) + HEAD + rows * ROW + 14
    private val top get() = (height - tall) / 2

    override fun init() {
        val old = if (::field.isInitialized) field.value else typed
        field = EditBox(font, left + 58, top + 7, WIDTH - 66, 16, Component.literal("Warp"))
        field.setResponder(::search)
        field.value = old
        search(old)
        addRenderableWidget(field)
        setInitialFocus(field)
    }

    private fun search(text: String) {
        found = Warps.find(text)
        val best = found.firstOrNull()?.word.orEmpty()
        field.setSuggestion(if (text.isNotEmpty() && best.startsWith(text)) best.removePrefix(text) else "")
    }

    override fun Canvas.draw() {
        at(left.toFloat(), top.toFloat()) { tile(WIDTH, tall, Theme.panel) }
        at(left + 8f, top + 7f, 2f) { text("Warp", 0, 0) }
        var y = top + TOP
        var hint = "Type a few letters, Enter goes there. A gray place is not unlocked."
        found.firstOrNull()?.let { hint = "Enter sends /warp ${it.word}" }

        fun place(warp: Warps, column: Int, y: Int) {
            val x = left + 8 + column * COLUMN
            val lock = memory.lock(warp.word)
            val isBest = warp == found.firstOrNull()
            button(warp.title, x, y, COLUMN - 4, ROW - 2, isBest) { go(warp.word) }
            if (lock.isNotEmpty()) fill(x + 1, y + 1, COLUMN - 6, ROW - 4, Theme.shade)
            if (over(x, y, COLUMN - 4, ROW - 2)) hint = lock.ifEmpty { "Click sends /warp ${warp.word}" }
        }
        if (often.isNotEmpty()) {
            text("Often used", left + 8, y, Theme.title)
            often.forEachIndexed { i, warp -> place(warp, i, y + HEAD) }
            y += HEAD + ROW + 3
        }
        Warps.GROUPS.forEachIndexed { column, group ->
            text(group, left + 8 + column * COLUMN, y, Theme.title)
            Warps.entries.filter { it.group == group }.forEachIndexed { i, warp ->
                place(warp, column, y + HEAD + i * ROW)
            }
        }
        text(font.short(hint, WIDTH - 16), left + 8, top + tall - 12, Theme.quiet)
    }

    private fun go(word: String) {
        onClose()
        if (Chats.send("/warp $word")) memory.use(WARPS, word)
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val isEnter = event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER
        if (!isEnter || field.value.isBlank()) return super.keyPressed(event)
        // The server may know a warp that the list does not.
        go(found.firstOrNull()?.word ?: field.value.trim().removePrefix("/warp "))
        return true
    }

    companion object {
        const val WARPS = "warps"
        private const val GROUPS = 4
        private const val COLUMN = 98
        private const val WIDTH = 8 + GROUPS * COLUMN + 4
        private const val TOP = 29
        private const val HEAD = 11
        private const val ROW = 16
    }
}
