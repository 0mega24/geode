package dev.omega24.geode.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Setting
import dev.omega24.geode.core.SettingPlaces
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Keys
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.darker
import dev.omega24.geode.hud.short
import dev.omega24.geode.ui.components.field
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/** Settings below each other, each with the control that fits it. Two screens show them. */
class OptionList {
    private var waitsFor: Setting<*>? = null

    /** The setting that you pressed a key for that it cannot have, and why. */
    private var refused: Pair<Setting<*>, String>? = null

    /** This very click was the key of [refused], so the button below the mouse does not ask for one again. */
    private var isKey = false

    private fun wantKey(setting: Setting<*>) {
        if (isKey && refused?.first === setting) return
        waitsFor = setting
        refused = null
    }

    /** What stands below a key: why it does nothing, or who else has it. */
    private fun note(setting: Setting<*>): String {
        if (setting.kind !is Kind.Key) return ""
        refused?.takeIf { it.first === setting }?.let { return it.second }
        Keys.refusal(setting.kind, setting.shown)?.let { return "$it, so this does nothing" }
        return Keys.others(setting).joinToString().let { if (it.isEmpty()) "" else "Also: $it" }
    }

    private fun notes(setting: Setting<*>, width: Int) =
        note(setting).let { if (it.isEmpty()) emptyList() else game.font.split(Component.literal(it), width) }

    /** Which row of [waitsFor] gets the key, when that is a list. */
    private var waitsAt = 0

    /** The row of a list that you picked last. It follows the mouse until you let it go. */
    private class Held(val setting: Setting<*>, var at: Int) {
        var isMoving = true
    }

    /** The cell of a list that you write in. A row behind the last one is a new one. */
    private class Edit(val setting: Setting<*>, val kind: ListSetting, val at: Int, val isSecond: Boolean)

    private var edit: Edit? = null

    /** Whether a cell is open; then [field] has the keyboard. */
    val isWriting get() = edit != null || picker.box.isFocused

    /** Whether the cell was just opened. The page has to go there. */
    private var isOpened = false

    /** The list that you want to have back as it came; what you wrote goes, so it asks once more. */
    private var asks: Setting<*>? = null

    private val picker = ColorPicker()

    /** The setting whose color wheel is open. */
    val picks get() = picker.setting

    /** What has the keyboard while [isWriting]. */
    val writes get() = if (picker.box.isFocused) picker.box else field

    private var held: Held? = null

    /** Whether a row follows the mouse now. */
    val isMoving get() = held?.isMoving == true
    private val game = Minecraft.getInstance()

    /** Stands in the cell that you write in. */
    private val field = EditBox(game.font, 0, 0, 10, ROW - 3, Component.literal("Row of a list")).apply {
        setBordered(false)
        setMaxLength(LONGEST)
    }

    /** Where [field] is on the screen. */
    private var fieldAt = ScreenRectangle.empty()

    private fun widthOf(kind: Kind.Choice) = kind.choices.sumOf { game.font.width(kind.name(it)) + 12 }

    /** Too many to stand side by side, such as all colours: then you step through them. */
    private fun isLong(kind: Kind.Choice, width: Int) = widthOf(kind) > width

    /** How wide the steps are: a choice shows the longest name of its own. */
    private fun steps(kind: Kind.Choice) =
        if (isColors(kind)) STEPPER else maxOf(STEPPER, kind.choices.maxOf { game.font.width(kind.name(it)) } + BUTTONS)

    /** Whether the value goes on its own line below the name, because there is no room for both. */
    private fun isTall(setting: Setting<*>, width: Int): Boolean {
        val room = width - game.font.width(SettingPlaces.title(setting)) - APART
        return when (val kind = setting.control) {
            is Kind.Text -> true
            is Kind.Choice -> (if (isLong(kind, width)) steps(kind) else widthOf(kind)) > room
            is Kind.Number, is Kind.Tint -> STEPPER > room
            is Kind.Key -> KEY > room
            is Kind.Fold -> FOLD > room
            Kind.Switch, is Kind.Order, is Kind.Own<*>, is ListSetting -> false
        }
    }

