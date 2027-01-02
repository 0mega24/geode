package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Modules
import dev.omega24.geode.game.Boards
import dev.omega24.geode.hud.EditedHud
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Layout
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Samples
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.EditorKeys
import dev.omega24.geode.ui.HudEditor
import dev.omega24.geode.ui.HudGrip
import net.fabricmc.fabric.api.client.gametest.v1.TestInput
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.math.abs

/** Parts are put anywhere and back, through a restart and in a small window; the tool shows its fuel and its wait. */
class EditorTest : EditorStage() {
    override fun edit(world: TestSingleplayerContext) {
        world.server.runCommand(
            "execute at @p run summon armor_stand ~ ~ ~3 {NoGravity:1b,CustomNameVisible:1b,CustomName:\"Radiant 4s\"}",
        )
        // Cards that come and go, or that a test before this one left, would stand where the bars go.
        val cards = listOf("alerts", "events", "info", "rates", "sacks").filter(Modules::isRunning)
        context.on { cards.forEach { Modules.set(it, false) } }
        // The window and the scale of the user, where the panel takes half of the screen.
        context.window(2576, 1440, 6)
        edits(6)
    }

    private fun edits(scale: Int) {
        val usual = places()
        context.setScreen { HudEditor(null) }
        context.settle()
        context.on {
            check(it.window.guiScale == scale) { "scale ${it.window.guiScale} and not $scale" }
        }

        val area = context.on {
            Hud.area(it.window.guiScaledWidth, it.window.guiScaledHeight)
        }
        // Two pixels beside the middle, so the lines have to pull it there. Above it a part that comes and goes is nearer.
        choose("scoreboard", scale)
        val board = place("scoreboard")
        val middleX = area.left() + (area.width() - board.width()) / 2
        val middleY = area.top() + (area.height() - board.height()) / 2
        drag("scoreboard", scale, middleX + 2, middleY + 2)
        same(place("scoreboard"), at(board, middleX, middleY)) { "the scoreboard is not in the middle" }
        same(places() - "scoreboard", usual - "scoreboard") { "another part moved too" }

        press("Undo", scale)
        same(places(), usual) { "Undo did not put it back" }
        // With Alt nothing pulls it.
        context.input.holdAlt()
        drag("scoreboard", scale, middleX + 2, middleY - 2)
        context.input.releaseAlt()
        same(place("scoreboard"), at(board, middleX + 2, middleY - 2)) { "Alt did not stop the lines" }

        // The mouse stays where it is, or the panel would come back.
        context.input.pressKey(InputConstants.KEY_LEFT)
        context.input.pressKey(InputConstants.KEY_LEFT)
        context.input.holdShift()
        context.input.pressKey(InputConstants.KEY_UP)
        context.input.releaseShift()
        context.input.pressKey(InputConstants.KEY_DOWN)
        context.settle()
        same(place("scoreboard"), at(board, middleX, middleY - 11)) { "the arrow keys" }
        context.input.moveCursor(1.0, 0.0)
        context.settle()
        press("Undo", scale)
        same(place("scoreboard"), at(board, middleX + 2, middleY - 2)) { "Undo of the arrow keys" }

        // The bars come out of the strip, and the grid goes to the other side.
        choose("bars", scale)
        val bars = place("bars")
        drag("bars", scale, area.right() - bars.width(), area.top())
        choose("grid", scale)
        val grid = place("grid")
        drag("grid", scale, area.left(), area.bottom() - grid.height())
        apart("moved")
        check(place("bars").let { it.right() == area.right() && it.top() == area.top() }) {
            "the bars are at ${place("bars")}"
        }
        same(place("grid"), at(grid, area.left(), area.bottom() - grid.height())) { "the grid" }

        // On top of another part: it stands beside that.
        val before = places()
        choose("scoreboard", scale)
        val taken = place("grid")
        drag("scoreboard", scale, taken.left() + 4, taken.top() + 4)
        apart("dropped on the grid")
        check(place("scoreboard") != before["scoreboard"]) { "the scoreboard did not move" }
        same(place("grid"), taken) { "the grid went away for the scoreboard" }
        press("Undo", scale)
        same(places(), before) { "Undo of the drop on the grid" }

        press("Place", scale)
        press("To its column", scale)
        same(place("scoreboard"), usual.getValue("scoreboard")) { "back to its column" }
        press("Undo", scale)
        same(places(), before) { "Undo of back to its column" }
        press("Redo", scale)
        same(place("scoreboard"), usual.getValue("scoreboard")) { "Redo of back to its column" }
        control { pressKey(InputConstants.KEY_Z) }
        same(places(), before) { "Ctrl Z" }
        several(scale, before)
        corners(scale, before)
        exact(scale, before)
        keys(scale, before)
        gaps(scale, before)
        sees(scale, before)
        styles(scale, before)
        where(before, scale)
        shows(scale)
        leaves(before, usual, scale)
    }

