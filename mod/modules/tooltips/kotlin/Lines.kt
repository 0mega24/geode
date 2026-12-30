package dev.omega24.geode.module.tooltips

/** The kinds of text that can have a size of their own. */
enum class Size { NAME, STATS, ENCHANTS, TEXT }

/** A stat. [parts] are its brackets: what of the number comes from where, and what it is in a dungeon. */
class Cell(val name: String, val number: String, val parts: List<String> = emptyList()) {
    val text get() = "§7$name: ${(listOf(number) + parts).joinToString(" ")}"
}

/** Something installed: [sign] is the one that the game has for it, or a space. */
class Part(val kind: String, val sign: Char = ' ', val isMissing: Boolean = false)

/** What a card is made of. All texts have `§` colours. */
sealed interface Line {
    /** The same as plain lines, for all that reads a tooltip. */
    val texts: List<String>

    /** What stands beside the picture of the item. [stars] have the size of the [name]. */
    class Head(val name: String, val stars: String, val notes: List<String>) : Line {
        override val texts get() = listOf(name, stars).filter { it.isNotEmpty() } + notes
    }

    /**
     * [right] stands at the right edge. [part] is what it is about, for its box. A text that
     * [wraps] takes the width that the others need; any other line makes the card wider.
     */
    data class Words(
        val text: String,
        val size: Size,
        val right: String = "",
        val part: Part? = null,
        val wraps: Boolean = size == Size.TEXT,
        val isCalm: Boolean = false,
        /** The rarity and the type. */
        val isFoot: Boolean = isCalm,
        /** The name of a skin or a dye; it stands below the name when that is one row. */
        val isLook: Boolean = false,
        /** Where it breaks, the next rows start below its first word and not below its sign. */
        val hangs: Boolean = false,
    ) : Line {
        override val texts get() = listOf(if (right.isEmpty()) text else "$text  $right")
    }

    /** [style] is one of [Options.STATS]. */
    class Numbers(val cells: List<Cell>, val style: String) : Line {
        override val texts get() = cells.map { it.text }
    }

    /** What it counts, and the stats that you get for it. */
    class Count(val text: String, val gives: List<Cell>) : Line {
        override val texts get() = listOf(text + gives.joinToString("") { "   ${it.number} ${it.name}" })
    }

    /** In one row when there is room, or [text] below [name]. Both have the size of a description. */
    class Pair(val name: String, val text: String) : Line {
        override val texts get() = listOf("$name  $text")
    }

    /** Slots such as `§9[§a…§9]`, large ones with the items in them; [text] is the line of the game. */
    class Gems(val slots: List<String>, val isLarge: Boolean, val text: String) : Line {
        override val texts get() = listOf(text)
    }

    /** As many in a row as there is room for. */
    class Names(val names: List<String>) : Line {
        override val texts get() = listOf(names.joinToString("§7, "))
    }

    data object Gap : Line {
        override val texts get() = listOf("")
    }
}