    /** The row whose own rows you see, by its key, and whether those are the ones for this island. */
    private var open = ""
    private var isHereOnly = false

    /** The rows below [setting] while it is open. */
    private fun inside(setting: Setting<*>): List<Setting<*>> {
        val fold = setting.kind as? Kind.Fold ?: return emptyList()
        if (setting.key != open) return emptyList()
        return here(fold)?.invoke(Boards.place.island) ?: fold.all
    }

    private fun here(fold: Kind.Fold) = fold.on?.takeIf { isHereOnly && Boards.place.island.isNotEmpty() }

    private fun height(setting: Setting<*>, width: Int): Int = when (val kind = setting.kind) {
        is Kind.Fold -> {
            val rows = inside(setting)
            val head = if (isTall(setting, width)) 2 * LINE else LINE
            head + if (rows.isEmpty()) 0 else LINE + rows.sumOf { height(it, width - INSIDE) }
        }

        is Kind.Order -> {
            LINE + kind.items.size * ROW + 3
        }

        is ListSetting -> {
            LINE + (kind.split(setting.shown).size + ends(kind, setting.shown).size) * ROW + 3
        }

        else -> {
            if (isTall(setting, width)) 2 * LINE else LINE
        }
    } + below(setting, width) + notes(setting, width).size * 10 + if (picker.setting === setting) PICKER else 0

    /** The name beside its switch or its Reset; in a narrow page it goes on below. */
    private fun title(setting: Setting<*>, width: Int) = game.font.split(
        Component.literal(SettingPlaces.title(setting)),
        when {
            setting.control is Kind.Switch -> width - 24 - APART
            canReset(setting) -> width - RESET - APART
            else -> width
        },
    )

    /** What the further lines of the name need. */
    private fun below(setting: Setting<*>, width: Int) = (title(setting, width).size - 1) * 10

    fun height(settings: List<Setting<*>>, width: Int) = settings.sumOf { height(it, width) }

    /** Only these [settings] are on the screen now. What you did with another one ends. */
    fun keep(settings: List<Setting<*>>) {
        if (settings.none { it === held?.setting || inside(it).any { row -> row === held?.setting } }) held = null
        if (settings.none { it === picker.setting || inside(it).any { row -> row === picker.setting } }) {
            picker.stopWriting()
            picker.close()
        }
        if (settings.none { it === edit?.setting || inside(it).any { row -> row === edit?.setting } }) stopWriting()
    }

    /** Whether it is in [seen] as a whole. One that is higher than that never is, so a piece of it is enough. */
    private fun isSeen(y: Int, height: Int, seen: IntRange) = if (height > seen.last - seen.first) {
        y < seen.last && y + height > seen.first
    } else {
        y in seen && y + height in seen
    }

    /** With [SeenClicks] only what has room in what they see is there. */
    fun draw(
        canvas: Canvas,
        clicks: Clickable,
        settings: List<Setting<*>>,
        x: Int,
        top: Int,
        width: Int,
    ) {
        val seen = (clicks as? SeenClicks)?.seen
        var y = top
        for (setting in settings) {
            val height = height(setting, width)
            if (seen == null || isSeen(y, height, seen)) {
                val below = below(setting, width)
                val line = if (isTall(setting, width)) y + below + LINE - 2 else y
                with(clicks) { canvas.option(setting, x, y, width, line, y + below + LINE) }
            }
            y += height
        }
    }