    /** Two parts go together, by the mouse and by the keys, and one Undo takes both back. */
    private fun several(scale: Int, before: Map<String, ScreenRectangle>) {
        val both = listOf("scoreboard", "grid")

        fun moved(x: Int, y: Int) =
            before.mapValues { (name, at) -> if (name in both) at(at, at.left() + x, at.top() + y) else at }
        press("Back", scale)
        choose("scoreboard", scale)
        control { click("grid", scale) }
        check(Fits.says(context, "2 parts")) { "not both are chosen" }
        context.shot("editor-several")
        val grid = place("grid")
        context.input.holdAlt()
        drag("grid", scale, grid.left() + 9, grid.top() - 7)
        context.input.releaseAlt()
        same(places(), moved(9, -7)) { "both by the mouse" }
        apart("both")
        context.input.pressKey(InputConstants.KEY_RIGHT)
        context.settle()
        same(places(), moved(10, -7)) { "both by the arrow keys" }
        repeat(2) { control { pressKey(InputConstants.KEY_Z) } }
        same(places(), before) { "Undo of both" }
        context.input.moveCursor(1.0, 0.0)
        context.settle()
    }

    /** A pulled corner gives the size, and the other corner stays. */
    private fun corners(scale: Int, before: Map<String, ScreenRectangle>) {
        choose("scoreboard", scale)
        val board = place("scoreboard")
        pull(scale, board.right() + 2, board.bottom() + 2, board.width() / 6, board.height() / 6)
        val large = place("scoreboard")
        check(large.width() > board.width() && large.left() == board.left() && large.top() == board.top()) {
            "$board became $large by its lower right corner"
        }
        press("Undo", scale)
        same(places(), before) { "Undo of the corner" }
        // The panel lies on the left ones.
        pull(scale, board.right() + 2, board.top() - 2, -board.width() / 6, board.height() / 6)
        val small = place("scoreboard")
        check(small.width() < board.width() && small.left() == board.left() && small.bottom() == board.bottom()) {
            "$board became $small by its upper right corner"
        }
        press("Undo", scale)
        context.input.pressKey(InputConstants.KEY_EQUALS)
        context.settle()
        same(place("scoreboard").width(), large.width()) { "the key +" }
        context.input.pressKey(InputConstants.KEY_MINUS)
        context.settle()
        same(places(), before) { "the key -" }
        picks(scale)
    }

    /** What you pick from a list is one step, like a click. */
    private fun picks(scale: Int) {
        press("Style", scale)
        // The middle of the row is below the edge of the panel until then.
        context.input.scroll(-3.0)
        context.settle()
        for (words in listOf("one color", "gold")) {
            val (x, y) = Fits.find(context, words)
            context.input.setCursorPos(x, y)
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.settle()
        }
        check(Fits.says(context, "gold")) { "the pick is not in the panel" }
        press("Undo", scale)
        check(Fits.says(context, "one color")) { "Undo of a pick" }
        press("Place", scale)
    }

    private fun pull(scale: Int, x: Int, y: Int, byX: Int, byY: Int) {
        context.input.setCursorPos((x + 0.5) * scale, (y + 0.5) * scale)
        context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.input.setCursorPos((x + byX + 0.5) * scale, (y + byY + 0.5) * scale)
        context.settle()
        context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
    }

