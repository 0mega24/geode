package dev.omega24.geode.module.menu

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.MenuTips
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Times
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.back
import dev.omega24.geode.hud.row
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.world.item.ItemStack
import kotlin.math.max

/**
 * The wardrobe while you use it: you in each set, your equipment beside it, and a click wears one. Only one side is
 * the open menu, and of that only one page; the rest is what you saw last and takes one more click. After SkyHanni
 * (LGPL-2.1) and SkyCubed (MIT).
 */
class Sets private constructor(screen: GeodeMenu, outfits: Outfits, private val kind: String, private val page: Int) :
    Plan(screen) {
        private inner class Card(val kind: String, val page: Int, val column: Int, val items: List<ItemStack>) {
            val isHere = page == this@Sets.page && kind == this@Sets.kind
            val number = (page - 1) * COLUMNS + column + 1
            val isPinned = pins.isPinned(kind, number)
            val name = pins.name(kind, number) ?: Pins.name(items)
            val state = if (isHere) {
                MenuItemState.of(screen.stack(STATUS + column)).takeIf {
                    it == MenuItemState.CHOSEN
                }
            } else {
                null
            }

            /** The click that wears it, or the one that comes before that. */
            val slot get() = if (isHere) {
                STATUS + column
            } else if (page > this@Sets.page) {
                NEXT
            } else {
                BEFORE
            }
            val doll = if (kind == Outfits.ARMOR) doll(items) else null
            val pictures = if (doll == null) items.map { ItemPicture() } else emptyList()
            lateinit var tile: Tile
        }

        private val style = screen.style
        private val pins = style.pins
        private val all = listOf(Outfits.ARMOR, Outfits.EQUIPMENT).flatMap { kind ->
            outfits.pages(kind).toSortedMap().flatMap { (page, items) ->
                List(COLUMNS) { column -> List(4) { items.getOrElse(column + COLUMNS * it) { ItemStack.EMPTY } } }
                    .mapIndexed { column, set -> Card(kind, page, column, set) }
                    .filter { card -> style.empty.value || card.items.any { !it.isEmpty } }
            }
        }
        private val hasPins = all.any { it.isPinned && it.kind == kind }
        private val isShort = style.view.value == PINNED && hasPins
        private val shown = all.filter { card ->
            !isShort || card.isPinned || (card.kind != kind && all.none { it.isPinned && it.kind == card.kind })
        }
        private val lines = shown.filter { it.kind == Outfits.EQUIPMENT }
        private val linesWidth = if (lines.isEmpty()) 0 else LINE + GAP
        private val room = screen.height - 2 * Hud.STRIP_HEIGHT - TOP - PAD
        private val roomWidth = screen.width - RAIL - 2 * PAD - linesWidth
        private val most = roomWidth / (LEAST + GAP)

        /** With very many sets those of other pages are left to the page buttons. */
        private val dolls = shown.filter { it.kind == Outfits.ARMOR }.let { sets ->
            val rows = (sets.size + most - 1) / max(most, 1)
            if (rows * LOW <= room) sets else sets.filter { it.page == if (kind == Outfits.ARMOR) page else 1 }
        }
        private val beside = minOf(lines.size, room / PITCH) * PITCH

        /** Beside a tall list the models stand in more rows, so each is wider and its name fits. */
        private val columns = ((dolls.size - 1) / (beside / (LOW + GAP)).coerceAtLeast(1) + 1)
            .coerceIn(1, most.coerceAtLeast(1))
        private val highest get() = if (isShort) TALL else HIGH
        private val rows = (dolls.size + columns - 1) / columns
        private val cardWidth = (roomWidth / columns - GAP).coerceAtMost(if (isShort || beside > 0) LARGE else WIDE)
        private val cardHeight = if (rows == 0) 0 else (room / rows - GAP).coerceAtMost(highest)
        private val dollsWidth = if (dolls.isEmpty()) 0 else columns * (cardWidth + GAP)
        private val fitting = room / PITCH
        private var first = 0
        private var pointed: ItemStack? = null

        /** What was never open is not known, so there is a button that leads to it. */
        private val missing = buildList {
            val other = if (kind == Outfits.ARMOR) Outfits.EQUIPMENT else Outfits.ARMOR
            turn(screen, outfits, kind, page)?.let(::add)
            if (outfits.pages(other).isEmpty()) {
                add(Tab("Open ${TITLES.getValue(other).lowercase()}", false) { Chats.send(style.otherSets()) })
            }
            if (!isShort) {
                add(
                    Tab("Empty", style.empty.value) {
                        style.empty.value = !style.empty.value
                        screen.changed()
                    },
                )
            }
        }
        private val age = outfits.age(if (kind == Outfits.ARMOR) Outfits.EQUIPMENT else Outfits.ARMOR)

        override val buttons = listOf(BACK, BEFORE, NEXT)
        override val isWhole get() = true
        override val tip get() = pointed?.takeIf { MenuTips.hasSet() } ?: ItemStack.EMPTY
        override val order get() = (if (kind == Outfits.ARMOR) dolls else lines).map { it.slot }
        private val title = if (lines.isEmpty() || dolls.isEmpty()) TITLES.getValue(kind) else "Armor and equipment"
        private val right = missing +
            tabs(
                style,
                screen,
                kind,
                all.count { card -> card.kind == kind && card.items.any { !it.isEmpty } },
                hasPins,
                isShort,
            )
        private val used = right.sumOf { screen.font.width(it.text) + 12 }
        override val width = max(2 * PAD + dollsWidth + linesWidth - GAP, 2 * PAD + screen.font.width(title) + 6 + used)
        override val height = TOP + max(rows * (cardHeight + GAP), minOf(lines.size, fitting) * PITCH) + PAD - GAP

        private fun inSight() = dolls + lines.drop(first).take(fitting)

        override fun place(move: (Int, Int, Int) -> Unit) {
            dolls.forEachIndexed { i, card ->
                val x = PAD + i % columns * (cardWidth + GAP)
                val y = TOP + i / columns * (cardHeight + GAP)
                card.tile = Tile(x, y, x, y, cardWidth, cardHeight)
            }
            lines.drop(first).take(fitting).forEachIndexed { i, card ->
                val (x, y) = PAD + dollsWidth to TOP + i * PITCH
                card.tile = Tile(x, y, x, y, LINE, PITCH - GAP)
            }
            for (card in inSight()) {
                if (!card.isHere) continue
                tiles += card.tile
                move(STATUS + card.column, card.tile.x, card.tile.y)
            }
        }

        override fun scroll(by: Int): Boolean {
            val new = (first + by).coerceIn(0, max(lines.size - fitting, 0))
            return (new != first).also { first = new }
        }

        override fun Canvas.draw() {
            pointed = null
            back(width, height)
            text(title, PAD, PAD)
            inSight().forEach { card -> if (card.doll == null) line(card) else model(card) }
            val left = PAD + font.width(title) + 6
            tabs(screen, width - PAD, right)
            val note =
                pointed?.hoverName?.string
                    ?: age?.takeIf { it > OLD && lines.isNotEmpty() && dolls.isNotEmpty() }?.let {
                        (if (kind == Outfits.ARMOR) "equipment" else "armor") +
                            " seen ${Times.write(it).substringBefore(' ')} ago"
                    }
            if (note != null) fitted(note, left, PAD, width - PAD - used - left, Theme.dark)
        }

        private fun Canvas.model(card: Card) {
            val (x, y) = card.tile.x to card.tile.y
            val isOver = screen.isOver(card.tile)
            at(x.toFloat(), y.toFloat()) {
                row(cardWidth, cardHeight, isOver, card.state)
                text("${card.number}", 4, 4, Theme.quiet)
                val color = if (isOver || card.state != null) Theme.text else Theme.quiet
                fitted(card.name, 3, cardHeight - 12, cardWidth - 6, color, isCentered = true)
            }
            card.doll?.draw(
                graphics,
                ScreenRectangle(screen.left + x + 2, screen.top + y + 4, cardWidth - 4, cardHeight - 17),
                screen.mouseX,
                screen.mouseY,
            )
            val piece = ((screen.mouseY - screen.top - y - 6) * 4 / (cardHeight - 17)).coerceIn(0, 3)
            more(card, isOver, card.items[piece])
        }

        private fun Canvas.line(card: Card) {
            val (x, y) = card.tile.x to card.tile.y
            val isOver = screen.isOver(card.tile)
            at(x.toFloat(), y.toFloat()) {
                row(LINE, PITCH - GAP, isOver, card.state)
                val color = if (isOver || card.state != null) Theme.text else Theme.quiet
                fitted(card.name, 5, 6, ITEMS - 8, color)
                card.pictures.forEachIndexed { i, picture ->
                    if (card.items[i].isEmpty) return@forEachIndexed
                    picture.draw(graphics, card.items[i], ITEMS + i * 17, 2)
                }
            }
            more(card, isOver, card.items.getOrNull((screen.mouseX - screen.left - x - ITEMS) / 17))
        }

        private fun Canvas.more(card: Card, isOver: Boolean, item: ItemStack?) {
            val tile = card.tile
            // What is elsewhere is there, but it takes one more click.
            if (!card.isHere) {
                if (!isOver) {
                    at(tile.x.toFloat(), tile.y.toFloat()) {
                        fill(1, 1, tile.width - 2, tile.height - 2, Theme.shade)
                    }
                }
                screen.spot(screen.left + tile.x, screen.top + tile.y, tile.width, tile.height) {
                    if (card.kind == kind) Menus.click(card.slot) else Chats.send(style.otherSets())
                }
            }
            if (isOver) pointed = item?.takeIf { !it.isEmpty }
            val x = tile.x + tile.width - PIN - if (card.doll == null) 4 * 17 + 2 else 0
            pin(screen, x, tile.y, card.isPinned, isOver) {
                pins.turn(card.kind, card.number)
                screen.changed()
            }
            if (style.hasPen() && isOver && card.isHere) {
                sign(screen, "+", x - PIN - 1, tile.y + 1) { screen.edit(true, card.column) }
            }
        }

        companion object {
            const val PINNED = "pinned"
            const val COLUMNS = 9
            const val STATUS = 36
            const val BEFORE = 45
            const val BACK = 48
            const val NEXT = 53
            const val PAD = 7
            const val TOP = 20
            private const val GAP = 2
            private const val OLD = 60_000L
            private const val RAIL = 32
            private const val LEAST = 46
            private const val WIDE = 64
            private const val LARGE = 76
            private const val HIGH = 92
            private const val TALL = 112
            private const val LOW = 54
            private const val LINE = 146
            private const val ITEMS = LINE - 4 * 17 - 3
            private const val PITCH = 22
            private val PAGES by HypixelValues.pattern("menus.pages")
            val TITLES = mapOf(
                Outfits.ARMOR to "Wardrobe",
                Outfits.EQUIPMENT to "Equipment",
                Outfits.LOADOUTS to "Loadouts",
            )

            /** `Open page 3` while you have never seen it. One click turns one page. */
            fun turn(screen: GeodeMenu, outfits: Outfits, kind: String, page: Int): Tab? {
                val last = PAGES
                    .find(screen.name)
                    ?.groupValues
                    ?.get(1)
                    ?.toInt() ?: return null
                val wanted = (1..last).firstOrNull { it != page && it !in outfits.pages(kind) } ?: return null
                return Tab("Open page $wanted", false) { Menus.click(if (wanted > page) NEXT else BEFORE) }
            }

            /** `Pinned`, `All 8` and `Edit`, for sets and loadouts alike. */
            fun tabs(style: Style, screen: GeodeMenu, kind: String, count: Int, hasPins: Boolean, isShort: Boolean) =
                buildList {
                    val isEdited = screen.isEditing

                    fun show(view: String) {
                        style.view.value = view
                        screen.edit(false)
                    }
                    if (hasPins) add(Tab("Pinned", isShort && !isEdited) { show(PINNED) })
                    add(Tab("All $count", !isShort && !isEdited) { show("all") })
                    if (!style.hasPen() || isEdited || kind == Outfits.LOADOUTS) {
                        add(Tab("Edit", isEdited) { screen.edit(!isEdited) })
                    }
                }

            fun doll(items: List<ItemStack>): Doll? {
                val game = Minecraft.getInstance()
                return Doll(game.level ?: return null, game.player ?: return null, items)
            }

            fun of(screen: GeodeMenu, outfits: Outfits): Plan? {
                val (page, kind) = Outfits.PAGE.find(screen.name)?.destructured ?: return null
                if (kind != Outfits.ARMOR && kind != Outfits.EQUIPMENT) return null
                if (!screen.isEditing) return Sets(screen, outfits, kind, page.toInt())
                val how = screen.style.edit()
                return if (how ==
                    "chest"
                ) {
                    null
                } else {
                    SetsEdit(
                        screen,
                        kind,
                        page.toInt(),
                        if (kind == Outfits.ARMOR || how == "one") how else "columns",
                    )
                }
            }
        }
    }
