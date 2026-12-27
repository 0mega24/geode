package dev.omega24.geode.module.menu

import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.State
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.util.ARGB
import net.minecraft.world.item.ItemStack

/**
 * The wardrobe: you in each set, and a click on it wears it. Pages that you have seen stand below; a click there turns
 * to that page. The layout is that of SkyHanni (LGPL-2.1) and SkyCubed (MIT), in our look.
 */
class Sets private constructor(screen: GeodeMenu, outfits: Outfits, private val kind: String, private val page: Int) :
    Plan(screen) {
        private inner class Card(val page: Int, val column: Int, val items: List<ItemStack>) {
            val isHere = page == this@Sets.page
            val isEmpty = items.all(ItemStack::isEmpty)
            val state = if (isHere) State.of(screen.stack(STATUS + column)) else null
            val doll = if (kind == Outfits.ARMOR && !isEmpty) doll(items) else null
            val pictures = if (doll == null) items.map { ItemPicture() } else emptyList()
            lateinit var tile: Tile
        }

        private val pages = (outfits.pages(kind) - page)
            .filterValues { items -> items.any { !it.isEmpty } }
            .plus(page to outfits.pages(kind).getOrDefault(page, List(Outfits.SLOTS) { ItemStack.EMPTY }))
            .toSortedMap()
        private val footer = Footer(screen, listOf(BEFORE, BACK, NEXT), "Edit") { screen.edit(true) }
        private val cardWidth = ((screen.width - 2 * SIDE - 2 * PAD + GAP) / COLUMNS - GAP).coerceAtMost(WIDE)
        private val room = screen.height - 2 * Hud.STRIP_HEIGHT - TOP - PAD - Footer.HEIGHT
        private val shown = if (room / pages.size >= LOW) pages else pages.filterKeys { it == page }
        private val cardHeight =
            (room / shown.size - GAP).coerceAtMost(if (kind == Outfits.ARMOR) HIGH else 4 * 18 + 16)
        private val cards = shown.entries.flatMapIndexed { row, (number, items) ->
            List(COLUMNS) { column ->
                Card(number, column, List(4) { items.getOrElse(column + COLUMNS * it) { ItemStack.EMPTY } }).apply {
                    val x = PAD + column * (cardWidth + GAP)
                    val y = TOP + row * (cardHeight + GAP)
                    tile = Tile(x, y, x, y, cardWidth, cardHeight)
                }
            }
        }
        private var pointed: ItemStack? = null

        override val isWhole get() = true
        override val tip get() = pointed?.takeIf { screen.style.hasTips() } ?: ItemStack.EMPTY
        override val width = 2 * PAD + COLUMNS * (cardWidth + GAP) - GAP
        override val height = TOP + shown.size * (cardHeight + GAP) + Footer.HEIGHT + PAD

        override fun place(move: (Int, Int, Int) -> Unit) {
            for (card in cards.filter { it.isHere }) {
                tiles += card.tile
                move(STATUS + card.column, card.tile.x, card.tile.y)
            }
            footer.place(PAD, height - PAD - Footer.HEIGHT + 2, width - 2 * PAD, tiles, move)
        }

        override fun Canvas.draw() {
            pointed = null
            tile(width, height, Theme.panel)
            text(if (kind == Outfits.ARMOR) "Wardrobe" else kind, PAD, PAD)
            cards.forEach { draw(it) }
            pointed?.let { textRight(it.hoverName, width - PAD, PAD) }
            with(footer) { draw() }
        }

        private fun Canvas.draw(card: Card) {
            val (x, y) = card.tile.x to card.tile.y
            val isOver = screen.isOver(card.tile)
            val isWorn = card.state == State.CHOSEN
            val edge = if (isOver) {
                Theme.selectedTop
            } else if (isWorn) {
                Theme.aqua
            } else {
                Theme.cardEdge
            }
            at(x.toFloat(), y.toFloat()) {
                tile(cardWidth, cardHeight, if (isWorn) ARGB.color(0x28, Theme.aqua) else Theme.slot, edge, cut = 1)
                val number = "${(card.page - 1) * COLUMNS + card.column + 1}"
                text(number, 4, 4, if (card.isEmpty) Theme.dark else Theme.quiet)
                val left = (cardWidth - 16) / 2
                card.pictures.forEachIndexed { i, picture ->
                    if (!card.isEmpty) spot(left, 13 + i * 18, 16, 16, Theme.selected)
                    picture.draw(graphics, card.items[i], left, 13 + i * 18)
                }
            }
            card.doll?.draw(
                graphics,
                screen.left + x + 2,
                screen.top + y + 4,
                cardWidth - 4,
                cardHeight - 6,
                screen.mouseX,
                screen.mouseY,
            )
            // What is on another page is there, but it takes one more click.
            if (!card.isHere && !isOver) at(x.toFloat(), y.toFloat()) { fill(1, 1, cardWidth - 2, cardHeight - 2, FAR) }
            if (isOver && !card.isEmpty) pointed = card.items[piece(y)]
            if (!card.isHere) {
                screen.spot(screen.left + x, screen.top + y, cardWidth, cardHeight) {
                    Menus.click(if (card.page > page) NEXT else BEFORE)
                }
            }
        }

        /** The mouse on the head means the helmet, and so on. */
        private fun piece(y: Int) = ((screen.mouseY - screen.top - y - 6) * 4 / (cardHeight - 6)).coerceIn(0, 3)

        companion object {
            private const val PAD = 7
            private const val GAP = 2
            private const val SIDE = 6
            private const val TOP = 20
            private const val COLUMNS = 9
            private const val WIDE = 60
            private const val HIGH = 92
            private const val LOW = 62
            private const val STATUS = 36
            private const val BEFORE = 45
            private const val BACK = 48
            private const val NEXT = 53
            private const val FAR = 0x70101014

            fun doll(items: List<ItemStack>): Doll? {
                val game = Minecraft.getInstance()
                return Doll(game.level ?: return null, game.player ?: return null, items)
            }

            fun of(screen: GeodeMenu, outfits: Outfits): Sets? {
                val (page, kind) = Outfits.PAGE.find(screen.name)?.destructured ?: return null
                if (kind != Outfits.ARMOR && kind != Outfits.EQUIPMENT) return null
                return Sets(screen, outfits, kind, page.toInt())
            }
        }
    }