    context(clicks: Clickable)
    private fun <T : Any> Canvas.option(
        setting: Setting<T>,
        x: Int,
        y: Int,
        width: Int,
        line: Int,
        list: Int,
    ) {
        val right = x + width
        // What you changed is brighter than what is as Geode came.
        val color = if (setting.isChanged) Theme.text else Theme.quiet
        title(setting, width).forEachIndexed { i, part -> text(part, x, y + 4 + 10 * i, color) }
        val now = setting.now()
        when (val kind = setting.control) {
            is Kind.Switch -> {
                toggle(right - 20, y + 4, now == "on")
                clicks.spot(x, y, width, list - y) { setting.set(if (now == "on") "off" else "on") }
            }

            is Kind.Own<*> -> {
                error("you set ${setting.key} with what it can hold")
            }

            is Kind.Fold -> {
                fold(setting, kind, x, line, width)
            }

            is Kind.Choice -> {
                choice(setting, kind, x, line, width)
            }

            is Kind.Number -> {
                stepper(right, line, plain(now + kind.unit)) { by ->
                    setting.set("${(now.toInt() + by * kind.step).coerceIn(kind.range)}")
                }
            }

            is Kind.Tint -> {
                tint(setting, now, right, line)
                if (picker.setting === setting) with(picker) { draw(clicks, x + INSIDE, line + LINE + 3) }
            }

            is Kind.Order -> {
                if (canReset(setting)) {
                    with(clicks) { button("Reset", right - RESET, y + 1, RESET, 14) { reset(setting) } }
                }
                rows(setting, x, list, width) { _, id, top, isLit ->
                    val name = font.short(kind.items.getValue(id), width - GRIP - 2)
                    text(name, x + GRIP, top + 2, if (isLit) Theme.text else Theme.quiet)
                }
            }

            is ListSetting -> {
                if (canReset(setting)) {
                    val isSure = asks === setting
                    with(clicks) {
                        button(if (isSure) "Sure?" else "Reset", right - RESET, y + 1, RESET, 14, isSure) {
                            if (isSure) reset(setting) else asks = setting
                        }
                    }
                }
                list(setting, kind, x, list, width)
            }

            is Kind.Key -> {
                val name = when {
                    waitsFor === setting -> "press a key"
                    setting.shown.isEmpty() -> "none"
                    else -> InputConstants.getKey(setting.shown).displayName.string
                }
                val shown = font.short(name, KEY - 8)
                with(clicks) {
                    button(shown, right - KEY, line + 1, KEY, 14, waitsFor === setting) { wantKey(setting) }
                }
                val isWrong = refused?.first === setting || Keys.refusal(kind, setting.shown) != null
                notes(setting, width).forEachIndexed { i, part ->
                    text(part, x, line + LINE + 10 * i, if (isWrong) Theme.red else Theme.quiet)
                }
            }

            is Kind.Text -> {
                val value = font.short(setting.shown.ifEmpty { "write.." }, width - 8)
                // The chat line has history, copy and paste already.
                with(clicks) {
                    button(value, x, line, width, 14) {
                        game.gui
                            .setScreen(ChatScreen("/geode ${setting.key.replace('.', ' ')} ${setting.shown}", false))
                    }
                }
            }
        }
    }

    /** All choices side by side, or one of them with steps to the next where there is no room for all. */
    context(clicks: Clickable)
    private fun Canvas.choice(setting: Setting<*>, kind: Kind.Choice, x: Int, line: Int, width: Int) {
        val now = setting.now()
        if (isLong(kind, width)) {
            val wide = minOf(steps(kind), width)
            val shown = if (isColors(kind)) color(now) else plain(kind.name(now), wide)
            return stepper(x + width, line, shown, wide) { by ->
                setting.set(kind.choices[(kind.choices.indexOf(now) + by).mod(kind.choices.size)])
            }
        }
        var left = x + width
        for (choice in kind.choices.asReversed()) {
            val name = kind.name(choice)
            val wide = font.width(name) + 10
            left -= wide
            with(clicks) { button(name, left, line + 1, wide, 14, now == choice) { setting.set(choice) } }
            left -= 2
        }
    }

    /** The color as it looks and its name; the wheel opens below. */
    context(clicks: Clickable)
    private fun Canvas.tint(setting: Setting<*>, now: String, right: Int, line: Int) {
        val left = right - STEPPER
        with(clicks) { button(now, left, line + 1, STEPPER, 14, picker.setting === setting) { picker.toggle(setting) } }
        spot(left + 3, line + 4, 8, 8, Theme.named(now) ?: return)
    }

