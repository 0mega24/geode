package dev.omega24.geode.module.keys

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Setting
import dev.omega24.geode.core.SettingPlaces
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Keys
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.Space
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.PageFit
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.Rail
import dev.omega24.geode.ui.components.StillParts
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.even
import dev.omega24.geode.ui.components.field
import dev.omega24.geode.ui.components.plate
import dev.omega24.geode.ui.components.wanted
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/** Your keys and short words in one list. Click a row to change it, click its keys to press new ones. */
class KeysScreen(private val binds: Binds, private val parent: Screen?) :
    CanvasScreen("Keybinds"),
    CoversHud {
    /** Which row is open: a key, or a short word counted after the keys. */
    private var row = NONE

    /** A key that went down while the row waits for one; the next key goes with it. */
    private var held = ""
    private var waits = false

    /** Why the open row did not take the key that you pressed. */
    private var refused = ""

    /** The open row was added just now, so the page goes to it. */
    private var isNew = false
    private val field = EditBox(Minecraft.getInstance().font, 0, 0, WIDTH, 9, Component.literal("Command")).apply {
        setBordered(false)
        setMaxLength(LONGEST)
        setResponder(::write)
    }
    private val words get() = binds.words.entries.toList()
    private val page = MenuPage(
        Rail(),
        WIDTH..WIDTH,
        still = StillParts(top = { head() }),
        fit = PageFit(isFull = true),
    ) { content() }

    private fun open(index: Int) {
        row = NONE
        waits = false
        refused = ""
        val word = words.getOrNull(index - binds.keys.size)
        field.value = binds.keys.getOrNull(index)?.line ?: word?.let { "${it.key} /${it.value}" }.orEmpty()
        row = index
        focused = field
        page.renew()
    }

    private fun write(text: String) {
        val bind = binds.keys.getOrNull(row)
        if (bind != null) return change(bind.copy(line = text))
        val old = words.getOrNull(row - binds.keys.size) ?: return
        val word = text.substringBefore(' ').removePrefix("/")
        val line = text.substringAfter(' ', "").trim().removePrefix("/")
        // Keeps its place in the list. A word that you have already stays as it was.
        if (word.isEmpty() || (word != old.key && word in binds.words)) return
        set(words = words.associate { if (it.key == old.key) word to line else it.key to it.value })
    }

    private fun change(new: Bind) = set(binds.keys.mapIndexed { i, old -> if (i == row) new else old })

    private fun set(keys: List<Bind> = binds.keys, words: Map<String, String> = binds.words) {
        binds.set(keys, words)
        page.renew()
    }

    private fun close() {
        row = NONE
        waits = false
        focused = null
        page.renew()
    }

    override fun Canvas.draw() {
        page.draw(this, this@KeysScreen)
        isNew = false
    }

    private fun StyledComponents.head(): Box {
        val add = button("Add a key") {
            set(binds.keys + Bind())
            isNew = true
            open(binds.keys.lastIndex)
            waits = true
        }
        val import = button("From CommandKeys") {
            Chats.tell(Main.import(binds))
            page.renew()
        }
        val buttons = listOfNotNull(import.takeIf { Main.commandKeys != null }, add)
        val words = ends(row("Keybinds"), row("§7One key press sends one command."))
        return headline(words, beside(*buttons.toTypedArray()))
    }

    /** The caps of all keys are one column, so each command starts at the same place. */
    private fun StyledComponents.content(): Box {
        val ours = Keys.ours()
        val clashes = binds.keys.mapIndexed { i, bind -> Clash(bind, i == row, ours) }
        val set = settings()
        val mine = binds.keys.mapIndexed { i, bind -> caps(i, bind, clashes[i].color) }
        val caps = even(CAPS, mine + set.map { (_, setting) -> cap(setting) })
        val keys = binds.keys.mapIndexed { i, bind -> key(i, bind, clashes[i], caps[i]) }
        return groups(
            if (keys.isEmpty()) text("§7No keys yet.") else rows(keys),
            list("Keys of Geode, set where they belong", set.zip(caps.drop(mine.size)) { key, cap -> ours(key, cap) }),
            short(),
        )
    }

    /** The keys in the settings of the modules, each with the title of its module. */
    private fun settings() = Modules.all().filter { it.isOn }.flatMap { info ->
        val name = SettingPlaces.title(info.switch)
        info.settings.filter { it.kind is Kind.Key && it.shown.isNotEmpty() }.map { name to it }
    }

    private fun StyledComponents.ours(key: Pair<String, Setting<*>>, cap: Box) =
        plate(pictured(cap, ends(row("§7${key.second.title}"), row("§8${key.first}"))), around = Space.NEAR)

    private fun StyledComponents.cap(setting: Setting<*>): Box {
        val isWrong = Keys.refusal(setting.kind, setting.shown) != null
        return cap(if (isWrong) "§c${name(setting.shown)}" else name(setting.shown))
    }

    private fun StyledComponents.short(): Box {
        val add = button("Add") {
            val word = generateSequence(1) { it + 1 }.map { "new$it" }.first { it !in binds.words }
            set(words = binds.words + (word to ""))
            isNew = true
            open(binds.keys.size + binds.words.size - 1)
        }
        val all = words.mapIndexed { i, (word, line) -> word(binds.keys.size + i, word, line) }
        return rows(listOf(pictured(row("§eShort commands"), add)) + all)
    }

    /** What else has the key of [bind], and why it may do nothing. */
    private inner class Clash(bind: Bind, isOpen: Boolean, ours: List<Pair<String, Setting<*>>>) {
        val wrong = refused.takeIf { isOpen && it.isNotEmpty() }
            ?: Keys.refusal(bind.key)?.let { "$it, so this does nothing" }
        val game = if (bind.key.isEmpty() || wrong != null) emptyList() else Keys.mappings(bind.key)
        val also = ours.filter { bind.with.isEmpty() && it.second.shown == bind.key }.map { it.first }
        private val isTwice = also.isNotEmpty() ||
            binds.keys.any { it !== bind && it.key == bind.key && it.with == bind.with && it.place == bind.place }
        val color = if (game.isNotEmpty() || wrong != null) {
            "§c"
        } else if (isTwice) {
            "§e"
        } else {
            "§f"
        }
    }

    private fun StyledComponents.key(index: Int, bind: Bind, clash: Clash, caps: Box): Box {
        val what = row(if (bind.line.isEmpty()) "§8write a command" else "§b${bind.line}")
        val place = row(if (clash.wrong == null) "§7${bind.place.title}" else "§cdoes nothing")
        val line = pictured(caps, ends(what, place))
        if (index != row) return line(index, line)
        val places = Bind.Place.entries.map { one ->
            button(one.title, bind.place == one) { change(bind.copy(place = one)) }
        }
        val ways = listOf("sends it" to false, "writes it in the chat" to true).map { (title, isWritten) ->
            button(title, bind.isWritten == isWritten) { change(bind.copy(isWritten = isWritten)) }
        }
        val parts = listOfNotNull(
            line,
            written("/command or a chat line; a | b takes turns") { set(binds.keys - bind) },
            flow(places),
            flow(ways),
            clash.wrong?.let { text("§c$it") },
            if (clash.also.isEmpty()) null else text("§eAlso: ${clash.also.joinToString()}"),
        )
        return line(index, groups(*(parts + winner(bind, clash.game)).toTypedArray()))
    }

    private fun StyledComponents.winner(bind: Bind, game: List<KeyMapping>): List<Box> {
        val title = game.firstOrNull()?.let(Keys::title) ?: return emptyList()
        val ways = Bind.Winner.entries.map { one ->
            button(one.title, bind.winner == one) { change(bind.copy(winner = one)) }
        }
        return listOf(text("§cThe game uses it for $title. Who gets it:"), flow(ways))
    }

    private fun StyledComponents.word(index: Int, word: String, line: String): Box {
        val name = if (Chats.isTaken(word)) "§c/$word" else "§b/$word"
        val what = row("$name §7runs §f/$line")
        val all = if (Chats.isTaken(word)) ends(what, row("§cthe server has this command")) else what
        if (index != row) return line(index, all)
        return line(index, groups(all, written("h /warp hub") { set(words = binds.words - word) }))
    }

    /** A row of yours, which a click opens and closes. */
    private fun StyledComponents.line(index: Int, inside: Box): Box {
        val isOpen = index == row
        val press = Press { if (isOpen) close() else open(index) }
        val plate = plate(inside, MenuItemState.CHOSEN.takeIf { isOpen }, press, around = Space.NEAR)
        return if (isOpen && isNew) plate.wanted() else plate
    }

    private fun StyledComponents.written(hint: String, remove: () -> Unit) = toolbar(
        emptyList(),
        field(field, hint),
        listOf(
            button("Remove") {
                close()
                remove()
            },
        ),
    )

    /** The keys as they look on a keyboard. A click asks for new ones. */
    private fun StyledComponents.caps(index: Int, bind: Bind, color: String): Box {
        val isWaiting = index == row && waits
        val press = Press {
            open(index)
            waits = true
            held = ""
        }
        val keys = (if (isWaiting) listOf(held) else listOf(bind.with, bind.key)).filter { it.isNotEmpty() }.map(::name)
        val all = if (isWaiting) keys + "press a key" else keys.ifEmpty { listOf("none") }
        return beside(*all.map { cap("$color$it", press, isWaiting) }.toTypedArray())
    }

    private fun StyledComponents.cap(name: String, press: Press = Press(), isWaiting: Boolean = false): Box {
        val cap = plate(row(name), MenuItemState.CHOSEN.takeIf { isWaiting }, press, around = Space.NEAR)
        return Box(cap.need) { cap.lay(cap.need) }
    }

    private fun name(key: String) = Keys.name(key).removePrefix("Left ")

    override fun keyPressed(event: KeyEvent): Boolean {
        val bind = binds.keys.getOrNull(row)
        if (waits && bind != null) {
            if (event.isEscape) waits = false else press(bind, InputConstants.getKey(event).name)
            page.renew()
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
        page.renew()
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
                page.renew()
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

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double) = page.wheel(amount)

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

        /** In pixels of the game. Longer names of keys make the column of the [CAPS] wider. */
        const val WIDTH = 440
        const val CAPS = 84
        const val LONGEST = 256
    }
}
