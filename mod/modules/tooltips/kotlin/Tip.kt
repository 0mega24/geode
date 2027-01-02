package dev.omega24.geode.module.tooltips

import dev.omega24.geode.core.plain
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.styled
import dev.omega24.geode.hud.Beside
import dev.omega24.geode.hud.TallTooltip
import dev.omega24.geode.ui.components.pieces
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemStack
import java.util.Collections
import java.util.IdentityHashMap

/** What a card depends on besides the item: the keys that are down, and the screen. */
data class Sight(val hasAlt: Boolean, val hasShift: Boolean, val screen: Screen)

/**
 * The tooltip of the [stack] under the mouse. [item] is null for a button. What we [always] add to it and what we say
 * [onShift] stays while you point at it; its card is made again when the lines of the game or what you see are other
 * ones.
 */
class Tip(
    val stack: ItemStack,
    private val item: Item?,
    private val writer: Writer,
    private val options: Options,
    private val always: List<Block> = emptyList(),
    private val onShift: List<Block> = emptyList(),
) {
    private var make: ((List<FormattedCharSequence>) -> Card)? = null
    private var card: Card? = null
    private var others = emptyList<Component>()
    private var sight: Sight? = null

    /** The lines of the game that the card is made from. */
    var from: List<Component>? = null
        private set

    /** What the tooltip has while the card is not drawn yet, and how to know it again. */
    var shown = emptyList<Component>()
        private set
    private var texts: Set<FormattedCharSequence> = emptySet()

    fun lay(lines: List<Component>, sight: Sight) {
        if (from == lines && this.sight == sight) return
        from = lines.toList()
        this.sight = sight
        val plain = write(lines, isAdvice = false)
        val written = if (sight.hasShift) write(lines, isAdvice = true) else plain
        val hint = if (sight.hasAlt || sight.hasShift) null else hint(plain)
        val frame = Frame(
            options,
            sight.screen,
            written.rarity,
            written.chroma,
            item?.let { Thing { stack } },
            item?.data ?: CompoundTag(),
            lines.filter(::isSpecial).associateBy { clean(it.coded) },
            isWhole = sight.hasAlt,
            ::thing,
        )
        val own = if (sight.hasAlt) written.whole else written.short
        val font = Minecraft.getInstance().font.splitter
        val new = { others: List<FormattedCharSequence> ->
            Card(Layout(own, hint?.let(::ink), frame, font, others), frame)
        }
        make = new
        card = new(emptyList())
        others = emptyList()
        shown = card?.texts.orEmpty()
        texts = shown.mapTo(Collections.newSetFromMap(IdentityHashMap())) { it.visualOrderText }
    }

    private fun write(lines: List<Component>, isAdvice: Boolean): Writer.Written {
        if (item == null) return button(lines.map { it.styled }).let { Writer.Written(it, it, null, Chroma.ALL) }
        val now = Item(lines.map { clean(it.coded) }, item.data, item.games, item.twice)
        return writer.write(now, options, if (isAdvice) always + onShift else always, isAdvice)
    }

    private fun thing(id: String) = SkyItems.catalog
        ?.items
        ?.get(id)
        ?.let { Thing(it.rarity) { SkyItems.stack(it.id) } }

    /** Which keys say more, when you want to know. */
    private fun hint(written: Writer.Written): String? {
        fun said(lines: List<Line>) =
            lines.flatMap { it.texts }.joinToString("", transform = String::plain).filterNot(Char::isWhitespace)
        val hasWhole = options.wholeKey.isNotEmpty() && said(written.whole) != said(written.short)
        val hasAdvice = options.adviceKey.isNotEmpty() && onShift.isNotEmpty()
        val hints = listOfNotNull(
            if (hasWhole) "§f${Keys.name(options.wholeKey)}§8 full tooltip" else null,
            if (hasAdvice) "§f${Keys.name(options.adviceKey)}§8 details" else null,
        )
        return if (!options.hasHint || hints.isEmpty()) null else hints.joinToString("   ")
    }

    /** A `§` colour cannot say it: letters that flicker, or a bar out of crossed out spaces. */
    private fun isSpecial(line: Component) =
        line.pieces().any { (_, style) -> style.isObfuscated || style.isStrikethrough }

    /** False when these [texts] are not those of this item. What is not ours is of other mods, and stands below. */
    fun draw(
        graphics: GuiGraphicsExtractor,
        texts: List<FormattedCharSequence>,
        beside: Beside?,
        x: Int,
        y: Int,
    ): Boolean {
        if (!isOurs(texts)) return false
        val others = others(texts)
        val said = others.map { Paint.text(it) } // A mod may make its lines anew in every frame.
        if (said != this.others) card = make?.invoke(others)
        this.others = said
        show(graphics, card ?: return false, beside, x, y)
        return true
    }

    /** The game has one empty text for all. */
    private fun isOurs(texts: List<FormattedCharSequence>) =
        texts.any { it in this.texts && it !== FormattedCharSequence.EMPTY } ||
            (texts.isNotEmpty() && squeezed(texts[0]) == squeezed(shown[0].visualOrderText))

    /** REI breaks long lines into rows of its own, which are still ours. */
    private fun others(texts: List<FormattedCharSequence>): List<FormattedCharSequence> {
        val others = texts.filterNot { it in this.texts }
        if (texts.size - others.size >= shown.size) return others
        val ours = shown.joinToString("") { squeezed(it.visualOrderText) }
        return others.filterNot { squeezed(it) in ours }
    }

    private fun squeezed(text: FormattedCharSequence) = Paint.text(text).string.filterNot(Char::isWhitespace)

    /**
     * Where a button wants it, else beside the mouse, where there is room. The server sends an item again while you read, but the slot stays: it is
     * the key of how far you scrolled. With another key down it is another text, which starts at its top.
     */
    private fun show(graphics: GuiGraphicsExtractor, card: Card, beside: Beside?, mouseX: Int, mouseY: Int) {
        val window = Minecraft.getInstance().window
        val scale = window.guiScale
        val room = TallTooltip.room(window.guiScaledHeight)
        val (width, height) = listOf(card.width, card.height).map { (it + scale - 1) / scale }
        val (x, y) = beside?.place(window.guiScaledWidth, room, width, height)?.let { it.x * scale to it.y * scale }
            ?: atMouse(card, mouseX, mouseY, room)
        val key = listOf(Menus.pointed ?: card.texts.firstOrNull()?.string, sight?.hasAlt, sight?.hasShift)
        val (at, most) = card.draw(graphics, x, y, key)
        TallTooltip.seen
            ?.invoke(
                TallTooltip
                    .Seen(y, y + card.height, room * scale, at, most, TallTooltip.Ours(x..x + card.width, beside)),
            )
    }

    private fun atMouse(card: Card, mouseX: Int, mouseY: Int, room: Int): Pair<Int, Int> {
        val window = Minecraft.getInstance().window
        val scale = window.guiScale
        val edge = Layout.EDGE * scale
        val right = (mouseX + BESIDE) * scale
        val hasRoom = right + card.width <= window.guiScaledWidth * scale - edge
        val x = if (hasRoom) right else maxOf(edge, (mouseX - BESIDE) * scale - card.width)
        return x to ((mouseY - BESIDE) * scale).coerceIn(edge, maxOf(edge, room * scale - edge - card.height))
    }

    private companion object {
        /** How far from the mouse. */
        const val BESIDE = 10
    }
}