    /** One row that opens. What is in it is bright when it is its own, and as everywhere else when it is not. */
    context(clicks: Clickable)
    private fun Canvas.fold(setting: Setting<*>, kind: Kind.Fold, x: Int, line: Int, width: Int) {
        val rows = inside(setting)
        val isOpen = rows.isNotEmpty()
        with(clicks) {
            button(setting.shown, x + width - FOLD, line + 1, FOLD, 14, isOpen) {
                open = if (isOpen) "" else setting.key
                isHereOnly = false
            }
        }
        if (!isOpen) return
        val left = x + INSIDE
        val room = width - INSIDE
        val half = (room - Space.NEAR) / 2
        val island = Boards.place.island
        var y = line + LINE
        with(clicks) {
            button("As everywhere", left, y + 1, half, 14, rows.none { it.isChanged }) {
                rows.forEach { it.set("reset") }
            }
            if (kind.on != null && island.isNotEmpty()) {
                val name = font.short("Only: $island", half - 8)
                button(name, left + half + Space.NEAR, y + 1, half, 14, here(kind) != null) { isHereOnly = !isHereOnly }
            }
        }
        y += LINE
        for (row in rows) {
            val below = below(row, room)
            option(row, left, y, room, if (isTall(row, room)) y + below + LINE - 2 else y, y + below + LINE)
            y += height(row, room)
        }
    }

    private fun canReset(setting: Setting<*>) = setting.isChanged &&
        (setting.kind is Kind.Order || (setting.kind is ListSetting && setting.default != ""))

    private fun reset(setting: Setting<*>) {
        setting.set("reset")
        held = null
        edit = null
        asks = null
    }

    private fun items(setting: Setting<*>) =
        (setting.kind as? ListSetting)?.split(setting.shown) ?: setting.shown.split(',')

    private fun set(setting: Setting<*>, items: List<String>) {
        asks = null
        setting.set((setting.kind as? ListSetting)?.join(items) ?: items.joinToString(","))
    }

    /** Rows that you can take to another place. [row] draws what stands in one. */
    context(clicks: Clickable)
    private fun Canvas.rows(
        setting: Setting<*>,
        x: Int,
        top: Int,
        width: Int,
        row: (at: Int, item: String, y: Int, isLit: Boolean) -> Unit,
    ) {
        val own = held?.takeIf { it.setting === setting }
        if (own?.isMoving == true) move(own) { (clicks.mouseY - top).floorDiv(ROW) }
        items(setting).forEachIndexed { i, item ->
            val y = top + i * ROW
            val isLit = own?.at == i || (!isMoving && clicks.over(x, y, width, ROW - Space.NEAR))
            fill(x, y, width, ROW - Space.NEAR, if (isLit) Theme.selected else Theme.slot)
            for (line in 0..2) fill(x + 4, y + 3 + 2 * line, 6, 1, if (isLit) Theme.text else Theme.dark)
            clicks.spot(x, y, width, ROW) {
                edit = null
                held = Held(setting, i)
            }
            row(i, item, y, isLit)
        }
    }

    /** What stands below the rows of a list: what is known and not in it, or a + for a new one. */
    private fun ends(kind: ListSetting, text: String) = when {
        kind.known.isNotEmpty() -> kind.missing(text)
        kind.split(text).size < kind.most -> listOf(kind.add)
        else -> emptyList()
    }

