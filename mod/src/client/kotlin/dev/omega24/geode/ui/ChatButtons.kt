package dev.omega24.geode.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.MenuBlur
import dev.omega24.geode.game.Prompt
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.plain
import dev.omega24.geode.game.withoutPictures
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.ChatInput
import dev.omega24.geode.hud.ChatMotion
import dev.omega24.geode.hud.ChatTab
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.OpenTabs
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.loader.SwappableListener
import dev.omega24.geode.mixin.ChatScreenAccessor
import dev.omega24.geode.mixin.HintsAccessor
import dev.omega24.geode.mixin.SuggestionsAccessor
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.ActiveTextCollector
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.components.CommandSuggestions
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.util.ARGB
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.ceil

/** What the open chat has around its lines: who said them, and what to copy after a right click on one. */
object ChatButtons {
    private val clicks = Clicks()
    private var menus = emptyList<SmallMenu>()
    private var search: ChatSearch? = null

    /** Only one thing at a time lies over the lines. */
    val hasMenu get() = (menus.isNotEmpty() || DropDown.isOpen) && Minecraft.getInstance().gui.screen() is ChatScreen

    /** The question that a click anywhere answers; null when only a click on the answer does. */
    var prompt: Prompt? = null

    /** Whether the small menu also has what you can do with the person who wrote the line. */
    var hasPeople = false

    /** Whether a right click on a tab keeps its lines beside those of the open one. */
    var canCombine = false
        set(new) {
            field = new
            if (!new) OpenTabs.beside = emptySet()
        }

    /** Where each tab stands, for a right click. */
    private val places = HashMap<ChatTab?, ScreenRectangle>()

    internal fun start() = SwappableListener.of(ScreenEvents.AFTER_INIT).register { _, screen, _, _ ->
        if (screen !is ChatScreen) return@register
        menus = emptyList()
        ChatMotion.open()
        ChatBox.words = emptyList()
        search = screen.children().firstNotNullOfOrNull { it as? EditBox }?.let { ChatSearch(screen, it) }
        ScreenKeyboardEvents.allowKeyPress(screen).register { _, event ->
            !ChatBox.isOurs || (search?.takes(event) != true && !isStuck(screen, event))
        }
        ScreenEvents.beforeExtract(screen).register { _, graphics, _, _, _ ->
            place(screen)
            if (!ChatBox.isOurs) return@register
            val game = Minecraft.getInstance()
            Canvas(graphics, game.font, game.window.guiScale, 0f).run {
                blur(screen)
                ground(screen)
            }
        }
        ScreenEvents.afterExtract(screen).register { _, graphics, mouseX, mouseY, _ ->
            if (!ChatBox.isOurs) return@register
            val game = Minecraft.getInstance()
            clicks.draw(mouseX, mouseY) { Canvas(graphics, game.font, game.window.guiScale, 0f).draw(screen) }
            val words = written(screen)
            hold(screen, mouseX, mouseY, isWriting = words != wrote)
            wrote = words
        }
        ScreenMouseEvents.allowMouseClick(screen).register { _, click ->
            if (!ChatBox.isOurs) return@register true
            hold(screen, click.x().toInt(), click.y().toInt(), isWriting = false)
            !takes(screen, click)
        }
        ScreenEvents.remove(screen).register {
            OpenTabs.closed()
            ChatInput.hint = 0
            ChatInput.hold(false)
            ChatBox.words = emptyList()
        }
    }

    /** What stood in the line and in the search in the last frame. */
    private var wrote: Any? = null

    private fun written(screen: Screen) =
        screen.children().firstNotNullOf { it as? EditBox }.value to ChatBox.words

    /** The tabs stay below the mouse while you click through them or choose from their list. */
    private fun hold(screen: Screen, x: Int, y: Int, isWriting: Boolean) {
        val top = OpenTabs.top(screen.height - ChatInput.HIGH)
        val isOnTabs = OpenTabs.areShown && x < ChatBox.right && y in top until top + ChatTab.PITCH
        ChatInput.hold(!isWriting && (isOnTabs || DropDown.isOpen))
    }

    /** The game puts all that belongs to the line at the end of the screen, so the screen ends where the line does. */
    private fun place(screen: Screen) {
        val window = Minecraft.getInstance().window
        screen.width = minOf(window.guiScaledWidth, ChatInput.right)
        screen.height = window.guiScaledHeight - ChatInput.floor
        val box = screen.children().firstNotNullOf { it as? EditBox }
        box.y = screen.height - INPUT
        if (!ChatBox.isOurs) box.end(screen.width)
        search?.place()
        ChatInput.hint = if (ChatBox.isOurs) hint(screen) else 0
    }

