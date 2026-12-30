package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.configDir
import dev.omega24.geode.game.Ability
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.Gain
import dev.omega24.geode.game.Gains
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.Weight
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Texts
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.ui.HudEditor
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.math.abs

/** Parts are put anywhere and back, through a restart and in a small window; the tool shows its fuel and its wait. */
class EditorTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        context.input.resizeWindow(1920, 1056)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(*SIDEBAR)
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows")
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
                ),
            )
            fake.select(1)
            fake.actionBar(ACTION_BAR)
            world.server.runCommand(
                "execute at @p run summon armor_stand ~ ~ ~3 {NoGravity:1b,CustomNameVisible:1b,CustomName:\"Radiant 4s\"}",
            )
            context.waitTicks(10)
            context.shot("tool-wait")
            val left = context.computeOnClient<Int, RuntimeException> {
                Ability.seconds(System.currentTimeMillis(), "Speed Boost")
            }
            check(left > 0) { "no wait for the sword" }

            // Cards that come and go, or that a test before this one left, would stand where the bars go.
            val cards = listOf("alerts", "events", "info", "rates", "sacks").filter(Modules::isRunning)
            context.runOnClient<RuntimeException> { cards.forEach { Modules.set(it, false) } }
            edits(context, fake, 3)
            // The window and the scale of the user, where the panel takes half of the screen.
            context.input.resizeWindow(2576, 1440)
            context.runOnClient<RuntimeException> { it.options.guiScale().set(6) }
            edits(context, fake, 6)
            context.runOnClient<RuntimeException> { cards.forEach { Modules.set(it, true) } }
            context.input.resizeWindow(1920, 1056)
            context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
            // Its alert would come again in the middle of the test and need more room.
            world.server.runCommand("kill @e[type=armor_stand]")
            everyPart(context, fake)
            // Without any module on there is no part, and it opens all the same.
            context.runOnClient<RuntimeException> { Modules.runOnly("nothing") }
            context.setScreen { HudEditor(null) }
            context.waitTicks(3)
            context.setScreen { null }
            context.runOnClient<RuntimeException> { Modules.runOnly(null) }
            Fits.checkScreens()
        }
    }

    private fun edits(context: ClientGameTestContext, fake: FakeSkyBlock, scale: Int) {
        val window =
            context.computeOnClient<Pair<Int, Int>, RuntimeException> {
                it.window.screenWidth to it.window.screenHeight
            }
        context.waitTicks(3)
        // Nothing is moved yet: this picture stays the same with every change of the editor.
        context.shot("hud-$scale")
        val usual = places(context)
        println("PLACES $scale $usual")
        context.setScreen { HudEditor(null) }
        context.waitTicks(3)
        context.shot("editor-$scale")
        context.runOnClient<RuntimeException> {
            check(it.window.guiScale == scale) { "scale ${it.window.guiScale} and not $scale" }
        }

        val area = context.computeOnClient<ScreenRectangle, RuntimeException> {
            Hud.area(it.window.guiScaledWidth, it.window.guiScaledHeight)
        }
        // Two pixels beside the middle, so the lines have to pull it there.
        choose(context, "scoreboard", scale)
        context.shot("editor-$scale-part")
        val board = place(context, "scoreboard")
        val middleX = area.left() + (area.width() - board.width()) / 2
        val middleY = area.top() + (area.height() - board.height()) / 2
        drag(context, "scoreboard", scale, middleX + 2, middleY - 2) { context.shot("editor-$scale-drag") }
        context.shot("editor-$scale-middle")
        same(place(context, "scoreboard"), at(board, middleX, middleY)) { "the scoreboard is not in the middle" }
        same(places(context) - "scoreboard", usual - "scoreboard") { "another part moved too" }

        press(context, "Undo", scale)
        same(places(context), usual) { "Undo did not put it back" }
        // With Alt nothing pulls it.
        context.input.holdAlt()
        drag(context, "scoreboard", scale, middleX + 2, middleY - 2)
        context.input.releaseAlt()
        same(place(context, "scoreboard"), at(board, middleX + 2, middleY - 2)) { "Alt did not stop the lines" }

        // The mouse stays where it is, or the panel would come back.
        context.input.pressKey(InputConstants.KEY_LEFT)
        context.input.pressKey(InputConstants.KEY_LEFT)
        context.input.holdShift()
        context.input.pressKey(InputConstants.KEY_UP)
        context.input.releaseShift()
        context.input.pressKey(InputConstants.KEY_DOWN)
        context.waitTicks(3)
        context.shot("editor-$scale-keys")
        same(place(context, "scoreboard"), at(board, middleX, middleY - 11)) { "the arrow keys" }
        context.input.moveCursor(1.0, 0.0)
        context.waitTicks(2)
        press(context, "Undo", scale)
        same(place(context, "scoreboard"), at(board, middleX + 2, middleY - 2)) { "Undo of the arrow keys" }

        // The bars come out of the strip, and the grid goes to the other side.
        choose(context, "bars", scale)
        val bars = place(context, "bars")
        drag(context, "bars", scale, area.right() - bars.width(), area.top())
        choose(context, "grid", scale)
        val grid = place(context, "grid")
        drag(context, "grid", scale, area.left(), area.bottom() - grid.height())
        apart(context, "moved")
        check(place(context, "bars").let { it.right() == area.right() && it.top() == area.top() }) {
            "the bars are at ${place(context, "bars")}"
        }
        same(place(context, "grid"), at(grid, area.left(), area.bottom() - grid.height())) { "the grid" }

        // On top of another part: it stands beside that.
        val before = places(context)
        choose(context, "scoreboard", scale)
        val taken = place(context, "grid")
        drag(context, "scoreboard", scale, taken.left() + 4, taken.top() + 4) { context.shot("editor-$scale-on-grid") }
        apart(context, "dropped on the grid")
        check(place(context, "scoreboard") != before["scoreboard"]) { "the scoreboard did not move" }
        same(place(context, "grid"), taken) { "the grid went away for the scoreboard" }
        press(context, "Undo", scale)
        same(places(context), before) { "Undo of the drop on the grid" }

        press(context, "Place", scale)
        press(context, "Back to its column", scale)
        same(place(context, "scoreboard"), usual.getValue("scoreboard")) { "back to its column" }
        press(context, "Undo", scale)
        same(places(context), before) { "Undo of back to its column" }
        context.shot("editor-$scale-chosen")
        context.setScreen { null }

        // The game writes the name of the new item above the grid, wherever that is.
        fake.chat("A line of chat that is as wide as the grid, or more")
        fake.select(0)
        fake.select(1)
        context.shot("hud-$scale-moved")
        same(places(context), before) { "closed" }
        apart(context, "closed")
        fromFile(context)
        fake.actionBar(ACTION_BAR)
        same(places(context), before) { "after a restart" }

        val moved = millis(context)

        // A menu of the server has the middle for itself, as without moved parts.
        fake.menu("Chest", mapOf(10 to ItemStack(Items.EMERALD)))
        context.waitTicks(3)
        context.shot("hud-$scale-menu")
        fake.closeMenu()
        context.waitTicks(3)

        context.input.resizeWindow(320 * scale, 240 * scale)
        context.waitTicks(5)
        context.runOnClient<RuntimeException> {
            check(it.window.guiScaledWidth == 320 && it.window.guiScale == scale) {
                "the window is ${it.window.guiScaledWidth} wide"
            }
        }
        context.shot("hud-$scale-small")
        apart(context, "small")
        fake.sidebar(*(SIDEBAR.toList() + List(9) { "Line number $it: §6${it * 1111}" }).toTypedArray())
        context.waitTicks(5)
        context.shot("hud-$scale-small-long")
        apart(context, "small and long")
        fake.sidebar(*SIDEBAR)
        context.input.resizeWindow(window.first, window.second)
        context.waitTicks(5)

        context.setScreen { HudEditor(null) }
        context.waitTicks(3)
        // It was longer for a while, and keeps that room until you move it or the window changes.
        same(places(context), before) { "the large window again" }
        press(context, "Reset all", scale)
        same(places(context), usual) { "Reset all" }
        press(context, "Undo", scale)
        same(places(context), before) { "Undo of Reset all" }
        press(context, "Reset all", scale)
        context.setScreen { null }
        context.waitTicks(3)
        context.shot("hud-$scale-back")
        same(places(context), usual) { "all back" }
        println("COST $scale moved %.3f ms, not moved %.3f ms".format(moved, millis(context)))
    }

    /** All parts of all modules at once, each at a place of its own. */
    private fun everyPart(context: ClientGameTestContext, fake: FakeSkyBlock) {
        val scale = 3

        fun run(line: String) = context.runOnClient<RuntimeException> {
            val answer = Commands.run(line)
            check(!answer.startsWith("§c")) { "$line: $answer" }
        }
        val setup = listOf("gear on", "info on", "music on", "rates shown on", "goals add 80 Flawless Ruby")
        setup.forEach(::run)
        val equipment = listOf(Items.GOLD_NUGGET, Items.LEATHER, Items.STRING, Items.FEATHER)
        fake.menu("(1/3) Loadouts", listOf(10, 19, 28, 37).zip(equipment.map(::ItemStack)).toMap())
        context.waitTicks(5)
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
        )
        fake.level(34, 0.6f)
        fake.boss(Component.literal("§fObjective: §eTalk to Gulliver"))
        fake.give(8, FakeSkyBlock.item(Items.ARROW, "ARROW", "§fArrow", "§7Remaining: 120"))
        context.setScreen { HudEditor(null) }
        // What comes and goes is there again for each part.
        val feed = {
            fake.actionBar(FULL_BAR)
            context.runOnClient<RuntimeException> {
                // Nothing that comes into the inventory counts while a screen is open.
                Gains.changed.send(Gain("§fTest Stone", 1, Gain.Source.INVENTORY))
                // Rates need some time before they say anything.
                if (Session.items.busy < 30_000) {
                    Session.items.add("§fTest Stone", 0.0, System.currentTimeMillis() + 50_000)
                    Session.changed.send(Unit)
                }
                // As many as it ever shows: with one more each time its height would hang on the speed of the PC.
                repeat(6) { Alerts.raise("§eA big one", Weight.BIG) }
                Alerts.raise("§eA small one", Weight.SMALL)
            }
            context.waitTicks(4)
        }
        feed()
        context.shot("parts-all")
        val names = context.computeOnClient<List<String>, RuntimeException> { Hud.movable.map { it.name } }
        val empty = mutableSetOf<String>()
        context.input.holdAlt()
        for (name in names) {
            feed()
            choose(context, name, scale)
            if (!context.computeOnClient<Boolean, RuntimeException> { part(name).visible }) empty += name
            val to = context.computeOnClient<ScreenRectangle, RuntimeException> { free(it, name) }
            drag(context, name, scale, to.left(), to.top())
            val now = context.computeOnClient<ScreenRectangle?, RuntimeException> { Hud.taken[part(name)] }
            // The numbers of this line get more digits while it is dragged.
            val slack = if (name == "info") 8 else 0
            check(now != null && abs(now.left() - to.left()) <= slack && now.top() == to.top()) {
                "$name was dropped at $to and is at $now"
            }
        }
        context.input.releaseAlt()
        everySetting(context)
        println("PARTS ${names.size}: $names, only a frame: $empty")
        // No test has music or a list of favourite items.
        check(empty.all { it == "music" || it == "sacks" }) { "never seen: $empty" }
        feed()
        context.shot("parts-moved")
        stands(context, names)
        val texts =
            context.computeOnClient<List<String>, RuntimeException> { names.map { part(it).layout.place.value } }
        context.setScreen { null }
        fromFile(context)
        context.setScreen { HudEditor(null) }
        feed()
        context.shot("parts-restart")
        same(
            context.computeOnClient<List<String>, RuntimeException> { names.map { part(it).layout.place.value } },
            texts,
        ) { "after a restart" }
        stands(context, names)
        context.input.moveCursor(1.0, 0.0)
        press(context, "Reset all", scale)
        check(context.computeOnClient<Boolean, RuntimeException> { Hud.movable.all { it.layout.free == null } }) {
            "Reset all left a part"
        }
        buttons(context, scale, feed)
        runsOut(context, scale)
        context.setScreen { null }
        fake.noBoss()
        context.runOnClient<RuntimeException> { Session.clear() }
        listOf("gear off", "info off", "music off", "rates shown reset", "goals remove Flawless Ruby").forEach(::run)
    }

    /** What the editor shows of a part stands on a page of the settings too, under the same name. */
    private fun everySetting(context: ClientGameTestContext) {
        val missing = context.computeOnClient<List<String>, RuntimeException> {
            Hud.movable.flatMap { part ->
                val info = Modules.all().first { it.module.id == Hud.owner(part) }
                val layout = part.layout
                // You drag it to its place, and Up and Down change two parts at once.
                val shown = layout.all - layout.place - layout.row
                val isNamed = part.title == info.module.title || info.settings.any { part.title in it.group }
                shown.filter { it !in info.settings }.map { "${part.title}: ${it.title}" } +
                    listOfNotNull("${part.title} is ${info.module.title} there".takeUnless { isNamed })
            }
        }
        check(missing.isEmpty()) { missing.joinToString("\n", "Only the editor has these:\n") }
        val before = context.computeOnClient<Screen?, RuntimeException> { it.gui.screen() }
        for ((module, words) in listOf("grid" to "Drill fuel", "gear" to "HUD: Armor", "bars" to "Bar style")) {
            context.runOnClient<RuntimeException> {
                SettingsScreen.page = Page.HUD
                SettingsScreen.module = module
            }
            context.setScreen(::SettingsScreen)
            context.waitTicks(2)
            Fits.find(context, words)
            context.shot("parts-settings-$module")
        }
        context.setScreen { before }
        context.waitTicks(2)
    }

    /** An alert is gone after some seconds, and you may still drag it then. Its frame stays where you drop it. */
    private fun runsOut(context: ClientGameTestContext, scale: Int) {
        context.runOnClient<RuntimeException> {
            Commands.run("alerts seconds 2")
            Alerts.raise("§eA", Weight.BIG)
        }
        context.waitTicks(3)
        choose(context, "alerts", scale)
        val to = context.computeOnClient<ScreenRectangle, RuntimeException> { free(it, "alerts") }
        context.input.holdAlt()
        drag(context, "alerts", scale, to.left(), to.top()) {
            Thread.sleep(2100)
            context.waitTicks(3)
        }
        context.input.releaseAlt()
        val now = context.computeOnClient<ScreenRectangle?, RuntimeException> { Hud.taken[part("alerts")] }
        check(now == to) { "the alert ran out, was dropped at $to and is at $now" }
        context.runOnClient<RuntimeException> { Commands.run("alerts seconds reset") }
    }

    /** Up and Down in a column, Snap, and Reset of one part. */
    private fun buttons(context: ClientGameTestContext, scale: Int, feed: () -> Unit) {
        fun row() = context.computeOnClient<List<String>, RuntimeException> {
            Hud.drawn.entries
                .filter { it.key.zone == Zone.NOTES }
                .sortedBy { it.value.top() }
                .map { it.key.name }
        }
        feed()
        choose(context, "rates", scale)
        press(context, "Place", scale)
        val before = row()
        val at = before.indexOf("rates")
        check(at > 0) { "nothing is above the rates: $before" }
        press(context, "Up", scale)
        val up = before.toMutableList().apply { add(at - 1, removeAt(at)) }
        same(row().filter { it in up }, up.filter { it in row() }) { "Up" }
        press(context, "Down", scale)
        same(row().filter { it in before }, before.filter { it in row() }) { "Down" }

        val usual = place(context, "scoreboard")
        val middle = context.computeOnClient<Int, RuntimeException> {
            val area = Hud.area(it.window.guiScaledWidth, it.window.guiScaledHeight)
            area.left() + (area.width() - usual.width()) / 2
        }
        press(context, "Back", scale)
        press(context, "Snap: on", scale)
        choose(context, "scoreboard", scale)
        drag(context, "scoreboard", scale, middle + 2, 120)
        same(place(context, "scoreboard").left(), middle + 2) { "Snap is off" }
        press(context, "Back", scale)
        press(context, "Snap: off", scale)
        choose(context, "scoreboard", scale)
        drag(context, "scoreboard", scale, middle + 1, 120)
        same(place(context, "scoreboard").left(), middle) { "Snap is on" }
        val order = context.computeOnClient<Int, RuntimeException> { part("rates").layout.row.value }
        press(context, "Reset", scale)
        same(place(context, "scoreboard"), usual) { "Reset of one part" }
        same(context.computeOnClient<Int, RuntimeException> { part("rates").layout.row.value }, order) {
            "Reset of one part changed another one"
        }
        press(context, "Back", scale)
        press(context, "Reset all", scale)
    }

    /** The first room for [name] that is not where it is now, away from all others. */
    private fun free(game: Minecraft, name: String): ScreenRectangle {
        val area = Hud.area(game.window.guiScaledWidth, game.window.guiScaledHeight)
        val now = Hud.drawn.getValue(part(name))
        val others = Hud.taken.values + now
        for (y in area.top()..area.bottom() - now.height() step 4) {
            for (x in area.left()..area.right() - now.width() step 4) {
                val wide = ScreenRectangle(x - 5, y - 5, now.width() + 10, now.height() + 10)
                if (others.none(wide::overlaps)) return at(now, x, y)
            }
        }
        error("no room for $name")
    }

    /** Each of [names] is where its own text says, so none had to go out of the way. */
    private fun stands(context: ClientGameTestContext, names: List<String>) {
        apart(context, "every part")
        context.runOnClient<RuntimeException> {
            val area = Hud.area(it.window.guiScaledWidth, it.window.guiScaledHeight)
            for (name in names) {
                val rect = Hud.taken[part(name)] ?: error("$name has no room")
                val wanted = part(name).layout.free!!.on(area, rect.width(), rect.height())
                check(rect == wanted) { "$name is at $rect and not $wanted" }
            }
        }
    }

    /** What Geode takes of a usual frame. */
    private fun millis(context: ClientGameTestContext): Double {
        context.runOnClient<RuntimeException> { Perf.restart() }
        context.waitTicks(60)
        return context.computeOnClient<Double, RuntimeException> { Perf.geode.millis(0.5) }
    }

    /** Stops all modules and starts them again with only what stands in the file. */
    private fun fromFile(context: ClientGameTestContext) {
        val file = configDir.resolve("settings.json")
        val text = file.readText()
        context.runOnClient<RuntimeException> { Modules.runOnly("nothing") }
        // The watcher goes by the clock, not by ticks.
        for (now in listOf("{}", text)) {
            file.writeText(now)
            Thread.sleep(1000)
            context.waitTicks(3)
        }
        context.runOnClient<RuntimeException> { Modules.runOnly(null) }
        context.waitTicks(10)
    }

    /** Where all parts are, by name, without what comes and goes by itself. */
    private fun places(context: ClientGameTestContext) =
        context.computeOnClient<Map<String, ScreenRectangle>, RuntimeException> {
            Hud.drawn
                .mapKeys { it.key.name }
                .filterKeys { it in STAYING }
                .toSortedMap()
        }

    private fun place(context: ClientGameTestContext, name: String) =
        checkNotNull(context.computeOnClient<ScreenRectangle?, RuntimeException> { Hud.drawn[part(name)] }) {
            "$name cannot be seen"
        }

    private fun at(rect: ScreenRectangle, x: Int, y: Int) = ScreenRectangle(x, y, rect.width(), rect.height())

    private fun <T> same(now: T, wanted: T, what: () -> String) =
        check(now == wanted) { "${what()}: $now and not $wanted" }

    /** No part is on another one, outside of the screen or under the strip. */
    private fun apart(context: ClientGameTestContext, name: String) = context.runOnClient<RuntimeException> {
        val limit = Hud.limit(it.window.guiScaledWidth, it.window.guiScaledHeight)
        val all = Hud.taken.map { (part, rect) -> part.name to rect }
        check(all.isNotEmpty()) { "$name: nothing is there" }
        val lines = it.gui.hud.chat.linesPerPage
        val top = it.window.guiScaledHeight - ChatBox.bottom() - lines * 9
        val chat = ScreenRectangle(0, top, ChatBox.right, lines * 9)
        println("APART $name $all, $lines lines of chat at $chat")
        val under = Hud.taken.filter { (part, rect) -> part.layout.free != null && rect.overlaps(chat) }
        check(lines == 0 || under.isEmpty()) { "$name: the chat at $chat lies on ${under.keys.map(HudPart::name)}" }
        all.forEachIndexed { i, (part, rect) ->
            check(limit.encompasses(rect)) { "$name: $part is outside: $rect of $limit" }
            all.drop(i + 1).forEach { (other, at) -> check(!at.overlaps(rect)) { "$name: $part lies on $other" } }
        }
    }

    /** Clicks the text that was drawn last, so not one that lies under the panel. */
    private fun press(context: ClientGameTestContext, words: String, scale: Int) {
        var at: ScreenRectangle? = null
        Texts.seen = { text, state -> if ("$text" == words) at = state.bounds() ?: at }
        context.waitTicks(2)
        Texts.seen = null
        val (x, y) = checkNotNull(at) { "no button $words" }.let {
            it.left() + it.width() / 2 to it.top() + it.height() / 2
        }
        context.input.setCursorPos((x + 0.5) * scale, (y + 0.5) * scale)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)
    }

    /** Chooses it in the list of all parts, as the panel can lie on it. */
    private fun choose(context: ClientGameTestContext, name: String, scale: Int) {
        if (context.computeOnClient<Boolean, RuntimeException> { Hud.panel?.second != null }) {
            press(
                context,
                "Back",
                scale,
            )
        }
        press(context, context.computeOnClient<String, RuntimeException> { part(name).title }, scale)
    }

    private fun part(name: String) = Hud.movable.first { it.name == name }

    /** Takes the part [name] where the panel leaves it free, moves its corner to [toX], [toY] and lets go after [seen]. */
    private fun drag(
        context: ClientGameTestContext,
        name: String,
        scale: Int,
        toX: Int,
        toY: Int,
        seen: () -> Unit = {},
    ) {
        val rect = place(context, name)
        val panel = context.computeOnClient<ScreenRectangle?, RuntimeException> { Hud.panel?.first }
        val (gripX, gripY) = checkNotNull(
            (rect.left() + 1 until rect.right() - 1)
                .flatMap { x -> (rect.top() + 1 until rect.bottom() - 1).map { x to it } }
                .firstOrNull { (x, y) -> panel?.containsPoint(x, y) != true },
        ) { "the panel hides all of $name" }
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
        context.waitTicks(5)
    }

    private companion object {
        val SIDEBAR = arrayOf(" §7⏣ §bJungle Temple", "§2᠅ §fMithril: §24,012,554", PURSE)
        const val ACTION_BAR = "§c500/500❤     §b-49 Mana (§6Speed Boost§b)     §b100/149✎ Mana"
        const val FULL_BAR = "§61,900/1,700\uE010     §3+79 Mining (125,894,538/0)     §a336\uE008     " +
            "§b312/848\uE003     §4111/130\uE028     §9Pressure: \uE01B40%"
        val STAYING = setOf("scoreboard", "bars", "grid", "strip")
    }
}
