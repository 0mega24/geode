package dev.omega24.geode.module.menu

import dev.omega24.geode.core.pairs
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Icons
import dev.omega24.geode.game.plainName
import dev.omega24.geode.ui.components.Tag

/** A menu that you open from the inventory. [tree] is the slot in it that you want, on which the mouse then stands. */
class Jump private constructor(
    val name: String,
    val command: String,
    val picture: String = command,
    val tree: Int? = null,
) {
    companion object {
        const val LOADOUTS = "/loadout"

        // Each was seen to open its menu in a recording. The trees have no command of their own there.
        private val JUMPS = listOf(
            Jump("Stats", "/stats"),
            Jump("Pets", "/pets"),
            Jump("Wardrobe", "/wd", "/wardrobe"),
            Jump("Equipment", "/equipment"),
            Jump("HotM loadout", LOADOUTS, "/hotm", Loadouts.HOTM),
            Jump("HotF loadout", LOADOUTS, "/hotf", Loadouts.HOTF),
            Jump("Loadouts", LOADOUTS),
            Jump("Storage", "/storage"),
        )

        /** All of them, as the setting has them. */
        val NAMES = JUMPS.map { it.name }
        val ALL = NAMES.joinToString()

        /** Those with these [names], in your order. */
        fun of(names: String) = names
            .split(',')
            .mapNotNull { name -> JUMPS.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) } }
            .distinct()
    }
}

/** What you reach from the inventory. One press is one command. */
class Quicks(private val style: Style) {
    private val hasSide = style.hasQuick() && !style.hasCraft()
    private val jumps = if (hasSide && style.beside() == "shortcuts") Jump.of(style.jumps()) else emptyList()

    /** Jumps or loadouts, where the crafting grid was. */
    val beside = when {
        jumps.isNotEmpty() -> jumps.map(::tag)
        hasSide && style.beside() == "loadouts" -> sets()
        else -> emptyList()
    }

    /** Your own buttons. What stands in [beside] already is not here a second time. */
    val buttons = if (style.hasQuick()) {
        pairs(style.buttons())
            .filter { (_, command) -> jumps.none { it.tree == null && it.command == command } }
            .map { (name, command) -> Tag(Icons.of(command), name) { Chats.send(command) } }
    } else {
        emptyList()
    }

    private fun tag(jump: Jump) = Tag(Icons.of(jump.picture), jump.name) {
        if (Chats.send(jump.command) && jump.tree != null) style.outfits.wanted = -jump.tree
    }

    /** The click in the menu is yours, and the menu shows where. */
    private fun sets() = style.outfits.cards
        .sortedBy { !style.pins.isPinned(Outfits.LOADOUTS, it.number) }
        .take(MOST)
        .map { card ->
            val name = style.pins.name(Outfits.LOADOUTS, card.number) ?: card.stack.plainName
            Tag(card.stack, name, card.isWorn) {
                if (Chats.send(Jump.LOADOUTS)) style.outfits.wanted = card.number
            }
        }
        // Their names are known once you had the menu open.
        .ifEmpty { listOf(Tag(Icons.of(Jump.LOADOUTS), "Loadouts") { Chats.send(Jump.LOADOUTS) }) }

    companion object {
        /** So many stand below each other beside your equipment. */
        const val MOST = 4
    }
}
