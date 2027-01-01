package dev.omega24.geode.module.menu

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.MenuTips
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Times
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Space
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.Picture
import dev.omega24.geode.ui.components.Placed
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.Tip
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.centred
import dev.omega24.geode.ui.components.figure
import dev.omega24.geode.ui.components.itemTip
import dev.omega24.geode.ui.components.link
import dev.omega24.geode.ui.components.middle
import dev.omega24.geode.ui.components.oneOf
import dev.omega24.geode.ui.components.pin
import dev.omega24.geode.ui.components.placed
import dev.omega24.geode.ui.components.plate
import dev.omega24.geode.ui.components.slot
import dev.omega24.geode.ui.components.slots
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack

/** A set as you saw it last. Its [number] counts through all pages. */
class SeenSet(val kind: String, val page: Int, val column: Int, val items: List<ItemStack>) {
    val number = (page - 1) * Sets.COLUMNS + column + 1
    val isEmpty = items.all { it.isEmpty }
    val names get() = items.filter { !it.isEmpty }.map { it.hoverName.string }

    companion object {
        /** All that you ever saw: the armor first. */
        fun all(outfits: Outfits) = Sets.SIDES.flatMap { kind ->
            outfits.pages(kind).toSortedMap().flatMap { (page, items) ->
                List(Sets.COLUMNS) { column ->
                    SeenSet(
                        kind,
                        page,
                        column,
                        List(4) { items.getOrElse(column + Sets.COLUMNS * it) { ItemStack.EMPTY } },
                    )
                }
            }
        }
    }
}

/**
 * One that is too long is small; then it loses whole words while it is still the only one of [all] with that name. With
 * no room for that it ends with dots, and begins with a word that the others do not have. All that have the same [need]
 * get small together.
 */
fun StyledComponents.setName(name: String, all: List<String>, color: String, need: Int = 0): Box {
    val shorter = Pins.shorter(name, all)
    val cut = shorter.firstOrNull { ' ' !in it } ?: shorter.lastOrNull() ?: name
    val small = (listOf(name) + shorter + cut).map { row(color + it, isSmall = true) }
    val full = row(color + name)
    return Box(maxOf(need, full.need), lay = full.lay).or(small.reduceRight(Box::or)).modest
}

/**
 * The wardrobe while you use it: you in each set, your equipment beside it, and a click wears one. Only one side is
 * the open menu, and of that only one page; the rest is what you saw last and takes one more click. After SkyHanni
 * (LGPL-2.1) and SkyCubed (MIT).
 */