    /** A number that you type is how far in it stands from the point that you chose. */
    private fun exact(scale: Int, before: Map<String, ScreenRectangle>) {
        press("Exact", scale)
        val board = place("scoreboard")
        val area = context.on { Hud.area(it.window.guiScaledWidth, it.window.guiScaledHeight) }
        val from = context.on {
            part("scoreboard")
                .layout.free!!
                .side
                .start(area.width(), board.width())
        }
        val (x, y) = Fits.find(context, "X")
        context.input.setCursorPos(x + 20 * scale, y)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        repeat(5) { context.input.pressKey(InputConstants.KEY_BACKSPACE) }
        context.input.typeChars("23")
        context.settle()
        same(place("scoreboard"), at(board, area.left() + from + 23, board.top())) { "23 pixels" }
        context.shot("editor-exact")
        press("Undo", scale)
        same(places(), before) { "Undo of the number" }
        press("Place", scale)
    }

    private fun keys(scale: Int, before: Map<String, ScreenRectangle>) {
        fun key(key: Int) {
            context.input.pressKey(key)
            context.settle()
        }
        listOf(InputConstants.KEY_G, InputConstants.KEY_S, InputConstants.KEY_B).forEach(::key)
        check(EditorKeys.hasGrid && !EditorKeys.hasLines && EditorKeys.isBlurred) { "the keys G, S and B" }
        val board = place("scoreboard")
        val area = context.on { Hud.area(it.window.guiScaledWidth, it.window.guiScaledHeight) }
        drag("scoreboard", scale, board.left() + 13, board.top() + 3)
        val now = place("scoreboard")
        check((now.left() - area.left()) % HudGrip.GRID == 0 && (now.top() - area.top()) % HudGrip.GRID == 0) {
            "$now is not on the grid"
        }
        context.shot("editor-grid")
        control { pressKey(InputConstants.KEY_Z) }
        same(places(), before) { "Undo of the grid" }
        listOf(InputConstants.KEY_G, InputConstants.KEY_S, InputConstants.KEY_B).forEach(::key)
        check(Fits.says(context, "hide this")) { "the keys are not shown" }
        key(InputConstants.KEY_H)
        check(Fits.says(context, "hide this", wanted = false)) { "H does not hide the keys" }
        key(InputConstants.KEY_H)
    }

    /** Between two others it goes to where both gaps are the same, and you see how wide they are. */
    private fun gaps(scale: Int, before: Map<String, ScreenRectangle>) {
        val area = context.on { Hud.area(it.window.guiScaledWidth, it.window.guiScaledHeight) }
        drag("bars", scale, area.left(), area.top())
        val (top, low) = place("bars").bottom() to place("grid").top()
        val board = place("scoreboard")
        val middle = top + (low - top - board.height()) / 2
        drag("scoreboard", scale, area.left(), middle + 2) {
            context.settle()
            context.shot("editor-gaps")
        }
        val now = place("scoreboard")
        check(abs((now.top() - top) - (low - now.bottom())) <= 1) { "$now is not between $top and $low" }
        repeat(2) { control { pressKey(InputConstants.KEY_Z) } }
        same(places(), before) { "Undo of the gaps" }
        context.input.moveCursor(1.0, 0.0)
        context.settle()
    }

    /** Made-up values, another ground and one kind of part: none of them moves anything of yours. */
    private fun sees(scale: Int, before: Map<String, ScreenRectangle>) {
        fun key(key: Int) {
            context.input.pressKey(key)
            context.settle()
        }
        context.shot("editor-panel")
        key(InputConstants.KEY_V)
        check(context.on { Hud.drawn.keys.any { it.isEmptyNow() } }) { "no part shows made-up values" }
        val (keysX, keysY) = Fits.find(context, "hide this").let { (x, y) ->
            (x / scale).toInt() to (y / scale).toInt()
        }
        val under = context.on {
            Hud.taken
                .filterValues { it.containsPoint(keysX, keysY) }
                .keys
                .map { it.name }
        }
        check(under.isEmpty()) { "the keys lie under $under" }
        for (ground in listOf(EditorKeys.SNOW, EditorKeys.CAVE, EditorKeys.SKY)) {
            key(InputConstants.KEY_C)
            same(EditorKeys.ground, ground) { "the key C" }
            context.shot("editor-$ground")
        }
        key(InputConstants.KEY_C)
        same(EditorKeys.ground, EditorKeys.WORLD) { "the world again" }
        key(InputConstants.KEY_V)
        same(places(), before) { "after the made-up values" }
        for (kind in PartKind.entries) {
            key(InputConstants.KEY_K)
            same(EditedHud.only, kind) { "the key K" }
            if (kind == part("scoreboard").kind) context.shot("editor-kind")
        }
        same(places(), before) { "with one kind" }
        key(InputConstants.KEY_K)
        same(EditedHud.only, null) { "all kinds again" }
    }

