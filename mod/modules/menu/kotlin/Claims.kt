package dev.omega24.geode.module.menu

import dev.omega24.geode.game.FilledMenu
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.SlotUse
import dev.omega24.geode.hud.About
import dev.omega24.geode.hud.ChatLine
import dev.omega24.geode.hud.Thing

/** Says what a commission gave, once the menu shows that you have it. */
class Claims {
    private var slot = -1
    private var entry: Entry? = null

    fun used(use: SlotUse) {
        if (use.menu != Tasks.MENU || MenuItemState.of(use.stack) != MenuItemState.CLAIM) return
        slot = use.slot?.index ?: return
        entry = Entry.of(use.stack)
    }

    fun filled(menu: FilledMenu): ChatLine? {
        val claimed = entry ?: return null
        val now = menu.slots.getOrNull(slot)
        // Until the server answers, the slot is empty or as it was.
        if (menu.title == Tasks.MENU &&
            (now == null || now.isEmpty || MenuItemState.of(now) == MenuItemState.CLAIM)
        ) {
            return null
        }
        entry = null
        if (menu.title != Tasks.MENU) return null
        return ChatLine(
            About.COMMISSION,
            claimed.title.replace(CODE, "").trim(),
            claimed.rewards.mapNotNull(Thing::read),
        )
    }

    private companion object {
        val CODE = Regex("§.")
    }
}