class Sets private constructor(screen: GeodeMenu, outfits: Outfits, private val kind: String, private val page: Int) :
    PagePlan(screen) {
        private val style = screen.style
        private val pins = style.pins
        private val all = SeenSet.all(outfits)
        private val filled = all.filter { it.kind == kind && !it.isEmpty }
        private val hasPins = all.any { it.kind == kind && it.isPinned() && it.isWanted() }
        private val isShort = style.view.value == PINNED && hasPins
        private val shown = all.filter { set ->
            val isOther = set.kind != kind && all.none { it.kind == set.kind && it.isPinned() }
            set.isWanted() && (!isShort || set.isPinned() || isOther)
        }
        private val models = shown.filter { it.kind == Outfits.ARMOR }
        private val lines = shown.filter { it.kind == Outfits.EQUIPMENT }
        private val size = ModelSize(models.size, lines.size)
        private val names = shown.map { it.name() }
        private val title = if (lines.isEmpty() || models.isEmpty()) TITLES.getValue(kind) else "Armor and equipment"

        /** What can stand beside the title: how old the other side is, and the name of the piece under the mouse. */
        private val notes = listOf(age(outfits)) + shown.flatMap { it.names }.distinct()

        /** Which of them does now. A piece says so in each picture that it is under the mouse. */
        private var told = 0
        private val tabs = missing(outfits) + tabs(style, screen, kind, filled.size, hasPins, isShort)
        override val order = (if (kind == Outfits.ARMOR) models else lines).map { slot(it) }
        override val away = listOf(BACK, BEFORE, NEXT)
        override val widths get() = 160..600

        /** The dye of a set says only that a click wears it. */
        override val tip get() = if (screen.hovered?.index in STATUS until BEFORE) ItemStack.EMPTY else super.tip

        private fun SeenSet.isPinned() = pins.isPinned(kind, number)

        private fun SeenSet.name() = pins.name(kind, number) ?: Pins.name(items)

        private fun SeenSet.isWanted() = style.empty.value || !isEmpty

        private fun SeenSet.isHere() = page == this@Sets.page && kind == this@Sets.kind

        /** The click that wears it, or the one that comes before that. */
        private fun slot(set: SeenSet) = when {
            set.isHere() -> STATUS + set.column
            set.page > page -> NEXT
            else -> BEFORE
        }

        /** What was never open is not known, so there is a button that leads to it. */
        private fun missing(outfits: Outfits) = buildList {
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

        private fun age(outfits: Outfits): String {
            val (other, name) = if (kind ==
                Outfits.ARMOR
            ) {
                Outfits.EQUIPMENT to "equipment"
            } else {
                Outfits.ARMOR to "armor"
            }
            val age = outfits.age(other)?.takeIf { it > OLD && lines.isNotEmpty() && models.isNotEmpty() } ?: return ""
            return "$name seen ${Times.write(age).substringBefore(' ')} ago"
        }

        override fun StyledComponents.content(): Box {
            val parts = listOfNotNull(
                models.takeIf { it.isNotEmpty() }?.let { all -> middle(grid(all.map { model(it) }, size.columns)) },
                lines.takeIf { it.isNotEmpty() }?.let { all -> rows(all.map { line(it) }) },
            )
            return if (parts.isEmpty()) head() else groups(head(), columns(*parts.toTypedArray()))
        }

        /** The buttons stand below the title where there is no room beside it. */
        private fun StyledComponents.head(): Box {
            val buttons = tabs.map { button(it.text, it.isOn, click = it.click) }
            val note = oneOf(notes.map { row("§8$it") }) { told.also { told = 0 } }.modest
            val words = pictured(row(title), note)
            return headline(words, beside(*buttons.toTypedArray())).or(groups(headline(title), flow(buttons)))
        }

        /** The number and the dot stand in the corners beside the head. */
        private fun StyledComponents.model(set: SeenSet): Box {
            val doll = doll(set.items)
            val figure = figure(size.wide, size.high, set.items.map(::tip)) { graphics, at ->
                doll?.draw(graphics, at, screen.mouseX, screen.mouseY)
            }
            val parts = listOf(
                Placed(0, 0, size.wide, figure),
                Placed(0, 0, size.wide, ends(row("§7${set.number}"), signs(set))),
                Placed(-Space.NEAR, size.high + Space.NEAR, size.wide + 2 * Space.NEAR, centred(name(set))),
            )
            return card(set, placed(size.wide, parts))
        }

        private fun StyledComponents.line(set: SeenSet): Box {
            val name = placed(NAME, listOf(Placed(0, 0, NAME, name(set))))
            val pieces = slots(set.items.map { slot(it, press = Press(tip(it))) }, set.items.size)
            return card(set, beside(name, pieces, signs(set)))
        }

        /** What is elsewhere is there, but it is darker and takes one more click. */
        private fun StyledComponents.card(set: SeenSet, inside: Box): Box {
            val press = if (set.isHere()) {
                Press(slot = slot(set))
            } else {
                Press { if (set.kind == kind) Menus.click(slot(set)) else Chats.send(style.otherSets()) }
            }
            return plate(inside, state(set), press, Space.NEAR, isDim = !set.isHere())
        }

        private fun state(set: SeenSet) =
            MenuItemState.CHOSEN.takeIf { set.isHere() && MenuItemState.of(screen.stack(slot(set))) == it }

        /** A small one is as high as the others, or the cards of a row would end at different places. */
        private fun StyledComponents.name(set: SeenSet) =
            beside(row(""), setName(set.name(), names, if (state(set) == null) "§7" else "§f")).modest

        private fun StyledComponents.signs(set: SeenSet): Box {
            val pin = pin(set.isPinned()) {
                pins.turn(set.kind, set.number)
                screen.changed()
            }
            if (!style.hasPen() || !set.isHere()) return pin
            return beside(link("+") { screen.edit(true, set.column) }, pin)
        }

        private fun tip(stack: ItemStack): Tip? {
            if (stack.isEmpty) return null
            val note = notes.indexOf(stack.hoverName.string)
            return Tip { graphics, x, y ->
                told = note
                if (MenuTips.hasSet()) itemTip(stack).show(graphics, x, y)
            }
        }

        /** Models as large as the window has room for. Beside a tall list they stand in more rows, so each is wider. */
        private inner class ModelSize(models: Int, lines: Int) {
            private val room = screen.height - 2 * Hud.STRIP_HEIGHT - HEAD - Space.EDGE
            private val free = screen.width - AROUND - if (lines == 0) 0 else LINE + Space.APART
            private val most = (free / (LEAST + EDGES + GAP)).coerceAtLeast(1)
            private val beside = minOf(lines, room / PITCH) * PITCH / (LOW + WORDS + GAP)
            val columns = ((models - 1) / beside.coerceAtLeast(1) + 1).coerceIn(1, most)
            private val rows = ((models + columns - 1) / columns).coerceAtLeast(1)
            val wide = (free / columns - GAP - EDGES).coerceIn(LEAST, if (isShort || lines > 0) LARGE else WIDE)
            val high = (room / rows - GAP - WORDS).coerceIn(LOW, if (isShort) TALL else HIGH)
        }

        companion object {
            const val PINNED = "pinned"
            const val COLUMNS = 9
            const val STATUS = 36
            const val BEFORE = 45
            const val BACK = 48
            const val NEXT = 53
            val SIDES = listOf(Outfits.ARMOR, Outfits.EQUIPMENT)
            private const val OLD = 60_000L

            /** What is beside the models: the buttons at the left, and the edges. And what is above them. */
            private const val AROUND = 46
            private const val HEAD = 30
            private const val GAP = Space.NEAR

            /** A model, and the text and the edges of its card. */
            private const val LEAST = 38
            private const val WIDE = 56
            private const val LARGE = 68
            private const val LOW = 37
            private const val HIGH = 75
            private const val TALL = 95
            private const val EDGES = 2 * Space.APART
            private const val WORDS = 16

            /** The name of equipment, and its line. */
            private const val NAME = 58
            private const val LINE = 146
            private const val PITCH = Picture.SIDE + 2 * Space.NEAR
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

            fun of(screen: GeodeMenu, outfits: Outfits): Sets? {
                val (page, kind) = Outfits.PAGE.find(screen.name)?.destructured ?: return null
                return if (kind in SIDES) Sets(screen, outfits, kind, page.toInt()) else null
            }
        }
    }
