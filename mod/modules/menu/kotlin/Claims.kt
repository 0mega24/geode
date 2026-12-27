package dev.omega24.geode.module.menu

import dev.omega24.geode.game.FilledMenu
import dev.omega24.geode.game.SlotUse
import dev.omega24.geode.game.State

/** Says what a commission gave, once the menu shows that you have it. */
class Claims {
    private var slot = -1
    private var entry: Entry? = null

    fun used(use: SlotUse) {
        if (use.menu != MENU || State.of(use.stack) != State.CLAIM) return
        slot = use.slot?.index ?: return
        entry = Entry.of(use.stack)
    }

    fun filled(menu: FilledMenu): String? {
        val claimed = entry ?: return null
        val now = menu.slots.getOrNull(slot)
        // Until the server answers, the slot is empty or as it was.
        if (menu.title == MENU && (now == null || now.isEmpty || State.of(now) == State.CLAIM)) return null
        entry = null
        if (menu.title != MENU || claimed.rewards.isEmpty()) return null
        return "${claimed.title}§7: " + claimed.rewards.joinToString("§7, ") { it.replaceFirst("- ", "").trim() }
    }

    private companion object {
        const val MENU = "Commissions"
    }
}
