package dev.omega24.geode.ui.components

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Setting
import dev.omega24.geode.core.SettingPlaces
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Icon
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

/** The picture of a button in the foot of a page, and the same with one pixel around it. */
private const val ICON = 11
internal const val KEY = ICON + 2

/** What a button with its name has beside its letters. */
private const val NAMED = Picture.SIDE + 2 + 2 * Space.APART

/** What the [PageFoot] leaves free. */
internal val SPARE = Drawing {}

/** What a button shows: [stack], or a [sign] in its place, with a [mark] in its corner where two would look alike. */
class Face(val stack: ItemStack, val sign: Icon? = null, val mark: String = "")

/** A button that is a picture, its [face]. [title] is what the mouse is told. */
class PageButton(
    val face: Face,
    val title: String,
    val isChosen: Boolean = false,
    val click: (() -> Unit)? = null,
    val slot: Int? = null,
) {
    constructor(stack: ItemStack, title: String, isChosen: Boolean = false, click: (() -> Unit)? = null) :
        this(Face(stack), title, isChosen, click)
}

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
 * What gets you away from a page or changes it, in the middle of its last line: first the free place for the button to
 * the menu of the server, if it has one. What has no room in the line goes into a second one.
 */
internal fun StyledComponents.foot(foot: PageFoot): Box {
    val (side, gap) = KEY * unit to Space.NEAR * unit
    val spare = Box(side) { FinishedLayout(listOf(Mark(SPARE, 0, 0, side, side)), side, side) }
    val all = listOfNotNull(spare.takeIf { foot.hasSpare }) + foot.buttons.map(::icon)
    return Box(all.size * (side + gap) - gap, side) { room ->
        val many = maxOf(1, (room + gap) / (side + gap))
        rows(all.chunked(many).map { middle(builder.row(it, gap)) }).lay(room)
    }
}

/** What a slot of the server says about itself is the tooltip of the game. */
private fun StyledComponents.icon(button: PageButton): Box {
    val picture = ItemPicture()
    val face = button.face
    val tip = wordTip(button.title).takeIf { button.slot == null }
    val side = KEY * unit
    val frame = Frame(side, side, Press(tip, button.slot, isAtFoot = true, button.click)) { width, height, isLit ->
        key(width, height, isLit, button.isChosen)
        val sign = face.sign
        if (sign == null) {
            at(1f, 1f, ICON / Picture.SIDE.toFloat()) { picture.draw(graphics, face.stack, 0, 0) }
        } else {
            sign.draw(this, (width - sign.width) / 2, (height - sign.height) / 2, Theme.text)
        }
        if (face.mark.isNotEmpty()) textRight(face.mark, width, height - LayoutBuilder.LOW)
    }
    return Box(side) { FinishedLayout(listOf(frame.mark), side, side) }
}

/** The same buttons below each other with their names, for the side of a page that has many parts. */
fun StyledComponents.named(all: List<PageButton>): Box {
    val (wide, high) = all.maxOf { builder.width(Component.literal(it.title)) } + NAMED to Picture.SIDE + 2
    return rows(
        all.map { button ->
            val picture = ItemPicture()
            button(wide, high, Press(click = button.click), button.isChosen) { isLit ->
                picture.draw(graphics, button.face.stack, 1, 1)
                val color = if (isLit || button.isChosen) Theme.text else Theme.quiet
                text(Component.literal(button.title), high + Space.APART, (high - LayoutBuilder.LETTER) / 2, color)
            }
        },
    )
}