    context(clicks: Clickable)
    private fun Canvas.list(setting: Setting<*>, kind: ListSetting, x: Int, top: Int, width: Int) {
        val left = x + GRIP
        val end = x + width - CROSS
        val half = when {
            kind.isPair -> {
                (end - left) * 3 / 5
            }

            // Narrow pages leave more to the name, but a value never runs over its steps.
            kind.second != null -> {
                minOf(
                    SECOND,
                    maxOf(
                        (end - left) / 2,
                        items(setting).maxOfOrNull { font.width(kind.read(it).second) + 2 * STEP } ?: 0,
                    ),
                )
            }

            else -> {
                0
            }
        }
        rows(setting, x, top, width) { i, item, y, isLit ->
            val row = kind.read(item)
            val color = when {
                !row.isRead -> Theme.readable(Theme.red)
                i >= kind.most -> Theme.dark
                isLit -> Theme.text
                else -> Theme.quiet
            }
            first(setting, kind, i, row, left, y, end - half - left - 2, color)
            if (kind.isPair) {
                cell(setting, kind, i, true, row.second, end - half, y, half - 2, Theme.readable(Theme.aqua))
            } else if (kind.second != null && row.isRead) {
                second(setting, kind, i, row, end - half, y, half)
            }
            val isOver = clicks.over(end, y, CROSS, ROW - Space.NEAR)
            text("x", end + 3, y + 2, if (isOver) Theme.readable(Theme.red) else Theme.quiet)
            clicks.spot(end, y, CROSS, ROW) {
                held = null
                edit = null
                set(setting, items(setting).filterIndexed { at, _ -> at != i })
            }
        }
        val rows = items(setting).size
        ends(kind, setting.shown).forEachIndexed { i, name ->
            val y = top + (rows + i) * ROW
            val isNew = kind.known.isEmpty()
            val isWaiting = waitsFor === setting && waitsAt == rows
            if (isNew && edit?.let { it.setting === setting && it.at == rows } == true) {
                return@forEachIndexed cell(setting, kind, rows, false, "", left, y, end - left, Theme.text)
            }
            val isLit = isWaiting || clicks.over(x, y, width, ROW - Space.NEAR)
            text("+", x + 4, y + 2, if (isLit) Theme.readable(Theme.green) else Theme.quiet)
            val words = if (isWaiting) "press a key" else name
            text(font.short(words, width - GRIP), left, y + 2, if (isLit) Theme.text else Theme.dark)
            clicks.spot(x, y, width, ROW) {
                held = null
                when {
                    !isNew -> set(setting, items(setting) + name)
                    kind.key != null -> waitFor(setting, rows)
                    else -> write(Edit(setting, kind, rows, false), "")
                }
            }
        }
    }

    /** The name in a row: written, a key, or one of what is known, which you can only take out. */
    context(clicks: Clickable)
    private fun Canvas.first(
        setting: Setting<*>,
        kind: ListSetting,
        at: Int,
        row: ListSetting.SettingRow,
        x: Int,
        y: Int,
        width: Int,
        color: Int,
    ) {
        if (kind.key == null && (kind.known.isEmpty() || !row.isRead)) {
            return cell(setting, kind, at, false, row.first, x, y, width, color)
        }
        val name = when {
            kind.key == null -> {
                row.first
            }

            waitsFor === setting && waitsAt == at -> {
                "press a key"
            }

            else -> {
                Kind.Key
                    .find(kind.key.invoke(row.first))
                    ?.displayName
                    ?.string ?: row.first
            }
        }
        text(font.short(name, width), x, y + 2, color)
        if (kind.key != null) clicks.spot(x, y, font.width(name), ROW) { waitFor(setting, at) }
    }

    /** A text that you click to write in it. */
    context(clicks: Clickable)
    private fun Canvas.cell(
        setting: Setting<*>,
        kind: ListSetting,
        at: Int,
        isSecond: Boolean,
        value: String,
        x: Int,
        y: Int,
        width: Int,
        color: Int,
    ) {
        val example = if (isSecond) kind.read(kind.example).second else kind.example
        if (edit?.let { it.setting === setting && it.at == at && it.isSecond == isSecond } == true) {
            fill(x - 2, y, width + 1, ROW - Space.NEAR, Theme.meter)
            field.setTextColor(Theme.text)
            field(field, x, y + 2, width - 2, clicks)
            if (field.value.isEmpty()) text(font.short(example, width - 6), x + 4, y + 2, Theme.dark)
            fieldAt = clicks.place(x, y + 2, width - 2, field.height)
            if (isOpened) clicks.reveal(y, ROW)
            isOpened = false
            return
        }
        val isExample = value.isEmpty() && example.isNotEmpty()
        val words = if (isExample) example else value.ifEmpty { ".." }
        text(font.short(words, width), x, y + 2, if (isExample) Theme.dark else color)
        clicks.spot(x, y, width, ROW) { write(Edit(setting, kind, at, isSecond), value) }
    }

