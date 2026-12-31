package dev.omega24.geode.module.menu

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LineText
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.centred
import dev.omega24.geode.ui.components.line
import dev.omega24.geode.ui.components.plate
import dev.omega24.geode.ui.components.sign
import dev.omega24.geode.ui.components.slots

/** A minion: what is in it and one large button, your items below, and everything that you can put in at the side. */
class Minion private constructor(screen: GeodeMenu) : PagePlan(screen) {
    private val used = STORAGE.count { !isLocked(it) && !screen.stack(it).isEmpty }
    private val size = STORAGE.count { !isLocked(it) }
    private val speed = screen
        .stack(INFO)
        .lore
        .firstNotNullOfOrNull { SPEED.find(it) }
        ?.groupValues
        ?.get(1)

    /** `You need 348 more Enchanted Leather.`, which the text breaks into two lines. */
    private val missing = screen
        .stack(NEXT)
        .lore
        .dropWhile { !it.startsWith("You need") }
        .takeWhile { it.isNotBlank() }
        .joinToString(" ")
        .removePrefix("You need ")
        .removeSuffix(".")
        .replace(" more ", " ")
    override val away = listOf(3, 5, 53)

    private fun isLocked(slot: Int) = Outfits.isPane(screen.stack(slot))

    override fun StyledComponents.content(): Box {
        val color = if (used == size) "§c" else "§7"
        return groups(
            headline(screen.name, "$color$used of $size slots used"),
            columns(
                groups(rows(inside(), take()), yours()),
                rows(PARTS.map { (slot, kind) -> part(slot, kind) } + next()),
            ),
        )
    }

    private fun StyledComponents.inside() =
        beside(
            live(STORAGE, STORED, ::isLocked),
            sign(screen.stack(INFO), speed?.let { "$it per action" }.orEmpty(), INFO),
        )

    private fun StyledComponents.take() =
        plate(centred(row(if (used == 0) "§8Take all" else "Take all")), press = Press(slot = TAKE))

    /** A place for a thing, and what is in it. */
    private fun StyledComponents.part(slot: Int, kind: String): Box {
        val stack = screen.stack(slot)
        val text = if (stack.isEmpty || Outfits.isPane(stack)) {
            LineText("§8No ${kind.lowercase()}", isBelow = true)
        } else {
            LineText(stack.hoverName.coded, note = "§7$kind", isBelow = true)
        }
        return line(stack, text, press = Press(slot = slot))
    }

    private fun StyledComponents.next(): Box {
        val note = if (missing.isEmpty()) "§aClick to upgrade" else "§c$missing missing"
        return line(screen.stack(NEXT), LineText("Next tier", note = note, isBelow = true), press = Press(slot = NEXT))
    }

    companion object {
        private const val INFO = 4
        private const val TAKE = 48
        private const val NEXT = 50
        private const val STORED = 5
        private val STORAGE = (21..25) + (30..34) + (39..43)
        private val PARTS = listOf(19 to "Fuel", 10 to "Skin", 28 to "Shipping", 37 to "Upgrade", 46 to "Upgrade")
        private val SPEED by HypixelValues.pattern("minions.speed")
        private val TITLE by HypixelValues.pattern("minions.title")

        fun of(screen: GeodeMenu) = if (TITLE.matches(screen.name) &&
            screen.size == 54 &&
            screen.stack(TAKE).plainName == "Collect All"
        ) {
            Minion(screen)
        } else {
            null
        }
    }
}