    /** How much of the room above the line the game takes for the hint or for the list of commands. */
    private fun hint(screen: Screen): Int {
        val hints = (screen as ChatScreenAccessor).`geode$hints`() as HintsAccessor
        val list = hints.`geode$list`() as? SuggestionsAccessor
        val rows = hints.`geode$usage`().size * CommandSuggestions.LINE_HEIGHT
        val high = list?.run { `geode$place`().height } ?: rows
        return if (high > 0) high + AROUND_HINT else 0
    }

    /** Of the world and what the game has on it, only what is behind the chat. */
    private fun Canvas.blur(screen: Screen) {
        val (top, low) = screen.height - ChatInput.HIGH to low(screen)
        val chat = ScreenRectangle(0, ChatInput.top, ChatBox.right, top - ChatInput.top)
        val line =
            ScreenRectangle(0, top, maxOf(screen.width - BESIDE, minOf(screen.width, chat.right())), low - top)
        if (MenuBlur.ask(WorldRenderTweaks.menuBlur(), listOf(chat, line)) == 0) return
        graphics.nextStratum()
        graphics.blurBeforeThisStratum()
    }

    /** Where its ground ends: in place of the status bar it goes down to the edge. */
    private fun low(screen: Screen) = screen.height + if (ChatInput.isOnStrip) ChatInput.floor else -BESIDE

    /** Your words stay in the line when they can go nowhere, and the end of the line says why. */
    private fun isStuck(screen: Screen, event: KeyEvent) = event.isConfirmation && TabWriter.isStuck &&
        screen
            .children()
            .firstNotNullOf { it as? EditBox }
            .value
            .let { it.isNotBlank() && !it.startsWith("/") }

    private fun Canvas.draw(screen: Screen) = with(clicks) {
        places.clear()
        val box = screen.children().firstNotNullOf { it as? EditBox }
        val input = box.value
        TabWriter.typing(input)
        val target = TabWriter.target?.takeIf { !input.startsWith("/") }
        box.end(screen.width - if (target == null) 0 else font.width(target) + 2 * LEFT)
        // The list of commands of the game opens above the line that you write.
        if (input.startsWith("/")) {
            if (OpenTabs.areOnTop) tabs(screen)
        } else {
            tabs(screen)
            search?.takeIf { it.isOpen }?.run { draw() } ?: channel(screen, target, font.width(input))
        }
        ChatBox.clock?.let { clock ->
            times(clock)
            if (ChatBox.hasBoxes) ChatBox.upper { times(clock) }
        }
        if (ChatBox.hasBoxes) names()
        // The lines behind it must not shine through.
        if (menus.isNotEmpty()) graphics.nextStratum()
        for (menu in menus) with(menu) { draw(clicks) }
    }

    /** What the game leaves without a ground, so that all of the chat is one area: the tabs, the names and where no line is. */
    private fun Canvas.ground(screen: Screen) {
        val ground = ARGB.black(
            Minecraft
                .getInstance()
                .options
                .textBackgroundOpacity()
                .get()
                .toFloat(),
        )
        for (box in ChatBox.boxes()) fill(0, box.top, ChatBox.right, box.first - box.top, ground)
        val line = screen.height - ChatInput.HIGH
        fill(0, line - ChatInput.overLine, ChatBox.right, ChatInput.overLine, ground)
        val end = screen.width - BESIDE
        val right = minOf(screen.width, ChatBox.right)
        fill(0, line, BESIDE, ChatInput.HIGH - BESIDE, ground)
        if (end < right) fill(end, line, right - end, ChatInput.HIGH - BESIDE, ground)
        val below = screen.height - BESIDE
        fill(0, below, maxOf(end, right), low(screen) - below, ground)
    }

    /** The name of each box above its lines. */
    private fun Canvas.names() {
        for (box in ChatBox.boxes()) {
            at(LEFT.toFloat(), box.top + 4f, MenuTheme.small(guiScale)) { text(box.name.orEmpty(), 0, 0, Theme.quiet) }
        }
    }

    /** Your words scroll before what stands at the end of the line, and where you write stays in sight. */
    private fun EditBox.end(right: Int) {
        if (x + width == right) return
        width = right - x
        moveCursor(0, false)
    }

