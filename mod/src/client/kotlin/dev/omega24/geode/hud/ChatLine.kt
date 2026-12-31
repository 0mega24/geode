package dev.omega24.geode.hud

import dev.omega24.geode.data.Values
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent

/** What a line of Geode is about, with the colour of its head. */
enum class About(val color: Char) {
    CHEST('6'),
    GIFT('a'),
    REWARD('d'),
    COMMISSION('9'),
    EVENT('e'),
    FORGE('a'),
    MINION('3'),
    TO_DO('e'),
    TODAY('2'),
    WARNING('c'),
}

/**
 * One thing in a line. [color] is the `§` code of its rarity, white for all that has none. [amount] is how [count] is
 * written; it differs only where Hypixel had rounded it.
 */
data class Thing(
    val name: String,
    val color: Char = 'f',
    val count: Long = 1,
    val amount: String = "%,d".format(count),
) {
    /** The rarest and then the most of it come first. */
    private val rank get() = RARITIES.indexOf(color)
    val text get() = "§$color$name" + if (amount == "1") "" else " §7x$amount"

    /** One and more of a thing have the same key: `1 North Star` and `5 North Stars`. */
    val key get() = if (name.endsWith("s") && !name.endsWith("ss")) name.dropLast(1) else name

    operator fun plus(more: Thing) = Thing(name, color, count + more.count)

    companion object {
        private const val RARITIES = "fa956dbc4"
        private val CODE = Regex("§.")
        private val COLOR = Regex("§([0-9a-f])")
        private val FORM by Values.pattern("chat.thing")
        private val BOOK by Values.pattern("chat.book")
        private val PLENTY by Values.pattern("chat.plenty")
        private val EXPERIENCE by Values.pattern("chat.experience")
        val ORDER = compareByDescending<Thing> { it.rank }.thenByDescending { it.count }

        /** From all the ways in which Hypixel writes it: `+25,000 Mining Experience`, `an Oil Barrel`, `Ice Bait x3`. */
        fun read(coded: String): Thing? {
            val plain = coded.replace(CODE, "").trim()
            val (before, thousands, written, after) = FORM.find(plain)?.destructured ?: return null
            val name = BOOK.find(written)?.groupValues?.get(1) ?: written
            val at = coded.indexOf(name).takeIf { it >= 0 } ?: coded.indexOf(name.substringBefore(' '))
            val color = COLOR
                .findAll(coded.substring(0, at.coerceAtLeast(0)))
                .lastOrNull()
                ?.groupValues
                ?.get(1)
                ?.single()
            val number = before.ifEmpty { after.ifEmpty { "1" } }
            val count = (number.replace(",", "").toDoubleOrNull() ?: return null) * SIZES.getValue(thousands)
            return Thing(
                name.removeSuffix(" Gemstone").replace("Gemstone ", "Gem ").replace(EXPERIENCE, "XP"),
                color?.takeIf { it in RARITIES && !PLENTY.containsMatchIn(name) } ?: 'f',
                count.toLong(),
                if (thousands.isEmpty()) "%,d".format(count.toLong()) else number + thousands,
            )
        }

        private val SIZES = mapOf("" to 1.0, "k" to 1e3, "M" to 1e6)
    }
}

/**
 * A line that Geode writes into the chat: a [head] in one colour, the [things] and what else there is to say about
 * them. [times] is how often it happened. [apart] is for things that you visit one by one.
 */
data class ChatLine(
    val about: About,
    val head: String,
    val things: List<Thing> = emptyList(),
    val times: Int = 1,
    val notes: List<String> = emptyList(),
    val apart: Boolean = false,
    val color: Char = about.color,
) {
    private val sorted = things.sortedWith(Thing.ORDER)
    private val title get() = "§$color$head" + if (times > 1) " §7x$times" else ""

    /** With `§` codes. */
    val text get() = rows().joinToString("\n")

    /** What did not fit in the line, one below the other; empty when all of it is there. */
    val rest get() = sorted.drop(shown().size).joinToString("\n") { it.text }

    fun rows(): List<String> {
        val shown = shown().map { it.text }
        val more = (things.size - shown.size).takeIf { it > 0 }?.let { "§7+$it more" }
        val end = notes.joinToString("") { " §8- $it" }
        val all = shown + listOfNotNull(more)
        if (all.isEmpty()) return listOf(title + end)
        if (apart) return all.mapIndexed { i, one -> "${if (i == 0) title else "§$color$head"}§8: $one$end" }
        return listOf("$title§8: ${all.joinToString("§8, ")}$end")
    }

    private fun shown(): List<Thing> {
        var length = 0
        return sorted.takeWhile {
            length += it.name.length + it.amount.length
            length <= LONGEST || it === sorted[0]
        }
    }

    fun component(): Component {
        val line = Component.empty().append(Theme.paint(text)).withStyle { it.withFont(ChatBox.SMALL) }
        if (rest.isEmpty()) return line
        return line.withStyle { it.withHoverEvent(HoverEvent.ShowText(Theme.paint(rest))) }
    }

    companion object {
        /** Letters of all things together: about four rows in a window of 640. */
        private const val LONGEST = 150
    }
}

/** The lines of Geode in the chat. A new one about the same thing takes the place of the one before. */
object ChatLines {
    private val said = HashMap<String, Component>()

    /** Such a line has numbers of its own, and no one needs to read it again. */
    fun isOurs(text: Component) = said.values.any { it === text }

    /** Notes that [text] is the line about [key]; the one before goes. */
    fun put(key: String, text: Component) {
        drop(key)
        said[key] = text
    }

    fun drop(key: String) {
        said.remove(key)?.let(ChatBox::remove)
    }

    /** The line about [key] stays for good, and the next one stands beside it. */
    fun close(key: String) {
        said -= key
    }
}