    /** What belongs to the name, such as a colour, and a step to both sides of it. */
    context(clicks: Clickable)
    private fun Canvas.second(
        setting: Setting<*>,
        kind: ListSetting,
        at: Int,
        row: ListSetting.SettingRow,
        x: Int,
        y: Int,
        width: Int,
    ) {
        val of = kind.second
        val name = if (of is Kind.Choice && isColors(of)) color(row.second) else Component.literal(row.second)
        text(name, x + (width - font.width(name)) / 2, y + 2)
        for ((sign, by, left) in listOf(Triple("-", -1, x), Triple("+", 1, x + width - STEP))) {
            text(sign, left + 3, y + 2, if (clicks.over(left, y, STEP, ROW - Space.NEAR)) Theme.text else Theme.quiet)
            clicks.spot(left, y, STEP, ROW) {
                val new = when (of) {
                    is Kind.Choice -> {
                        of.choices[(of.choices.indexOf(row.second) + by).mod(of.choices.size)]
                    }

                    is Kind.Number -> {
                        "${((of.parse(row.second) ?: 0) + by * of.step).coerceIn(of.range)}${of.unit}"
                    }

                    else -> {
                        row.second
                    }
                }
                change(setting, at, kind.write(row.first, new))
            }
        }
    }

    private fun move(held: Held, to: (Int) -> Int) {
        val items = items(held.setting).toMutableList()
        val at = to(held.at).coerceIn(items.indices)
        if (at == held.at) return
        items.add(at, items.removeAt(held.at))
        held.at = at
        set(held.setting, items)
    }

    private fun change(setting: Setting<*>, at: Int, row: String) {
        val old = items(setting)
        set(setting, if (at < old.size) old.mapIndexed { i, one -> if (i == at) row else one } else old + row)
    }

    private fun waitFor(setting: Setting<*>, at: Int) {
        held = null
        waitsFor = setting
        waitsAt = at
    }

    private fun write(cell: Edit, text: String) {
        held = null
        waitsFor = null
        edit = cell
        isOpened = true
        field.value = text
        field.moveCursorToEnd(false)
        game.gui.screen()?.focused = field
    }

    /** Keeps what you wrote; an empty cell is as it was. True when a cell was open. */
    fun stopWriting(): Boolean {
        val cell = edit ?: return false
        edit = null
        game.gui.screen()?.let { if (it.focused === field) it.focused = null }
        // A comma would make two rows of it.
        val text = field.value.replace(SPACES, " ").trim()
        val old = items(cell.setting).getOrNull(cell.at)
        val row = cell.kind.read(old.orEmpty())
        if (text.isEmpty() || text == if (cell.isSecond) row.second else row.first) return true
        val new = when {
            cell.isSecond -> cell.kind.write(row.first, text)

            (old != null && row.isRead) || cell.kind.isPair -> cell.kind.write(text, row.second)

            // You may write all of a new row at once, such as `zealot aqua`.
            cell.kind.read(text).first != text -> text

            else -> cell.kind.write(text, cell.kind.start)
        }
        change(cell.setting, cell.at, new)
        return true
    }

    private fun Canvas.plain(value: String, wide: Int = STEPPER) = Component.literal(font.short(value, wide - BUTTONS))

    private fun isColors(kind: Kind.Choice) = kind.choices.containsAll(Theme.names)

    /** The name of a colour as it looks. What is no colour, such as `game`, stays plain, and `off` steps back. */
    private fun color(name: String): Component {
        if (name == "rainbow") {
            return name.foldIndexed(Component.empty()) { i, out, letter ->
                out.append(Component.literal("$letter").withColor(Theme.readable(Theme.rainbow(i / 7f))))
            }
        }
        val color = if (name == "off") Theme.quiet else Theme.named(name)?.let(Theme::readable) ?: Theme.text
        return Component.literal(name).withColor(color)
    }

    context(clicks: Clickable)
    private fun Canvas.stepper(
        right: Int,
        y: Int,
        shown: Component,
        wide: Int = STEPPER,
        step: (Int) -> Unit,
    ) = with(clicks) {
        button("+", right - 14, y + 1, 14, 14) { step(1) }
        text(shown, right - wide / 2 - font.width(shown) / 2, y + 4)
        button("-", right - wide, y + 1, 14, 14) { step(-1) }
    }