    private class Tab(
        val title: String,
        val isOpen: Boolean,
        val tab: ChatTab? = null,
        val hasList: Boolean = false,
        val open: (ScreenRectangle) -> Unit,
    ) {
        /** What stands behind the words. */
        val sign = if (hasList) ChatTab.ARROW else 0
    }

    private fun count(tabs: List<ChatTab?>): String {
        val count = if (OpenTabs.counts) tabs.sumOf { OpenTabs.heard.unseen[it] ?: 0 } else 0
        return if (count > 0) " §b$count" else ""
    }

    private fun isBeside(tab: ChatTab?) = tab in OpenTabs.beside

    private fun isOpen(tab: ChatTab?) = tab == OpenTabs.only || (isBeside(tab) && OpenTabs.only != null)

    private fun title(tab: ChatTab?) = (if (isBeside(tab)) "§b" else "") + ChatTab.title(tab) + count(listOf(tab))

    private fun inRow(tabs: List<ChatTab?>) = tabs.map { tab ->
        Tab(title(tab), isOpen(tab), tab) { OpenTabs.only = tab }
    }

    /** All tabs that are not in the row. It is called as the one of them that is open. */
    private fun list(tabs: List<ChatTab?>): Tab? {
        if (tabs.isEmpty()) return null
        val open = tabs.indexOfFirst { it == OpenTabs.only }
        val name = if (open < 0) ChatTab.MORE else ChatTab.title(tabs[open])
        return Tab(name + count(tabs), tabs.any(::isOpen), hasList = true) { place ->
            val picks = tabs.map { Pick(Component.literal(title(it))) }
            DropDown.open(place, Picks(picks, open, { combine(tabs[it]) }) { OpenTabs.only = tabs[it] })
        }
    }

    private fun search() = search?.takeIf { ChatBox.canSearch }?.let {
        Tab(ChatTab.SEARCH, it.isOpen) { _ -> it.turn() }
    }

    /** With less around the words when there is little room, then smaller. The search is at the right end. */
    private fun Canvas.tabs(screen: Screen) = with(clicks) {
        if (!OpenTabs.areShown) return@with
        val row = OpenTabs.row()
        val search = search()
        val tabs = inRow(row) + listOfNotNull(list(OpenTabs.listed(row)), search)
        val top = OpenTabs.top(screen.height - ChatInput.HIGH) + 1
        val end = ChatBox.right - LEFT

        fun widths(size: Float) = tabs.map { ceil(font.width(it.title) * size).toInt() + it.sign }
        val size = if (ChatTab.wide(widths(1f)) <= end - LEFT) 1f else MenuTheme.small(guiScale)
        val widths = widths(size)
        val free = end - LEFT - ChatTab.wide(widths)
        val around = (ChatTab.TIGHT + free / tabs.size).coerceIn(ChatTab.TIGHT, ChatTab.AROUND)
        var x = LEFT
        for ((tab, wide) in tabs.zip(widths)) {
            val width = wide + around
            val left = if (tab === tabs.last() && search != null) end - width else x
            val place = ScreenRectangle(left, top, width, SmallMenu.ROW)
            tab(tab, place, size)
            if (!tab.hasList && tab.title != ChatTab.SEARCH) places[tab.tab] = place
            x += width + ChatTab.BETWEEN
        }
    }

    /** Its words have this [size]. */
    private fun Canvas.tab(tab: Tab, place: ScreenRectangle, size: Float) = with(clicks) {
        button("", place.left(), place.top(), place.width(), place.height(), tab.isOpen) { tab.open(place) }
        val isLit = tab.isOpen || over(place.left(), place.top(), place.width(), place.height())
        val color = if (isLit) Theme.text else Theme.quiet
        val wide = ceil(font.width(tab.title) * size).toInt()
        val left = place.left() + (place.width() - tab.sign - wide + 1) / 2
        val top = place.top() + (place.height() - ceil(LETTER * size).toInt()) / 2
        at(left.toFloat(), top.toFloat(), size) { text(tab.title, 0, 0, color) }
        if (tab.hasList) arrow(left + wide + tab.sign - ARROW, place.top() + place.height() / 2, color)
    }

