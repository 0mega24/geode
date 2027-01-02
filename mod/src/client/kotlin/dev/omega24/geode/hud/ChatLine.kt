package dev.omega24.geode.hud

import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.plain
import dev.omega24.geode.core.readNumber
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Message
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.contents.objects.AtlasSprite
import net.minecraft.resources.Identifier
import kotlin.math.roundToLong

/** What a line of Geode is about, with the colour of its head and an item of the game as its picture. */
enum class About(val color: Char, val picture: String) {
    CHEST('6', "chest_minecart"),
    GIFT('a', "mangrove_propagule"),
    NUCLEUS('5', "amethyst_shard"),
    REWARD('d', "bundle"),
    COMMISSION('9', "writable_book"),
    EVENT('e', "cookie"),
    RUN('c', "bone"),
    LEVEL('b', "experience_bottle"),
    FORGE('a', "lava_bucket"),
    MINION('3', "armor_stand"),
    TO_DO('e', "paper"),
    TODAY('2', "clock_00"),
    WARNING('c', "barrier"),
}

/**
 * One thing in a line. [color] is the `§` code of its rarity, white for all that has none. [amount] is how [count] is
 * written; it differs only where Hypixel had rounded it.
 */
data class Thing(val name: String, val color: Char = 'f', val count: Long = 1, val amount: String = grouped(count)) {
    /** The rarest and then the most of it come first. */
    private val rank get() = RARITIES.indexOf(color)

    /** XP is one amount, and not so many of a thing. */
    val text get() = when {
        name.substringAfterLast(' ') == "XP" && !name.startsWith("+") -> "§$color+$amount $name"
        amount == "1" -> "§$color$name"
        else -> "§$color$name §7x$amount"
    }

    /** One and more of a thing have the same key: `1 North Star` and `5 North Stars`. */
    val key get() = if (name.endsWith("s") && !name.endsWith("ss")) name.dropLast(1) else name

    operator fun plus(more: Thing) = Thing(name, color, count + more.count)

    companion object {
        private const val RARITIES = "fa956dbc4"
        private val COLOR = Regex("§([0-9a-f])")
        private val CODED = Regex("§.|.")
        private val AND = Regex(",? (?:and )?(?=\\d+x )")
        private val FORM by HypixelValues.pattern("chat.thing")
        private val BOOK by HypixelValues.pattern("chat.book")
        private val PLENTY by HypixelValues.pattern("chat.plenty")
        private val EXPERIENCE by HypixelValues.pattern("chat.experience")
        val ORDER = compareByDescending<Thing> { it.rank }.thenByDescending { it.count }

        /** All that [said] names, which is a part of [coded] without its codes; null when one of them is no thing. */
        fun all(coded: String, said: String): List<Thing>? {
            val plain = coded.plain
            return AND.split(said).map { read(cut(coded, plain.indexOf(it), it.length)) ?: return null }
        }

        /** So many letters of [coded], counted without its codes, which all stay. */
        private fun cut(coded: String, from: Int, length: Int): String {
            var at = 0
            return CODED.replace(coded) {
                if (it.value.length == 2 || at++ in from until from + length) it.value else ""
            }
        }

        /** From all the ways in which Hypixel writes it: `+25,000 Mining Experience`, `an Oil Barrel`, `Ice Bait x3`. */
        fun read(coded: String): Thing? {
            val plain = coded.plain.trim()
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
            val count = readNumber(number + thousands)?.roundToLong() ?: return null
            return Thing(
                name.removeSuffix(" Gemstone").replace("Gemstone ", "Gem ").replace(EXPERIENCE, "XP"),
                color?.takeIf { it in RARITIES && !PLENTY.containsMatchIn(name) } ?: 'f',
                count,
                if (thousands.isEmpty()) grouped(count) else number + thousands,
            )
        }
    }
}

/**
 * A line that Geode writes into the chat: a [head] in one colour, the [things] and what else there is to say about
 * them. [times] is how often it happened. [apart] is for things that you visit one by one. A click on the last of the
 * [notes] runs [click].
 */
