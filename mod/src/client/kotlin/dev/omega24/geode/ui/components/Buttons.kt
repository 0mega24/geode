package dev.omega24.geode.ui.components

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Setting
import dev.omega24.geode.core.SettingPlaces
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.frame
import dev.omega24.geode.hud.key
import dev.omega24.geode.hud.short
import dev.omega24.geode.ui.DropDown
import dev.omega24.geode.ui.Pick
import dev.omega24.geode.ui.Picks
import dev.omega24.geode.ui.closed
import dev.omega24.geode.ui.dropDownWidth
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

private const val BUTTON = 16
private const val MAIN = 20

/** A picture with one pixel around it. */
private val RAIL get() = if (SideSketch.look == "now") Picture.SIDE + 2 else 13

object SideSketch {
    @JvmStatic
    var look = "now"
}

/** What the [Rail] leaves free. */
internal val SPARE = Drawing {}

/** A button that is a picture. [title] is what the mouse is told. */
class PageButton(
    val stack: ItemStack,
    val title: String,
    val isChosen: Boolean = false,
    val click: (() -> Unit)? = null,
    val slot: Int? = null,
)

/** Something that draws itself, as [high] as it says for a width, and takes its own clicks. */
fun StyledComponents.controls(
    high: (width: Int) -> Int,
    show: Canvas.(clicks: Clickable, width: Int) -> Unit,
) = Box { room ->
    val (width, height) = room / unit to high(room / unit) * unit
    val mark = Mark(Controls { show(it, width) }, 0, 0, room, height, unit.toFloat())
    FinishedLayout(listOf(mark), room, height)
}

/** Many pieces that [lay] puts into a width; all in pixels of the screen, of which [unit] are one of the page. */
fun StyledComponents.pieces(lay: (width: Int, unit: Int) -> FinishedLayout) = Box { room -> lay(room, unit) }

/** A line to write in, as high as a button. The [hint] stands there until you write. */
fun StyledComponents.field(box: EditBox, hint: String) = controls({ BUTTON }) { clicks, width ->
    tile(width, BUTTON, Theme.slot, Theme.cardEdge, cut = 1)
    val y = (BUTTON - LayoutBuilder.LETTER) / 2
    if (box.value.isEmpty()) text(font.short(hint, width - 3 * Space.EDGE), 2 * Space.EDGE, y, Theme.quiet)
    field(box, Space.APART, y, width - 2 * Space.APART, clicks)
}

/** Small words that lead somewhere. */
fun StyledComponents.link(words: String, click: () -> Unit): Box {
    val scale = small / unit.toFloat()
    val text = Theme.paint(words)
    val need = builder.width(text) * small
    return Box(need) { room ->
        val wide = minOf(need, room)
        val shown = if (need <= room) text else cut(Ink(text), room / small).text
        val frame = Frame(wide, LayoutBuilder.LETTER * small, Press(click = click)) { _, _, isLit ->
            at(0f, 0f, scale) { text(shown, 0, 0, if (isLit) Theme.accent else Theme.quiet) }
        }
        FinishedLayout(listOf(frame.mark), wide, LayoutBuilder.LETTER * small)
    }
}

/** Quiet until the mouse comes. The [isMain] one of a page is higher than the others. */
fun StyledComponents.button(words: String, isChosen: Boolean = false, isMain: Boolean = false, click: () -> Unit) =
    button(Theme.paint(words), buttonWidth(words), if (isMain) MAIN else BUTTON, isChosen, Press(click = click))

private fun StyledComponents.buttonWidth(words: String) = builder.width(Theme.paint(words)) + 2 * Space.EDGE

private fun StyledComponents.button(text: Component, wide: Int, high: Int, isChosen: Boolean, press: Press) =
    button(wide, high, press, isChosen) { isLit ->
        val color = if (isLit || isChosen) Theme.text else Theme.quiet
        text(text, (wide - font.width(text) + 1) / 2, (high - LayoutBuilder.LETTER) / 2, color)
    }

/** One with [art] of its own on it. All is in pixels of the game. */
fun StyledComponents.button(
    wide: Int,
    high: Int,
    press: Press,
    isChosen: Boolean = false,
    art: Canvas.(isLit: Boolean) -> Unit,
): Box {
    val frame = Frame(wide * unit, high * unit, press) { width, height, isLit ->
        key(width, height, isLit, isChosen)
        art(isLit)
    }
    return Box(wide * unit) { FinishedLayout(listOf(frame.mark), wide * unit, high * unit) }
}