    /** A color by the wheel and by its hex, a wider card and more room between its lines, all on the page "Style". */
    private fun styles(scale: Int, before: Map<String, ScreenRectangle>) {
        val look = { context.on { part("scoreboard").look } }
        press("Style", scale)
        // Two rows say so, and the lower one is the text color.
        press("theme", scale)
        // The button stands at the lower right of the wheel.
        val (left, top) = Fits.find(context, "Default").let { (x, y) -> x / scale - 124 to y / scale - 66 }

        fun mouse(x: Double, y: Double) = context.input.setCursorPos(x * scale, y * scale)
        context.shot("editor-wheel")
        check(Theme.write(Theme.text) in Fits.frame(context)) { "the color of the theme is not in the field" }
        // Its right end is a full red; then down with the button held, which is another color.
        mouse(left + 70, top + 36)
        context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
        val red = look().ink
        check(red shr 16 and 0xFF == 0xFF && red and 0xFF < 0x20) { "the right end is %08X".format(red) }
        mouse(left + 14, top + 14)
        context.settle()
        context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
        check(look().ink != red) { "the wheel does not follow the mouse" }
        control { pressKey(InputConstants.KEY_Z) }
        same(look().ink, Theme.text) { "Undo of the wheel" }

        mouse(left + 112, top + 6)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
        context.input.typeChars("#FFD0A0")
        context.input.pressKey(InputConstants.KEY_RETURN)
        context.settle()
        same("%08X".format(look().ink), "FFFFD0A0") { "the hex" }
        context.command("scoreboard ground #203860")
        context.command("scoreboard wide 120")
        context.command("scoreboard tall 150")
        context.settle()
        val board = before.getValue("scoreboard")
        val now = place("scoreboard")
        check(now.width() > board.width() && now.height() > board.height()) { "$board became $now" }
        apart("wider")
        context.shot("editor-colors")
        listOf("ink", "ground", "wide", "tall").forEach { context.command("scoreboard $it reset") }
        press("Place", scale)
        same(places(), before) { "after the looks" }
    }

    /** A place of its own on this island: the usual one stays for the others, but for the one that gets a copy. */
    private fun where(before: Map<String, ScreenRectangle>, scale: Int) {
        val free = { context.on { "${part("scoreboard").layout.free}" } }
        val usual = free()
        press("Custom", scale)
        same(places(), before) { "a place of its own" }
        val board = place("scoreboard")
        drag("scoreboard", scale, board.left() + 9, board.top())
        val own = free()
        check(own != usual && context.on { part("scoreboard").layout.place.value } == usual) { "$usual became $own" }
        press("Copy to", scale)
        val names = Fits.all(context)
        val cut = Layout.ISLANDS.filter { it !in names }
        check(cut.isEmpty()) { "cut: $cut in $names" }
        press("Hub", scale)
        context.shot("editor-copy")
        for ((island, wanted) in listOf("Hub" to own, "Garden" to usual, "Crystal Hollows" to own)) {
            fake.tab("§b§lInfo", "Area: §b$island")
            waitFor(context, { "not in $island" }) { Boards.place.island == island }
            same(free(), wanted) { "the place in $island" }
        }
        press("Back", scale)
        context.shot("editor-own-place")
        press("Shared", scale)
        same(free(), usual) { "as always" }
        press("Undo", scale)
        same(free(), own) { "Undo of as always" }
        press("Reset", scale)
        check(context.on { part("scoreboard").layout.all.none { it.isChanged } }) {
            "Reset leaves a place of an island"
        }
        press("Undo", scale)
        same(free(), own) { "Undo of Reset" }
        context.on {
            part("scoreboard")
                .layout.all
                .filter { '@' in it.key }
                .forEach { it.set("reset") }
        }
        same(free(), usual) { "without a place of an island" }
    }