data class ChatLine(
    val about: About,
    val head: String,
    val things: List<Thing> = emptyList(),
    val times: Int = 1,
    val notes: List<String> = emptyList(),
    val apart: Boolean = false,
    val color: Char = about.color,
    val picture: String = about.picture,
    val click: String? = null,
) {
    /** The colours of a level up are those of stats and no rarities, so it keeps the order of Hypixel. */
    private val sorted = if (about == About.LEVEL) things else things.sortedWith(Thing.ORDER)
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
        if (isApart) return all.mapIndexed { i, one -> "${if (i == 0) title else "§$color$head"}§8: $one$end" }
        return listOf("$title§8: ${all.joinToString("§8, ")}$end")
    }

    private val isApart get() = when (ChatLines.together) {
        ChatLines.Together.FITS -> apart
        ChatLines.Together.ONE -> false
        ChatLines.Together.EACH -> true
    }

    private fun shown(): List<Thing> {
        var length = 0
        return sorted.takeWhile {
            length += it.name.length + it.amount.length
            length <= LONGEST || it === sorted[0]
        }
    }

    /** In small letters, but for a level up, which is rare and worth reading. */
    fun component(): Component {
        val line = Component.empty().withStyle { if (about == About.LEVEL) it else it.withFont(ChatBox.SMALL) }
        rows().forEachIndexed { i, row ->
            if (i > 0) line.append("\n")
            if (ChatLines.look == ChatLines.ChatLineStyle.PICTURE) line.append(picture()).append(" ")
            val button = notes.lastOrNull()?.takeIf { click != null }.orEmpty()
            line.append(Theme.paint(row.removeSuffix(button)))
            if (click != null) line.append(button(button, click))
        }
        if (rest.isEmpty()) return line
        return line.withStyle { it.withHoverEvent(HoverEvent.ShowText(Theme.paint(rest))) }
    }

    private fun button(text: String, click: String) = Component.empty().append(Theme.paint(text)).withStyle {
        it
            .withClickEvent(ClickEvent.RunCommand(click))
            .withHoverEvent(HoverEvent.ShowText(Theme.paint("§fClick: $click")))
    }

    private fun picture() = Component.`object`(
        AtlasSprite(Identifier.withDefaultNamespace("items"), Identifier.withDefaultNamespace("item/$picture")),
        Component.empty(),
    )

    companion object {
        /** Letters of all things together: about four rows in a window of 640. */
        private const val LONGEST = 150
    }
}

/** The lines of Geode in the chat. A new one about the same thing takes the place of the one before. */
object ChatLines {
    enum class ChatLineStyle(val word: String) { PLAIN("plain"), PICTURE("small icon") }

    /** Whether things stand in one line. [FITS] is one line, but a line each for what you visit one by one. */
    enum class Together(val word: String) { FITS("auto"), ONE("one line"), EACH("separate") }

    var look = ChatLineStyle.PLAIN
    var together = Together.FITS
    private val said = HashMap<String, Message>()

    /** What the lines about one commission go by, from the day that it is done until you have its rewards. */
    fun commission(title: String) = "commission ${title.lowercase()}"

    /**
     * Whether [message] is one of these lines: it has numbers of its own, and no one needs to read it again. Heads, hovers
     * and rules of the user change it on its way, so from now on [message] tells how it stands in the chat.
     */
    fun takes(message: Message): Boolean {
        val key = said.entries.find { it.value.text === message.text }?.key ?: return false
        said[key] = message
        return true
    }

    /** Notes that [text] is the line about [key]; the one before goes. */
    fun put(key: String, text: Component) = put(key, Message(text))

    fun put(key: String, message: Message) {
        said[key]?.shown?.let { old -> ChatChanges.change(old) { said[key]?.shown } }
        said[key] = message
    }

    /** The line about [key] as it stands in the chat. */
    fun line(key: String) = said[key]?.shown

    /** A line of Hypixel that was held back, as it came. The rest of Geode has read it already. */
    fun back(text: Component) = Minecraft
        .getInstance()
        .gui.hud.chat
        .addServerSystemMessage(text)

    fun drop(key: String) {
        said.remove(key)?.let { ChatChanges.remove(it.shown) }
    }

    /** The line about [key] stays for good, and the next one stands beside it. */
    fun close(key: String) {
        said -= key
    }
}