    /** Beside the lines and not in them, so what you copy has no time in it and no line gets longer. */
    private fun Canvas.times(clock: DateTimeFormatter) {
        for ((y, time) in ChatBox.times()) {
            val text = clock.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))
            at(ChatBox.right + 2f, y.toFloat(), MenuTheme.small(guiScale)) { text(text, 0, 0, Theme.quiet) }
        }
    }

    /** At the end of the line that you write: always the [target] of a tab, the rest while your words leave room. */
    private fun Canvas.channel(screen: Screen, target: String?, written: Int) {
        var end = screen.width - LEFT
        if (target != null) {
            end -= font.width(target)
            val color = if (TabWriter.isStuck) Theme.red else Theme.quiet
            at(0f, ChatMotion.input()) { text(target, end, screen.height - INPUT, color) }
            end -= 2 * LEFT
        }
        val word = prompt?.answer?.let { "click: ${it.words}" }
            ?: ChatBox.channel()?.takeIf { target == null }?.let { "to $it" }
            ?: return
        val x = end - font.width(word)
        if (written + 2 * ChatTab.AROUND < x) text(word, x, screen.height - INPUT, Theme.quiet)
    }

    private fun takes(screen: Screen, click: MouseButtonEvent): Boolean {
        if (click.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            val tab = places.keys.find { places[it]?.containsPoint(click.x().toInt(), click.y().toInt()) == true }
            if (combine(tab)) return true
            val message = ChatBox.at(click.y())
            menus = message?.let { menus(screen, click, it) }.orEmpty()
            return message != null
        }
        val wasOpen = menus.isNotEmpty()
        val isUsed = clicks.click(click.x().toInt(), click.y().toInt())
        menus = emptyList()
        return isUsed || wasOpen || answers(screen, click)
    }

    /** Shows the lines of [tab] beside those of the open one, or no longer. */
    private fun combine(tab: ChatTab?): Boolean {
        if (tab == null || !canCombine) return false
        OpenTabs.beside = if (tab in OpenTabs.beside) OpenTabs.beside - tab else OpenTabs.beside + tab
        return true
    }

    /** The first choice comes up under the mouse, so a second click is enough. What sends something is beside it. */
    private fun menus(screen: Screen, click: MouseButtonEvent, message: Component): List<SmallMenu> {
        fun menu(x: Int, choices: List<MenuRow>) =
            SmallMenu(x, SmallMenu.top(click.y().toInt(), choices, screen.height), choices)
        val copy = menu(
            click.x().toInt() - 6,
            listOfNotNull(
                copying("Copy", message.plain),
                copying("Copy with formatting", message.coded),
                ChatBox.lineAt(click.y())?.let { copying("Copy this line", it) },
            ),
        )
        val name = OpenTabs.heard.name(message)?.takeIf { hasPeople }
        val choices = name?.let { PersonMenu.choices(it, message) }.orEmpty().ifEmpty { return listOf(copy) }
        val person = menu(copy.x + copy.width + 2 * LEFT, choices)
        return listOf(
            copy,
            person.takeIf { it.x + it.width + 2 * LEFT < Minecraft.getInstance().window.guiScaledWidth }
                ?: menu(copy.x - 2 * LEFT - person.width, choices),
        )
    }

    private fun copying(title: String, text: String) = MenuRow(title) {
        Minecraft.getInstance().keyboardHandler.clipboard = text.withoutPictures()
    }

    /** A click on something that has a click of its own stays with the game, and so does one where you write. */
    private fun answers(screen: Screen, click: MouseButtonEvent): Boolean {
        val answer = prompt?.answer ?: return false
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT || click.y() >= screen.height - INPUT - 2) return false
        val (hud, window) = Minecraft.getInstance().run { gui.hud to window }
        val finder = ActiveTextCollector.ClickableStyleFinder(screen.font, click.x().toInt(), click.y().toInt())
        hud.chat
            .captureClickableText(finder, window.guiScaledHeight, hud.guiTicks, ChatComponent.DisplayMode.FOREGROUND)
        val own = finder.result()?.clickEvent
        if (own == null || own == answer.click) prompt?.forget()
        return own == null && Chats.answer(answer.click)
    }

    private const val LEFT = 4
    private const val LETTER = 8

    /** How wide the sign on the list is. */
    private const val ARROW = 5

    /** The game leaves one pixel free below the hint, and draws one above a long list. */
    private const val AROUND_HINT = 2

    /** The ground of the line that you write ends so far from both sides and from below. */
    private const val BESIDE = ChatInput.BELOW

    /** From the bottom of the screen to the top of what you write. */
    private const val INPUT = 12
}