    /** While you edit it you see it, whatever you hold. */
    private fun shows(scale: Int) {
        val isThere = { Hud.drawn.any { it.key.name == "scoreboard" && it.value.width() > 0 } }
        press("When", scale)
        press("Rogue Sword", scale)
        context.shot("editor-when")
        fake.select(0)
        context.settle()
        check(context.on { isThere() }) { "gone while you edit it" }
        context.setScreen { null }
        waitFor(context, { "it stays with another item" }) { !isThere() }
        fake.select(1)
        waitFor(context, { "it is not there with its item" }) { isThere() }
        context.command("scoreboard hand reset")
    }

    private fun HudPart.isEmptyNow() = !visible && Samples.card(this) != null

    private fun control(press: TestInput.() -> Unit) {
        context.input.holdControl()
        context.input.press()
        context.settle()
        context.input.releaseControl()
        context.settle()
    }

    private fun TestInput.click(name: String, scale: Int) {
        val (x, y) = grip(name)
        setCursorPos((x + 0.5) * scale, (y + 0.5) * scale)
        pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
    }

    /** With the editor closed all stays: after a restart, and in a small window as far as there is room. */
    private fun leaves(before: Map<String, ScreenRectangle>, usual: Map<String, ScreenRectangle>, scale: Int) {
        val window = context.on { it.window.screenWidth to it.window.screenHeight }
        // The game writes the name of the new item above the grid, wherever that is.
        fake.chat("A line of chat that is as wide as the grid, or more")
        fake.select(0)
        fake.select(1)
        same(places(), before) { "closed" }
        apart("closed")
        val helpers = mapOf("snap" to false, "grid" to true, "blur" to true, "samples" to true, "keys" to false)

        fun set(name: String, isOn: Boolean) = context.command("editor $name ${if (isOn) "on" else "off"}")
        helpers.forEach { (name, isOn) -> set(name, isOn) }
        context.command("editor ground cave")
        fromFile()
        context.on {
            check(!EditorKeys.hasLines && EditorKeys.hasGrid && EditorKeys.isBlurred && !EditorKeys.hasList) {
                "the helpers are not kept"
            }
            same(EditorKeys.ground to Samples.isOn(), EditorKeys.CAVE to true) { "the ground and the values" }
        }
        helpers.forEach { (name, isOn) -> set(name, !isOn) }
        context.command("editor ground world")
        fake.actionBar(ACTION_BAR)
        same(places(), before) { "after a restart" }

        context.input.resizeWindow(320 * scale, 240 * scale)
        context.settle()
        context.on {
            check(it.window.guiScaledWidth == 320 && it.window.guiScale == scale) {
                "the window is ${it.window.guiScaledWidth} wide"
            }
        }
        apart("small")
        fake.sidebar(*(SIDEBAR.toList() + List(9) { "Line number $it: §6${it * 1111}" }).toTypedArray())
        context.settle()
        apart("small and long")
        fake.sidebar(*SIDEBAR)
        context.input.resizeWindow(window.first, window.second)
        context.settle()

        context.setScreen { HudEditor(null) }
        context.settle()
        // It was longer for a while, and keeps that room until you move it or the window changes.
        same(places(), before) { "the large window again" }
        press("Reset all", scale)
        same(places(), usual) { "Reset all" }
        press("Undo", scale)
        same(places(), before) { "Undo of Reset all" }
        press("Reset all", scale)
        context.setScreen { null }
        context.settle()
        same(places(), usual) { "all back" }
    }

    /** Where all parts are, by name, without what comes and goes by itself. */
    private fun places() =
        context.on {
            Hud.drawn
                .mapKeys { it.key.name }
                .filterKeys { it in STAYING }
                .toSortedMap()
        }

    private companion object {
        val STAYING = setOf("scoreboard", "bars", "grid", "strip")
    }
}
