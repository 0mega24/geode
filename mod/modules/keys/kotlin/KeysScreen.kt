package dev.omega24.geode.module.keys

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Setting
import dev.omega24.geode.core.SettingPlaces
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Keys
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.CanvasScreen
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/** Your keys and short words in one list. Click a row to change it, click its keys to press new ones. */
class KeysScreen(private val binds: Binds, private val parent: Screen?) :
    CanvasScreen("Keys and commands"),
    CoversHud {
    private var scroll = 0

    /** Which row is open: a key, or a short word counted after the keys. */
    private var row = NONE

    /** A key that went down while the row waits for one; the next key goes with it. */
    private var held = ""
    private var waits = false

    /** Why the open row did not take the key that you pressed. */
    private var refused = ""
    private lateinit var field: EditBox

    /** The keys in the settings of the modules that act while you walk too, each with its name. */
    private var ours = emptyList<Pair<String, Setting<*>>>()

    private val words get() = binds.words.entries.toList()
    private val left get() = (width - WIDTH) / 2
    private val bottom get() = height - 24
    private val right get() = left + WIDTH - 8

    override fun init() {
        field = EditBox(font, 0, 0, WIDTH - 2 * INSET - 52, 14, Component.literal("Command"))
        field.setMaxLength(LONGEST)
        field.isVisible = false
        field.setResponder(::write)
        addRenderableWidget(field)
        if (row != NONE) open(row)
    }

    private fun open(index: Int) {
        row = NONE
        waits = false
        refused = ""
        val word = words.getOrNull(index - binds.keys.size)
        field
            .setHint(
                Component.literal(if (word == null) "/command or a chat line; a | b takes turns" else "h /warp hub"),
            )
        field.value = binds.keys.getOrNull(index)?.line ?: word?.let { "${it.key} /${it.value}" }.orEmpty()
        row = index
        setFocused(field)
    }

    private fun write(text: String) {
        val bind = binds.keys.getOrNull(row)
        if (bind != null) return change(bind.copy(line = text))
        val old = words.getOrNull(row - binds.keys.size) ?: return
        val word = text.substringBefore(' ').removePrefix("/")
        val line = text.substringAfter(' ', "").trim().removePrefix("/")
        // Keeps its place in the list. A word that you have already stays as it was.
        if (word.isEmpty() || (word != old.key && word in binds.words)) return
        binds.set(words = words.associate { if (it.key == old.key) word to line else it.key to it.value })
    }

    private fun change(new: Bind) = binds.set(binds.keys.mapIndexed { i, old -> if (i == row) new else old })

    private fun close() {
        row = NONE
        waits = false
        field.isVisible = false
    }

    override fun Canvas.draw() {
        at(left.toFloat(), TOP.toFloat()) { tile(WIDTH, bottom - TOP, Theme.panel) }
        at(left + 8f, TOP + 8f, 2f) { text("Keys and commands", 0, 0) }
        button("Add a key", right - 60, TOP + 7, 60, 16) {
            binds.set(binds.keys + Bind())
            open(binds.keys.lastIndex)
            waits = true
        }
        if (Main.commandKeys != null) {
            button("From CommandKeys", right - 160, TOP + 7, 96, 16) { Chats.tell(Main.import(binds)) }
        }
        graphics.enableScissor(left, LIST, left + WIDTH, bottom - 16)
        val end = list()
        graphics.disableScissor()
        scroll = scroll.coerceIn(0, (end + scroll - (bottom - 18)).coerceAtLeast(0))
        text("One key press sends one command.", left + 8, bottom - 12, Theme.quiet)
    }

    private fun Canvas.list(): Int {
        var y = LIST - scroll
        val all = Modules.all().filter { it.isOn }.flatMap { info ->
            val name = SettingPlaces.title(info.switch)
            info.settings.filter { it.kind is Kind.Key && it.shown.isNotEmpty() }.map { name to it }
        }
        ours = Keys.ours()
        field.isVisible = false
        if (binds.keys.isEmpty()) {
            text("No keys yet.", left + 8, y + 4, Theme.quiet)
            y += ROW
        }
        binds.keys.forEachIndexed { i, bind -> y = key(i, bind, y) }
        y = head("Keys of Geode, set where they belong", y)
        for ((module, setting) in all) {
            val isWrong = Keys.refusal(setting.kind, setting.shown) != null
            caps(listOf(setting.shown), y, false, if (isWrong) Theme.red else Theme.text)
            text(setting.title, left + TEXT, y + 4, Theme.quiet)
            textRight(module, right, y + 4, Theme.dark)
            y += ROW
        }
        y = head("Short commands", y)
        button("Add", left + 100, y - 14, 30, 12) {
            val word = generateSequence(1) { it + 1 }.map { "new$it" }.first { it !in binds.words }
            binds.set(words = binds.words + (word to ""))
            open(binds.keys.size + binds.words.size - 1)
        }
        words.forEachIndexed { i, (word, line) -> y = word(binds.keys.size + i, word, line, y) }
        return y
    }

    private fun Canvas.head(title: String, y: Int): Int {
        text(title, left + 8, y + 6, Theme.title)
        return y + ROW
    }

    private fun Canvas.key(index: Int, bind: Bind, top: Int): Int {
        val isOpen = index == row
        val wrong = if (isOpen && refused.isNotEmpty()) {
            refused
        } else {
            Keys.refusal(bind.key)?.let { "$it, so this does nothing" }.orEmpty()
        }
        val clash = if (bind.key.isEmpty() || wrong.isNotEmpty()) emptyList() else Keys.mappings(bind.key)
        val also = ours.filter { bind.with.isEmpty() && it.second.shown == bind.key }.map { it.first }
        val lines = listOf(wrong.isNotEmpty(), clash.isNotEmpty(), also.isNotEmpty()).count { it }
        val height = ROW + if (!isOpen) 0 else 2 * LINE + 2 + lines * LINE
        if (isOpen) fill(left + 4, top, WIDTH - 8, height - 1, Theme.selected)
        spot(left + 4, top, WIDTH - 8, ROW - 1) { if (isOpen) close() else open(index) }
        val isTwice =
            binds.keys.any { it !== bind && it.key == bind.key && it.with == bind.with && it.place == bind.place } ||
                also.isNotEmpty()
        val color = if (clash.isNotEmpty() || wrong.isNotEmpty()) {
            Theme.red
        } else if (isTwice) {
            Theme.title
        } else {
            Theme.text
        }
        val names = if (isOpen && waits) listOf(held) else listOf(bind.with, bind.key)
        val end = caps(names.filter { it.isNotEmpty() }, top, isOpen && waits, color)
        spot(left + 8, top, end - left - 8, ROW - 1) {
            open(index)
            waits = true
            held = ""
        }
        val what = bind.line.ifEmpty { "write a command" }
        text(
            font.plainSubstrByWidth(what, right - 84 - left - TEXT),
            left + TEXT,
            top + 4,
            if (bind.line.isEmpty()) Theme.dark else Theme.aqua,
        )
        if (wrong.isEmpty()) {
            textRight(bind.place.title, right, top + 4, Theme.quiet)
        } else {
            textRight("does nothing", right, top + 4, Theme.red)
        }
        if (!isOpen) return top + height
        field(top + ROW)
        var y = top + ROW + LINE
        var x = left + INSET
        for (place in Bind.Place.entries) {
            x =
                choice(place.title, x, y, bind.place == place) { change(bind.copy(place = place)) }
        }
        x += 8
        x = choice("sends it", x, y, !bind.isWritten) { change(bind.copy(isWritten = false)) }
        choice("writes it in the chat", x, y, bind.isWritten) { change(bind.copy(isWritten = true)) }
        remove(top + ROW) { binds.set(binds.keys - bind) }
        if (wrong.isNotEmpty()) {
            y += LINE
            text(font.plainSubstrByWidth(wrong, WIDTH - 2 * INSET), left + INSET, y + 3, Theme.red)
        }
        if (also.isNotEmpty()) {
            y += LINE
            val used = "Also: ${also.joinToString()}"
            text(font.plainSubstrByWidth(used, WIDTH - 2 * INSET), left + INSET, y + 3, Theme.title)
        }
        if (clash.isNotEmpty()) {
            y += LINE
            val used = "The game uses it for ${Keys.title(clash.first())}. Who gets it:"
            text(used, left + INSET, y + 3, Theme.red)
            x = left + INSET + font.width(used) + 6
            for (one in Bind.Winner.entries) {
                x =
                    choice(one.title, x, y, bind.winner == one) { change(bind.copy(winner = one)) }
            }
        }
        return top + height
    }

    private fun Canvas.word(index: Int, word: String, line: String, top: Int): Int {
        val isOpen = index == row
        val isHidden = Chats.isTaken(word)
        spot(left + 4, top, WIDTH - 8, ROW - 1) { if (isOpen) close() else open(index) }
        text("/$word", left + 8, top + 4, if (isHidden) Theme.red else Theme.aqua)
        val x = left + 8 + font.width("/$word ")
        text("runs", x, top + 4, Theme.quiet)
        text("/$line", x + font.width("runs "), top + 4)
        if (isHidden) textRight("the server has this command", right, top + 4, Theme.red)
        if (!isOpen) return top + ROW
        field(top + ROW)
        remove(top + ROW) { binds.set(words = binds.words - word) }
        return top + ROW + LINE
    }

    private fun field(y: Int) {
        field.x = left + INSET
        field.y = y
        field.isVisible = y >= LIST && y + 14 <= bottom - 16
    }

    private fun Canvas.remove(y: Int, run: () -> Unit) = button("Remove", right - 44, y, 44, 14) {
        close()
        run()
    }

    private fun Canvas.choice(title: String, x: Int, y: Int, chosen: Boolean, run: () -> Unit): Int {
        val wide = font.width(title) + 8
        button(title, x, y, wide, 14, chosen, run)
        return x + wide + 2
    }

    /** The keys as they look on a keyboard. Returns where they end. */
    private fun Canvas.caps(keys: List<String>, y: Int, isWaiting: Boolean, color: Int = Theme.text): Int {
        var x = left + 8
        val names =
            keys.map(::name) +
                if (isWaiting) {
                    listOf("press a key")
                } else if (keys.isEmpty()) {
                    listOf("none")
                } else {
                    emptyList()
                }
        for (name in names) {
            val wide = maxOf(14, font.width(name) + 8)
            at(x.toFloat(), y + 1f) {
                tile(wide, 14, Theme.slot, if (isWaiting) Theme.title else Theme.selectedTop, cut = 1)
                text(name, (wide - font.width(name) + 1) / 2, 3, color)
            }
            x += wide + 2
        }
        return x
    }

    private fun name(key: String) = Keys.name(key).removePrefix("Left ")

    override fun reaches(x: Int, y: Int) = y < LIST || y in LIST until bottom - 16

    override fun keyPressed(event: KeyEvent): Boolean {
        val bind = binds.keys.getOrNull(row)
        if (waits && bind != null) {
            if (event.isEscape) waits = false else press(bind, InputConstants.getKey(event).name)
            return true
        }
        if (row != NONE && (event.key() == InputConstants.KEY_RETURN || event.isEscape)) {
            close()
            return true
        }
        return super.keyPressed(event)
    }

    private fun press(bind: Bind, key: String) {
        if (held.isEmpty()) {
            held = key
        } else {
            take(bind.copy(key = key, with = held, winner = Bind.Winner.MINE))
        }
    }

    private fun take(bind: Bind) {
        refused = Keys.refusal(bind.key).orEmpty()
        if (refused.isEmpty()) change(bind)
        waits = false
        held = ""
    }

    override fun keyReleased(event: KeyEvent): Boolean {
        val bind = binds.keys.getOrNull(row)
        if (!waits || bind == null || held != InputConstants.getKey(event).name) return super.keyReleased(event)
        take(bind.copy(key = held, with = ""))
        return true
    }

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean): Boolean {
        val bind = binds.keys.getOrNull(row)
        if (!waits || bind == null ||
            event.button() == InputConstants.MOUSE_BUTTON_LEFT
        ) {
            val wasWaiting = waits && bind != null
            val isUsed = super.mouseClicked(event, isDouble)
            // The left button is needed here, so it only says why it cannot be the key.
            if (wasWaiting) {
                val left = InputConstants.Type.MOUSE.getOrCreate(event.button())
                refused = Keys.refusal(left.name).orEmpty()
            }
            return isUsed
        }
        take(
            bind.copy(
                key = InputConstants.Type.MOUSE
                    .getOrCreate(event.button())
                    .name,
                with = held,
            ),
        )
        return true
    }

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double): Boolean {
        scroll -= (amount * 20).toInt()
        return true
    }

    override fun removed() {
        // What you left empty is not a key.
        binds
            .set(
                binds.keys.filter { it.key.isNotEmpty() && it.line.isNotBlank() },
                binds.words.filterValues { it.isNotEmpty() },
            )
        Chats.complete()
    }

    override fun onClose() = minecraft.gui.setScreen(parent)

    private companion object {
        const val NONE = -1
        const val WIDTH = 440
        const val TOP = 8
        const val LIST = TOP + 32
        const val ROW = 17
        const val LINE = 17
        const val TEXT = 92
        const val INSET = 12
        const val LONGEST = 256
    }
}
