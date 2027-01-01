package dev.omega24.geode.module.wheel

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.StandsFor
import dev.omega24.geode.game.Warps
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.PageTip
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.Rail
import dev.omega24.geode.ui.components.StillParts
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.field
import dev.omega24.geode.ui.components.plate
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.input.KeyEvent

/** All warps. Type a few letters and press Enter, or click one. */
class WarpScreen(private val memory: Memory, typed: String = "") :
    CanvasScreen("Warp"),
    CoversHud,
    StandsFor {
    override val command = "/warp"
    override val spare get() = page.spare
    private var found = emptyList<Warps>()
    private val often = Memory
        .often(Warps.entries, GROUPS) { memory.uses(WARPS, it.word) }
        .filter { memory.uses(WARPS, it.word) > 0 }
    private val page = MenuPage(
        Rail(hasSpare = true),
        WIDTH..WIDTH,
        still = StillParts(top = { groups(headline("Warp", "§7${hint()}"), field(search, "Type a few letters")) }),
    ) { lists() }
    private val search = EditBox(Minecraft.getInstance().font, 0, 0, 10, 9, title).apply {
        setBordered(false)
        setResponder(::find)
    }

    init {
        search.value = typed
    }

    override fun init() {
        addWidget(search)
        setInitialFocus(search)
    }

    private fun find(text: String) {
        found = Warps.find(text)
        val best = found.firstOrNull()?.word.orEmpty()
        search.setSuggestion(if (text.isNotEmpty() && best.startsWith(text)) best.removePrefix(text) else "")
        page.renew()
    }

    override fun Canvas.draw() = page.draw(this, this@WarpScreen)

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double) = page.wheel(amount)

    private fun hint() = found.firstOrNull()?.let { "Enter sends /warp ${it.word}" }
        ?: "Enter goes to what you typed. A dark place is not unlocked."

    private fun StyledComponents.lists(): Box {
        val all = grid(
            Warps.GROUPS.map { group -> list(group, Warps.entries.filter { it.group == group }.map { place(it) }) },
            GROUPS,
        )
        if (often.isEmpty()) return all
        return groups(list("Often used", listOf(grid(often.map { place(it) }, GROUPS))), all)
    }

    private fun StyledComponents.place(warp: Warps): Box {
        val lock = memory.lock(warp.word)
        val state = when {
            lock.isNotEmpty() -> MenuItemState.LOCKED
            warp == found.firstOrNull() -> MenuItemState.CHOSEN
            else -> null
        }
        val tip = PageTip(lock.ifEmpty { "Click sends /warp ${warp.word}" })
        return plate(row(if (lock.isEmpty()) warp.title else "§7${warp.title}"), state, Press(tip) { go(warp.word) })
    }

    private fun go(word: String) {
        onClose()
        if (Chats.send("/warp $word")) memory.use(WARPS, word)
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val isEnter = event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER
        if (!isEnter || search.value.isBlank()) return super.keyPressed(event)
        // The server may know a warp that the list does not.
        go(found.firstOrNull()?.word ?: search.value.trim().removePrefix("/warp "))
        return true
    }

    companion object {
        const val WARPS = "warps"
        private const val GROUPS = 4

        /** In pixels of the game. */
        private const val WIDTH = 420
    }
}
