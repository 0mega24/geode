package dev.omega24.geode.hud

import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.plainName
import dev.omega24.geode.game.skyId
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack

/** What is open and what you hold now, for the parts that go away with it. Read once for each frame. */
object Behind {
    internal const val CHAT = 1
    internal const val TAB = 2
    internal const val DEBUG = 4

    /** For [Style.HAND]: whatever you hold. */
    const val ANY = "any"

    /** Whether you edit the parts now: then you see them all. */
    var isEdited = false
    private var open = 0
    private var stack: ItemStack? = null
    private var held = ""

    internal fun read(game: Minecraft) {
        open = (if (ChatBox.isOpen) CHAT else 0) +
            (if (game.options.keyPlayerList.isDown) TAB else 0) +
            (if (game.debugEntries.isOverlayVisible) DEBUG else 0)
        val now = game.player?.mainHandItem
        if (now === stack) return
        stack = now
        held = now?.plainName.orEmpty()
    }

    internal fun hides(part: HudPart): Boolean {
        if (isEdited || part.home == Zone.OVER) return false
        val look = part.look
        return look.behind and open != 0 || (look.held.isNotEmpty() && look.held.none { held.contains(it, true) })
    }

    /** What you hold, without its reforge and stars; empty for nothing. */
    val item: String get() {
        val stack = Minecraft.getInstance().player?.mainHandItem ?: return ""
        if (stack.isEmpty) return ""
        return SkyItems.name(stack.skyId).takeIf { it.isNotEmpty() && it in stack.plainName } ?: stack.plainName
    }
}
