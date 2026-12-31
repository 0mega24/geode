package dev.omega24.geode.module.board

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.readNumber
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.BoardLines

/**
 * The powder in your Heart of the Mountain, from what a reset would give back, as SkyHanni does it (LGPL-2.1,
 * HotmData).
 */
class SpentPowder(private val file: ProfileFile = ProfileFile("powder_spent.json")) {
    fun start(scope: Scope) = with(scope) {
        Menus.filled.listen { menu ->
            if (menu.title != "Heart of the Mountain") return@listen
            menu.slots.firstOrNull { it.hoverName.plain == "Reset Heart of the Mountain" }?.let { read(it.lore) }
        }
        Chats.heard.listen { if (RESET.containsMatchIn(it.plain)) read(emptyList()) }
    }

    /** A kind that [lore] does not name has nothing in the tree. */
    fun read(lore: List<String>) {
        val found = lore.mapNotNull(SPENT::find).associate { it.groupValues[2] to readNumber(it.groupValues[1]) }
        val new = KINDS.associateWith { found[it]?.toLong() ?: 0 }
        if (new == KINDS.associateWith(::of)) return
        file.change { new.forEach(::addProperty) }
        BoardLines.changed.send(Unit)
    }

    fun of(kind: String) = file.json[kind]?.asLong

    private companion object {
        val KINDS = listOf("Mithril", "Gemstone", "Glacite")
        val SPENT by HypixelValues.pattern("mining.spent_powder")
        val RESET by HypixelValues.pattern("mining.tree_reset")
    }
}
