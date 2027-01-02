package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.configDir
import dev.omega24.geode.game.Ability
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Gain
import dev.omega24.geode.game.InventoryChanges
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.Weight
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.EditedHud
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Layout
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Samples
import dev.omega24.geode.hud.Texts
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.loader.HotReloader
import dev.omega24.geode.ui.EditorKeys
import dev.omega24.geode.ui.HudEditor
import dev.omega24.geode.ui.HudGrip
import dev.omega24.geode.ui.SettingsScreen
import dev.omega24.geode.ui.placedSize
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.TestInput
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.math.abs

/** Parts are put anywhere and back, through a restart and in a small window; the tool shows its fuel and its wait. */
class EditorTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            fake.sidebar(*SIDEBAR)
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows")
            listOf("strip on", "grid on").forEach(context::command)
            fake.give(
                0,
                FakeSkyBlock.item(
                    Items.PRISMARINE_SHARD,
                    "DIVAN_DRILL",
                    "§6Divan's Drill",
                    "§7Fuel: §29,280§8/25k",
                    "§6Ability: Maniac Miner  §e§lRIGHT CLICK",
                    "§8Cooldown: §a115s",
                ) { putInt("drill_fuel", 9280) },
            )
            fake.chat("§aYou used your §r§6Maniac Miner §r§aPickaxe Ability!")
            fake.give(
                1,
                FakeSkyBlock.item(
                    Items.GOLDEN_SWORD,
                    "ROGUE_SWORD",
                    "§aRogue Sword",
                    "§6Ability: Speed Boost §e§lRIGHT CLICK",
                    "§8Cooldown: §a5s",
                ) { put("enchantments", CompoundTag().apply { putInt("ultimate_flowstate", 3) }) },
            )
            fake.select(1)
            fake.actionBar(ACTION_BAR)
            world.server.runCommand(
                "execute at @p run summon armor_stand ~ ~ ~3 {NoGravity:1b,CustomNameVisible:1b,CustomName:\"Radiant 4s\"}",
            )
            waitFor(context, { "no wait for the sword" }) {
                Ability.seconds(Dates.now(), "Speed Boost") > 0
            }

            // Cards that come and go, or that a test before this one left, would stand where the bars go.
            val cards = listOf("alerts", "events", "info", "rates", "sacks").filter(Modules::isRunning)
            context.on { cards.forEach { Modules.set(it, false) } }
            // The window and the scale of the user, where the panel takes half of the screen.
            context.window(2576, 1440, 6)
            edits(6)
            context.on { cards.forEach { Modules.set(it, true) } }
            context.window(1920, 1056, 3)
            // Its alert would come again in the middle of the test and need more room.
            world.server.runCommand("kill @e[type=armor_stand]")
            everyPart()
            hidesSmall()
            // Without any module on there is no part, and it opens all the same.
            context.on { Modules.runOnly("nothing") }
            context.setScreen { HudEditor(null) }
            context.settle()
            context.setScreen { null }
            context.on { Modules.runOnly(null) }
            Fits.checkScreens()
        }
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
        // Two pixels beside the middle, so the lines have to pull it there.
        choose("scoreboard", scale)
        val board = place("scoreboard")
        val middleX = area.left() + (area.width() - board.width()) / 2
        val middleY = area.top() + (area.height() - board.height()) / 2
        drag("scoreboard", scale, middleX + 2, middleY - 2)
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

    /** All parts of all modules at once, each at a place of its own, in a window that has room for that. */
    private fun everyPart() {
        val scale = 3
        context.window(2304, 1296, scale)

        val setup = listOf("gear on", "info on", "music on", "rates shown on", "goals add 80 Flawless Ruby")
        setup.forEach(context::command)
        listOf("glacite on", "timers on", "timers next 1").forEach(context::command)
        listOf("flowstate on", "flowstate idle on", "powder on", "powder keeps on").forEach(context::command)
        listOf("  §6§lCHEST LOCKPICKED ", "    §dGemstone Powder §8x1,056", "§e§l" + "▬".repeat(64)).forEach(fake::chat)
        val equipment = listOf(Items.GOLD_NUGGET, Items.LEATHER, Items.STRING, Items.FEATHER)
        fake.menu("(1/3) Loadouts", listOf(10, 19, 28, 37).zip(equipment.map(::ItemStack)).toMap())
        context.settle()
        fake.closeMenu()
        fake.tab(
            "§b§lInfo",
            "Area: §bCrystal Hollows",
            "",
            "§e§lPet:",
            " §7[Lvl 100] §6Bal",
            " §b§lMAX LEVEL",
            "",
            "§e§lEvent: §9Year of the Seal",
            " Ends In: §e2d",
            "",
            "Pity:",
            " Glacite Mineshafts: §b124§8/§b2,000",
        )
        fake.level(34, 0.6f)
        fake.boss(Component.literal("§fObjective: §eTalk to Gulliver"))
        fake.give(8, FakeSkyBlock.item(Items.ARROW, "ARROW", "§fArrow", "§7Remaining: 120"))
        context.setScreen { HudEditor(null) }
        // What comes and goes is there again for each part.
        val feed = {
            fake.actionBar(FULL_BAR)
            context.on {
                HotReloader.mixinCalls.spare().drawsRecordingSign(false, 2_282_000)
                // Nothing that comes into the inventory counts while a screen is open.
                InventoryChanges.changed.send(Gain("§fTest Stone", 1, Gain.ChangeSource.INVENTORY))
                // Rates need some time before they say anything.
                if (Session.items.busy < 30_000) {
                    Session.items.add("§fTest Stone", 0.0, Dates.now() + 50_000)
                    Session.changed.send(Unit)
                }
                // As many as it ever shows: with one more each time its height would hang on the speed of the PC.
                repeat(6) { Alerts.raise("§eA big one, $it", Weight.BIG) }
                Alerts.raise("§eA small one", Weight.SMALL)
            }
            context.settle()
        }
        feed()
        val names = context.on { Hud.movable.map { it.name } }
        // Where the game has its bars stand ours, so those of the game have only a frame.
        val ours = context.on { Hud.movable.filter { it.zone != Zone.GAME }.map { it.name } }
        val bare = ours.filter { Samples.of(it).isEmpty() }
        check(bare.isEmpty()) { "no made-up values for $bare" }
        val empty = mutableSetOf<String>()
        context.input.holdAlt()
        for (name in names) {
            // Its card shows in one area only.
            val area = if (name == "glacite") " §7⏣ §bGlacite Tunnels" else SIDEBAR.first()
            fake.sidebar(area, *SIDEBAR.drop(1).toTypedArray())
            feed()
            choose(name, scale)
            // The area is read some ticks after the sidebar has it.
            if (name == "glacite") waitFor(context, { "no card in the tunnels" }) { part(name).visible }
            if (!context.on { part(name).visible }) empty += name
            val to = context.on { free(it, name) }
            drag(name, scale, to.left(), to.top())
            val now = context.on { Hud.taken[part(name)] }
            // The numbers of this line get more digits while it is dragged.
            val slack = if (name == "info") 8 else 0
            check(now != null && abs(now.left() - to.left()) <= slack && now.top() == to.top()) {
                "$name was dropped at $to and is at $now"
            }
        }
        context.input.releaseAlt()
        fake.sidebar(*SIDEBAR)
        everySetting()
        // No test has music, a horse or a list of favourite items, and here the grid and the bars take the place of the game's.
        // Those of a dungeon are in DungeonsTest.
        val unseen =
            empty - setOf("music", "sacks", "jump", "hotbar", "xpbar", "actionbar", "dungeons", "next", "rooms")
        check(unseen.isEmpty()) { "never seen: $unseen" }
        feed()
        stands(names)
        val texts = context.on { names.map { part(it).layout.place.value } }
        context.setScreen { null }
        fromFile()
        context.setScreen { HudEditor(null) }
        feed()
        same(context.on { names.map { part(it).layout.place.value } }, texts) { "after a restart" }
        stands(names)
        context.input.moveCursor(1.0, 0.0)
        press("Reset all", scale)
        check(context.on { Hud.movable.all { it.layout.free == null } }) {
            "Reset all left a part"
        }
        shrunk(scale, feed)
        buttons(scale, feed)
        runsOut(scale)
        context.setScreen { null }
        fake.noBoss()
        context.on { Session.clear() }
        listOf(
            "gear off",
            "info off",
            "music off",
            "rates shown reset",
            "timers next reset",
            "goals remove Flawless Ruby",
        ).forEach(context::command)
    }

    /** A part stays where you drop it, also when a column grows meanwhile, and when it was small in a full one. */
    private fun shrunk(scale: Int, feed: () -> Unit) {
        context.input.holdAlt()
        feed()
        choose("goal", scale)
        val lowest = context.on {
            Hud.drawn
                .filterKeys { it.zone == part("rates").zone }
                .maxBy { it.value.bottom() }
                .key.name
        }
        context.on { part(lowest).layout.size.set("small") }
        context.settle()
        val last = place(lowest)
        val left = last.left() - place("goal").width() - 1
        drag("goal", scale, left, last.top()) {
            context.on { part(lowest).layout.size.set("large") }
            context.settle()
            check(place(lowest).left() < last.left()) { "$lowest did not grow" }
        }
        same(place("goal"), at(place("goal"), left, last.top())) { "dropped while the column grew" }
        apart("the column makes room")
        press("Back", scale)
        press("Reset all", scale)

        context.window(480 * scale, 264 * scale, scale)
        feed()
        choose("rates", scale)
        val small = place("rates")
        val to = context.on { free(it, "rates") }
        check(to.width() > small.width()) { "the column is not full: $small" }
        drag("rates", scale, to.left(), to.top())
        same(place("rates"), to) { "dropped out of a full column" }
        context.input.releaseAlt()
        press("Back", scale)
        press("Reset all", scale)
        context.window(1920, 1056, scale)
        context.settle()
    }

    /** As wide as the screen, so that two of them have room only below each other. */
    private class Wide(name: String, override val kind: PartKind, private val heights: List<Int>) :
        HudPart(name, Zone.LEFT, 0) {
        override var visible = true
        var grown = 0
        override val width = Minecraft.getInstance().window.guiScaledWidth - 20
        override val height get() = heights[form] + grown
        override val hasForms = true
        override val forms = heights.size - 1

        override fun Canvas.draw() = fill(0, 0, width, height, Theme.slot)
    }

    /** A part that gave way to another one that you placed hides, and then the other one grows. */
    private fun hidesSmall() {
        val scope = Scope("crowd")
        val (large, small) = context.on {
            val high = it.window.guiScaledHeight
            Wide("large", PartKind.CALL, listOf(high * 6 / 10)) to
                Wide("small", PartKind.LIST, listOf(high * 6 / 10, high / 10))
        }
        context.on {
            for (part in listOf(large, small)) {
                Hud.show(scope, part)
                part.layout.place.set("left top 0.0 0.0")
            }
        }

        fun stand(name: String, wanted: List<HudPart>) {
            context.settle()
            same(
                context.on {
                    Hud.taken
                        .filterKeys { it in Hud.drawn }
                        .keys
                        .filter { it is Wide }
                },
                wanted,
            ) { name }
            same(context.on { Hud.taken.getValue(large).height() }, large.height) { "$name: the large one" }
            same(small.form, 1) { "$name: the form of the small one" }
        }
        stand("with little room", listOf(large, small))
        small.visible = false
        large.grown = 4
        stand("one hides and the other grows", listOf(large))
        small.visible = true
        stand("it comes again", listOf(large, small))
        context.on {
            listOf(large, small).forEach { it.layout.place.set("reset") }
            scope.stop()
        }
        context.settle()
    }

    /** What the editor shows of a part stands on a page of the settings too. */
    private fun everySetting() {
        val missing = context.on {
            Hud.movable.flatMap { part ->
                val info = Modules.all().first { it.module.id == Hud.owner(part) }
                val layout = part.layout
                // You drag it to its place, and Up and Down change two parts at once. An island has the same rows again.
                val shown = (layout.all - layout.place - layout.row).filter { '@' !in it.key }
                // The row "Look" has the others in it.
                val listed = info.settings + info.settings.mapNotNull { it.kind as? Kind.Fold }.flatMap { it.all }
                shown.filter { it !in listed }.map { "${part.title}: ${it.title}" }
            }
        }
        check(missing.isEmpty()) { missing.joinToString("\n", "Only the editor has these:\n") }
        val before = context.on { it.gui.screen() }
        for ((key, words) in listOf(
            "grid.fuel" to "Drill fuel bar",
            "gear.armorLooks" to "Appearance: armor",
            "bars.style" to "Bar style",
        )) {
            context.on { SettingsScreen.show(key) }
            context.setScreen(::SettingsScreen)
            context.settle()
            Fits.find(context, words)
        }
        context.setScreen { before }
        context.settle()
    }

    /** An alert is gone after some seconds, and you may still drag it then. Its frame stays where you drop it. */
    private fun runsOut(scale: Int) {
        context.on {
            Commands.run("alerts seconds 2")
            Alerts.raise("§eA", Weight.BIG)
        }
        context.settle()
        choose("alerts", scale)
        val to = context.on { free(it, "alerts") }
        context.input.holdAlt()
        drag("alerts", scale, to.left(), to.top()) {
            waitFor(context, { "the alert does not end" }) { !part("alerts").visible }
        }
        context.input.releaseAlt()
        val now = context.on { Hud.taken[part("alerts")] }
        check(now == to) { "the alert ran out, was dropped at $to and is at $now" }
        context.command("alerts seconds reset")
    }

    /** Up and Down in a column, Snap, and Reset of one part. */
    private fun buttons(scale: Int, feed: () -> Unit) {
        fun row() = context.on {
            Hud.drawn.entries
                .filter { it.key.zone == Zone.NOTES }
                .sortedBy { it.value.top() }
                .map { it.key.name }
        }
        feed()
        choose("rates", scale)
        press("Place", scale)
        val before = row()
        val at = before.indexOf("rates")
        check(at > 0) { "nothing is above the rates: $before" }
        press("Up", scale)
        val up = before.toMutableList().apply { add(at - 1, removeAt(at)) }
        same(row().filter { it in up }, up.filter { it in row() }) { "Up" }
        press("Down", scale)
        same(row().filter { it in before }, before.filter { it in row() }) { "Down" }

        val usual = place("scoreboard")
        val middle = context.on {
            val area = Hud.area(it.window.guiScaledWidth, it.window.guiScaledHeight)
            area.left() + (area.width() - usual.width()) / 2
        }
        press("Back", scale)
        press("Snap: on", scale)
        choose("scoreboard", scale)
        drag("scoreboard", scale, middle + 2, 120)
        same(place("scoreboard").left(), middle + 2) { "Snap is off" }
        press("Back", scale)
        press("Snap: off", scale)
        choose("scoreboard", scale)
        drag("scoreboard", scale, middle + 1, 120)
        same(place("scoreboard").left(), middle) { "Snap is on" }
        val order = context.on { part("rates").layout.row.value }
        press("Reset", scale)
        same(place("scoreboard"), usual) { "Reset of one part" }
        same(context.on { part("rates").layout.row.value }, order) {
            "Reset of one part changed another one"
        }
        press("Back", scale)
        press("Reset all", scale)
    }

    /** The first room for [name] that is not where it is now, away from all others. */
    private fun free(game: Minecraft, name: String): ScreenRectangle {
        val area = Hud.area(game.window.guiScaledWidth, game.window.guiScaledHeight)
        val seen = Hud.drawn.getValue(part(name))
        val now = placedSize(part(name), seen)

        // A line that is empty later has a frame of this height.
        fun high(rect: ScreenRectangle) = maxOf(rect.height(), 18)
        val others = Hud.taken.values.map { ScreenRectangle(it.position(), it.width(), high(it)) } + seen
        for (y in area.top()..area.bottom() - high(now) step 4) {
            for (x in area.left()..area.right() - now.width() step 4) {
                val room = ScreenRectangle(x - 5, y - 5, now.width() + 10, high(now) + 10)
                if (others.none(room::overlaps)) return at(now, x, y)
            }
        }
        error("no room for $name")
    }

    /** Each of [names] is where its own text says, so none had to go out of the way. */
    private fun stands(names: List<String>) {
        // Some have their text only some ticks after a start.
        waitFor(context, { "no room for ${names.filter { part(it) !in Hud.taken }}" }) {
            names.all { part(it) in Hud.taken }
        }
        apart("every part")
        context.on {
            val area = Hud.area(it.window.guiScaledWidth, it.window.guiScaledHeight)
            for (name in names) {
                val rect = Hud.taken[part(name)] ?: error("$name has no room")
                val wanted = part(name).layout.free!!.on(area, rect.width(), rect.height())
                check(rect == wanted) { "$name is at $rect and not $wanted" }
            }
        }
    }

    /** Stops all modules and starts them again with only what stands in the file. */
    private fun fromFile() {
        val file = configDir.resolve("settings.json")
        val text = file.readText()

        fun on() = Modules.all().filter { it.isOn }.map { it.module.id }
        val before = context.on { on() }
        context.on { Modules.runOnly("nothing") }
        // It changes which modules are on, so that tells when the file has been read.
        file.writeText("{}")
        waitFor(context, { "an empty file changes nothing" }) { on() != before }
        file.writeText(text)
        waitFor(context, { "on are ${on()} and not $before" }) { on() == before }
        context.on { Modules.runOnly(null) }
        context.settle()
    }

    /** Where all parts are, by name, without what comes and goes by itself. */
    private fun places() =
        context.on {
            Hud.drawn
                .mapKeys { it.key.name }
                .filterKeys { it in STAYING }
                .toSortedMap()
        }

    private fun place(name: String) =
        checkNotNull(context.on { Hud.drawn[part(name)] }) {
            "$name cannot be seen"
        }

    private fun at(rect: ScreenRectangle, x: Int, y: Int) = ScreenRectangle(x, y, rect.width(), rect.height())

    private fun <T> same(now: T, wanted: T, what: () -> String) =
        check(now == wanted) { "${what()}: $now and not $wanted" }

    /** No part is on another one, outside of the screen or under the strip. */
    private fun apart(name: String) = context.on {
        val limit = Hud.limit(it.window.guiScaledWidth, it.window.guiScaledHeight)
        val all = Hud.taken.map { (part, rect) -> part.name to rect }
        check(all.isNotEmpty()) { "$name: nothing is there" }
        val lines = it.gui.hud.chat.linesPerPage
        val top = it.window.guiScaledHeight - ChatBox.bottom() - lines * 9
        val chat = ScreenRectangle(0, top, ChatBox.right, lines * 9)
        val under = Hud.taken.filter { (part, rect) -> part.layout.free != null && rect.overlaps(chat) }
        check(lines == 0 || under.isEmpty()) { "$name: the chat at $chat lies on ${under.keys.map(HudPart::name)}" }
        all.forEachIndexed { i, (part, rect) ->
            check(limit.encompasses(rect)) { "$name: $part is outside: $rect of $limit" }
            all.drop(i + 1).forEach { (other, at) -> check(!at.overlaps(rect)) { "$name: $part lies on $other" } }
        }
    }

    /** Clicks the text that was drawn last, so not one that lies under the panel. */
    private fun press(words: String, scale: Int) {
        var at: ScreenRectangle? = null
        Texts.seen = { text, state -> if ("$text" == words) at = state.bounds() ?: at }
        context.settle()
        Texts.seen = null
        val (x, y) = checkNotNull(at) { "no button $words" }.let {
            it.left() + it.width() / 2 to it.top() + it.height() / 2
        }
        context.input.setCursorPos((x + 0.5) * scale, (y + 0.5) * scale)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
    }

    /** Chooses it in the list of all parts, as the panel can lie on it. */
    private fun choose(name: String, scale: Int) {
        if (context.on { EditedHud.panel?.second != null }) {
            press(
                "Back",
                scale,
            )
        }
        press(context.on { part(name).title }, scale)
    }

    private fun part(name: String) = Hud.movable.first { it.name == name }

    private fun grip(name: String): Pair<Int, Int> {
        val rect = place(name)
        val panel = context.on { EditedHud.panel?.first }
        return checkNotNull(
            (rect.left() + 1 until rect.right() - 1)
                .flatMap { x -> (rect.top() + 1 until rect.bottom() - 1).map { x to it } }
                .firstOrNull { (x, y) -> panel?.containsPoint(x, y) != true },
        ) { "the panel hides all of $name" }
    }

    /** Takes the part [name] where the panel leaves it free, moves its corner to [toX], [toY] and lets go after [seen]. */
    private fun drag(
        name: String,
        scale: Int,
        toX: Int,
        toY: Int,
        seen: () -> Unit = {},
    ) {
        val rect = place(name)
        val (gripX, gripY) = grip(name)
        val x = (gripX + 0.5) * scale
        val y = (gripY + 0.5) * scale
        context.input.setCursorPos(x, y)
        context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
        for (step in 1..10) {
            context.input.setCursorPos(
                x + step * (toX - rect.left()) * scale / 10.0,
                y + step * (toY - rect.top()) * scale / 10.0,
            )
            context.waitTick()
        }
        seen()
        context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
    }

    private companion object {
        val SIDEBAR = arrayOf(" §7⏣ §bJungle Temple", "§2᠅ §fMithril: §24,012,554", PURSE)
        const val ACTION_BAR = "§c500/500❤     §b-49 Mana (§6Speed Boost§b)     §b100/149✎ Mana"
        const val FULL_BAR = "§61,900/1,700\uE010     §3+79 Mining (125,894,538/0)     §a336\uE008     " +
            "§b312/848\uE003     §4111/130\uE028     §9Pressure: \uE01B40%"
        val STAYING = setOf("scoreboard", "bars", "grid", "strip")
    }
}