/** A [setting] on the page that it is about, which says what is on now and opens the list of all; then [changed]. */
fun StyledComponents.choice(setting: Setting<String>, changed: () -> Unit): Box {
    val kind = setting.kind as Kind.Choice
    val names = kind.choices.map { Theme.paint(kind.name(it)) }
    val (now, tip) = kind.choices.indexOf(setting.value) to wordTip(SettingPlaces.title(setting))
    return dropDown(Theme.paint(kind.name(setting.value)), dropDownWidth(names), tip) {
        Picks(names.map(::Pick), now) {
            setting.value = kind.choices[it]
            changed()
        }
    }
}

/** What is on [now], so [wide] in pixels of the game. A click opens the list of all [picks]. */
fun StyledComponents.dropDown(now: Component, wide: Int, tip: Tip? = null, picks: () -> Picks): Box {
    var at = ScreenRectangle.empty()
    val frame = Frame(wide * unit, BUTTON * unit, Press(tip) { DropDown.open(at, picks()) }) { width, height, isLit ->
        at = ScreenRectangle(0, 0, width, height).transformMaxBounds(graphics.pose())
        closed(width, height, now, isLit)
    }
    return Box(wide * unit) { FinishedLayout(listOf(frame.mark), wide * unit, BUTTON * unit) }
}

/**
 * What gets you away from a page, at its left and outside of the card, so that the card has only content: the way back,
 * the pages, and the buttons of the chest. A new column begins where [height] ends; the first is next to the card.
 */
fun StyledComponents.rail(rail: Rail, height: Int, named: Boolean = false): Box {
    val hasNames = named || SideSketch.look == "words"
    val side = RAIL * unit
    val name = if (hasNames) (rail.pages + rail.buttons).maxOf { builder.width(Component.literal(it.title)) } + 2 * Space.APART else 0
    val broad = side + name * unit
    val groups = listOf(listOfNotNull(rail.back), rail.pages, rail.buttons).filter { it.isNotEmpty() }
    val columns = mutableListOf(mutableListOf<Pair<PageButton, Int>>())
    var y = if (rail.hasSpare) side + Space.NEAR * unit else 0
    for (group in groups) {
        for (press in group) {
            if (y + side > height && columns.last().isNotEmpty()) {
                columns += mutableListOf<Pair<PageButton, Int>>()
                y = 0
            }
            columns.last() += press to y
            y += side + Space.NEAR * unit
        }
        y += (Space.APART - Space.NEAR) * unit
    }
    val step = broad + Space.NEAR * unit
    if (SideSketch.look == "head") {
        val all = groups.flatten()
        val from = if (rail.hasSpare) 1 else 0
        val marks = all.flatMapIndexed { i, one -> press(one, side, false).moved((i + from) * step, 0).marks }
        val wide = (all.size + from) * step - Space.NEAR * unit
        return Box(wide) { FinishedLayout(marks + Mark(SPARE, 0, 0, side, side), wide, side) }
    }
    val marks = columns.asReversed().flatMapIndexed { i, column ->
        column.flatMap { (press, top) -> press(press, broad, hasNames).moved(i * step, top).marks }
    }
    val spare = Mark(SPARE, (columns.size - 1) * step, 0, side, side).takeIf { rail.hasSpare }
    val wide = columns.size * step - Space.NEAR * unit
    val high = columns.maxOf { it.lastOrNull()?.second ?: 0 } + side
    return Box(wide) { FinishedLayout(marks + listOfNotNull(spare), wide, high) }
}

private fun StyledComponents.press(press: PageButton, wide: Int, hasName: Boolean): FinishedLayout {
    val picture = ItemPicture()
    val title = Component.literal(press.title)
    val side = RAIL * unit
    val hasTip = press.slot == null && !hasName
    val frame =
        Frame(wide, side, Press(wordTip(press.title).takeIf { hasTip }, press.slot, press.click)) {
            width,
            height,
            isLit,
            ->
            val isBright = isLit || press.isChosen
            key(width, height, isLit, press.isChosen)
            val edge = (height - Picture.SIDE) / 2
            val sign = when (press.title) {
                "Next Page" -> ">"
                "Previous Page" -> "<"
                "Scroll Up" -> "^"
                "Scroll Down" -> "v"
                else -> null
            }
            when {
                SideSketch.look == "now" ->
                    picture.draw(graphics, press.stack, if (hasName) edge else (width - Picture.SIDE) / 2, edge)

                sign != null -> text(sign, 4, 3, Theme.text)

                else -> at(1f, 1f, 11f / 16) { picture.draw(graphics, press.stack, 0, 0) }
            }
            val y = (height - LayoutBuilder.LETTER) / 2
            if (hasName) text(title, height + Space.APART, y, if (isBright) Theme.text else Theme.quiet)
        }
    return FinishedLayout(listOf(frame.mark), wide, side)
}