    /** Escape takes the key away. True when a setting waited for one, or a row that you picked went up or down. */
    fun keyPressed(event: KeyEvent): Boolean {
        edit?.let { return write(it, event) }
        if (picker.box.isFocused) return (event.isEscape || event.isConfirmation) && picker.stopWriting()
        val setting = waitsFor ?: return step(event)
        waitsFor = null
        take(setting, if (event.isEscape) "" else InputConstants.getKey(event).name)
        return true
    }

    private fun take(setting: Setting<*>, key: String) {
        if (setting.kind !is ListSetting) {
            refused = Keys.refusal(setting.kind, key)?.let { setting to it }
            if (refused == null) setting.set(key)
        } else if (key.isNotEmpty()) {
            change(setting, waitsAt, key.removePrefix("key.keyboard."))
        }
    }

    /** Enter keeps what you wrote, and goes on to the command of a new row. */
    private fun write(cell: Edit, event: KeyEvent): Boolean {
        if (event.isEscape) {
            field.value = ""
            return stopWriting()
        } else if (event.key() != InputConstants.KEY_RETURN && event.key() != InputConstants.KEY_NUMPADENTER) {
            return false
        }
        stopWriting()
        val row = items(cell.setting).getOrNull(cell.at)?.let(cell.kind::read)
        if (cell.kind.isPair && row != null && row.second.isEmpty()) {
            write(Edit(cell.setting, cell.kind, cell.at, true), "")
        }
        return true
    }

    private fun step(event: KeyEvent): Boolean {
        val by = when {
            event.isUp -> -1
            event.isDown -> 1
            else -> return false
        }
        move(held ?: return false) { it + by }
        return true
    }

    /** The row stays where it is now, and the keys can still move it. */
    fun mouseReleased() {
        held?.isMoving = false
        picker.release()
    }

    /** A button of the mouse can be the key; the left one is needed to click here. */
    fun mouseClicked(event: MouseButtonEvent): Boolean {
        picker.stopWriting()
        if (!fieldAt.containsPoint(event.x().toInt(), event.y().toInt())) stopWriting()
        isKey = false
        val setting = waitsFor ?: return false
        val button = InputConstants.Type.MOUSE
            .getOrCreate(event.button())
            .name
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            if (Keys.refusal(setting.kind, button) == null) return false
            waitsFor = null
            take(setting, button)
            isKey = true
            return false
        }
        waitsFor = null
        take(setting, button)
        return true
    }

    companion object {
        const val LINE = 16
        private const val PICKER = ColorPicker.SIZE + Space.NEAR + Space.APART

        /** The button of a row that opens, and how far what is in it stands to the right. */
        private const val FOLD = 90
        private const val INSIDE = 2 * Space.APART

        /** A row of a list: its grip, what stands in it, and the cross that takes it out. */
        private const val ROW = 14
        private const val GRIP = 14
        private const val CROSS = 12

        /** The colour or number of a row, with a step to both sides. */
        private const val SECOND = 70
        private const val STEP = 12
        private const val LONGEST = 256
        private val SPACES = Regex("""[,\s]+""")
        private const val APART = 8
        private const val STEPPER = 100

        /** What of it is not for the name. */
        private const val BUTTONS = 34
        private const val RESET = 40
        private const val KEY = 78
    }
}

/** A switch, 20 wide and 8 high. */
fun Canvas.toggle(x: Int, y: Int, on: Boolean) {
    fill(x, y + 2, 20, 4, if (on) Theme.defense else Theme.meter)
    fill(x + 1, y + 3, 18, 1, if (on) Theme.green else Theme.dark)
    val knob = if (on) x + 12 else x
    fill(knob, y, 8, 8, if (on) Theme.selectedTop else Theme.dark)
    fill(knob + 3, y + 3, 2, 2, if (on) Theme.defense else darker(Theme.dark))
}

/** What you set it with: also for one that can leave it to others. */
internal val Setting<*>.control: Kind<*> get() = (kind as? Kind.Own<*>)?.of ?: kind
