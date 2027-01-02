package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Modules
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.GameHud
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.OpenTabs
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.math.abs

/**
 * The chat is never smaller than that of the game where the window has the room and there are messages for it. Its tabs
 * stand right above the topmost one on each tab, but not while you are on them.
 */
class ChatSizeTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock
    private val wrong = ArrayList<String>()
    private var isFew = false

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            context.command("timers off")
            context.window(2576, 1415, 4)
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE, BITS)
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows")
            fake.actionBar("§61,900/1,700\uE010     §a336\uE008     §b312/848\uE003")
            waitFor(context, { "not on SkyBlock" }) { context.on { ChatBox.isOurs } }
            context.on {
                it.gui.hud.chat
                    .clearMessages(true)
            }
            repeat(FEW) { fake.chat("§7Few, number $it") }
            isFew = true
            all("few")
            fewInBoxes()
            isFew = false
            fake.wait = 0
            repeat(MANY) {
                fake
                    .chat(
                        "§8[§b201§8] §b[MVP§c+§b] Stranger§f: number $it of a talk with more words than one line has room for",
                    )
            }
            fake.wait = 3
            waitFor(context, { "the lines do not come" }) {
                context.on { "number ${MANY - 1} of" in "${ChatBox.line(0)}" }
            }
            all("many")
            clicks()
            hearts()
            counts()
            boxes()
            level(world)
            hint()
            vanilla()
            check(wrong.isEmpty()) { wrong.joinToString("\n", "The chat is not as it should be:\n") }
            below()
            context.command("timers on")
        }
    }

    /** With the bottom bar and the item grid of ours, and with the hotbar of the game. */
    private fun all(lines: String) {
        for ((bar, switch) in BARS) {
            for (part in listOf("strip", "grid")) context.command("$part $switch")
            for (name in SIZES.keys) looks(name, "$bar-$lines")
        }
    }

    /** From the words [above] to the topmost of the few messages there is nothing. */
    private fun isRightAbove(where: String, above: String) {
        val (scale, topmost) = context.on { it.window.guiScale to ChatBox.boxes().first().first }
        val gap = topmost - Fits.find(context, above).second / scale
        if (gap > NEXT) wrong += "$where: $gap from $above to the topmost message"
    }

    /** Right above the hearts of the game and no higher than there, and the line above the hotbar goes out of its way. */
    private fun hearts() {
        for (part in listOf("strip", "grid", "bars")) context.command("$part off")
        for (name in listOf("user", "large")) {
            window(name)
            fake.chat("§7Now with hearts, in $name")
            fake.actionBar("§61,900/1,700\uE010     §a336\uE008     §b312/848\uE003")
            context.settle()
            onHearts("$name, closed")
            opened { onHearts("$name, open") }
        }
        context.command("bars on")
        fake.actionBar("§61,900/1,700\uE010     §a336\uE008     §b312/848\uE003")
    }

    private fun onHearts(where: String) {
        context.takeScreenshot("chat-size-hearts-${where.replace(", ", "-")}")
        val (low, hasHearts) = context.on { ChatBox.bottom() to GameHud.hasHearts }
        if (!hasHearts || low != OF_GAME) wrong += "$where: the chat ends at $low, hearts: $hasHearts"
        val at = context.on {
            Hud.drawn.entries
                .firstOrNull { it.key.name == "actionbar" }
                ?.value
        }
        val lines = context.on {
            val high = ChatBox.height(ChatComponent.getHeight(1.0))
            ScreenRectangle(0, it.window.guiScaledHeight - low - high, ChatBox.right, high)
        }
        if (at?.overlaps(lines) == true) wrong += "$where: $lines lies on the action bar at $at"
        val hearts =
            context.on { it.window.run { ScreenRectangle(guiScaledWidth / 2 - 91, guiScaledHeight - 39, 182, 39) } }
        if (at?.overlaps(hearts) == true) wrong += "$where: the action bar at $at lies on the hearts"
    }

    /** You click through the tabs, and none goes away below the mouse; they come down when you leave them or write. */
    private fun clicks() {
        for (name in listOf("user", "640")) {
            window(name)
            repeat(FEW) { fake.chat("§9Party §8> §b[MVP§c+§b] Stranger§f: word $it in $name") }
            opened {
                context.on { OpenTabs.heard.unseen.clear() }
                context.settle()
                val high = Fits.find(context, "All")
                for (tab in listOf("Players", "Party", "Party", "All", "Party")) {
                    Fits.press(context, tab, InputConstants.MOUSE_BUTTON_LEFT)
                    val now = Fits.find(context, "All")
                    if (now != high) wrong += "$name: the tabs go from $high to $now below the mouse, on $tab"
                }
                context.takeScreenshot("chat-size-$name-tab-held")
                context.input.setCursorPos(0.0, 0.0)
                context.settle()
                context.takeScreenshot("chat-size-$name-tab-left")
                isRightAbove("$name, the party", "All")
                Fits.press(context, "All", InputConstants.MOUSE_BUTTON_LEFT)
                context.input.setCursorPos(0.0, 0.0)
                context.settle()
                if (Fits.find(context, "All") != high) wrong += "$name: the tabs are not back at $high"
                Fits.press(context, "Party", InputConstants.MOUSE_BUTTON_LEFT)
                context.input.typeChars("on my way")
                context.settle()
                isRightAbove("$name, while you write", "All")
                context.on { game -> input(game).value = "" }
            }
        }
    }

    private fun fewInBoxes() {
        window("user")
        context.command("chat split boxes")
        opened {
            context.takeScreenshot("chat-size-user-boxes-few")
            isRightAbove("boxes", "Server and mods")
        }
        context.command("chat split reset")
    }

    /** All tabs stay in the row when new messages are counted on them. */
    private fun counts() {
        window("user")
        for (channel in listOf("§9Party", "§2Guild", "§bCo-op")) {
            repeat(12) { fake.chat("$channel §8> §b[MVP§c+§b] Stranger§f: number $it") }
        }
        waitFor(context, { "no counts" }) { context.on { OpenTabs.heard.unseen.size == 3 } }
        opened {
            context.takeScreenshot("chat-size-user-counts")
            val (_, first) = Fits.find(context, "All")
            val (_, last) = Fits.find(context, "Search")
            if (first != last) wrong += "counts: the tabs are at $first and $last"
        }
    }

    /** The level number stands beside the chat, which is right on the status bar. */
    private fun level(world: TestSingleplayerContext) {
        window("user")
        for (part in listOf("strip", "grid")) context.command("$part on")
        world.server.runCommand("xp set @p $LEVEL levels")

        fun isShown() = context.on { Hud.drawn.keys.any { it.name == "experience" } }
        waitFor(context, { "no level" }) { isShown() }
        opened {
            context.takeScreenshot("chat-size-user-level")
            beside("open")
        }
        beside("closed")
        world.server.runCommand("xp set @p 0 levels")
    }

    private fun beside(how: String) = context.on {
        val level = Hud.drawn.entries
            .firstOrNull { (part, _) -> part.name == "experience" }
            ?.value
        val low = ChatBox.bottom()
        if (low != Hud.STRIP_HEIGHT || level == null || level.left() < ChatBox.right) {
            wrong += "$how: the chat ends at $low and ${ChatBox.right}, the level is at $level"
        }
    }

    /** What the game says about a command stands between the messages and the line that you write. */
    private fun hint() {
        window("user")
        for (split in listOf("top", "bottom")) {
            context.command("chat split $split")
            opened {
                val before = context.on { ChatBox.bottom() }
                context.input.typeChars("/geode soul ")
                context.settle()
                context.takeScreenshot("chat-size-user-hint-$split")
                isBelowMessages("[<thing>]")
                context.on { game -> input(game).value = "/geode ch" }
                context.settle()
                context.takeScreenshot("chat-size-user-commands-$split")
                isBelowMessages("chat")
                context.on { game -> input(game).value = "" }
                context.settle()
                val after = context.on { ChatBox.bottom() }
                if (after != before) wrong += "without a hint the chat ends at $after and not at $before"
            }
        }
        context.command("chat split reset")
        for (part in listOf("strip", "grid")) context.command("$part off")
    }

    private fun isBelowMessages(words: String) {
        val low = context.on { it.window.guiScaledHeight - ChatBox.bottom() }
        val top = checkNotNull(Fits.top(context, words)) { "no $words: ${Fits.frame(context)}" }
        if (top < low) wrong += "$words starts at $top, and the messages end at $low"
    }

    private fun input(game: Minecraft) = checkNotNull(game.gui.screen()).children().firstNotNullOf { it as? EditBox }

    /** The names of both boxes start where the tabs do. */
    private fun boxes() {
        window("user")
        val (_, tabs) = opened { Fits.find(context, "All") }
        context.command("chat split boxes")
        val (_, name) = opened {
            context.takeScreenshot("chat-size-user-boxes")
            Fits.find(context, "Server and mods")
        }
        if (abs(name - tabs) > NEAR) wrong += "the boxes start at $name and the tabs at $tabs"
        context.command("chat split reset")
    }

    /** As a choice the tabs stand between the lines and what you write, and the chat is as large. */
    private fun below() {
        window("user")
        context.command("chat split bottom")
        opened {
            context.takeScreenshot("chat-size-user-tabs-below")
            val lines = context.on { measured(it, "tabs below") }
            val (_, y) = Fits.find(context, "All")
            val scale = context.on { it.window.guiScale }
            check(y / scale > lines.bottom()) { "the tabs at ${y / scale} are not below $lines" }
        }
        context.command("chat split reset")
        check(wrong.isEmpty()) { "$wrong" }
    }

    private fun <T> opened(look: () -> T): T {
        context.input.pressKey { it.keyChat }
        repeat(2) { context.settle() }
        return look().also {
            context.setScreen { null }
            context.settle()
        }
    }

    /** At the closed and at the open chat. */
    private fun looks(name: String, lines: String) {
        window(name)
        repeat(2) { context.settle() }
        context.takeScreenshot("chat-size-$name-$lines-closed")
        val closed = context.on { measured(it, name) }
        opened {
            context.takeScreenshot("chat-size-$name-$lines-open")
            val open = context.on { measured(it, "$name, open") }
            if (open.width() != closed.width()) wrong += "$name: $closed is not as wide as $open"
            if (open.bottom() != closed.bottom()) wrong += "$name: the messages go from $closed to $open"
            val tabs = Fits.find(context, "All")
            val scale = context.on { it.window.guiScale }
            if (tabs.second / scale > open.top()) wrong += "$name: the tabs at $tabs are not above $open"
            if (isFew) isRightAbove("$name, $lines", "Search")
            val last = Fits.find(context, "Search")
            if (last.second != tabs.second) wrong += "$name: the tabs take more than one row"
            val end = context.on { (ChatBox.right - last.first / it.window.guiScale).toInt() }
            if (end > AT_END) wrong += "$name: the search stands $end before the end of the chat"
        }
    }

    private fun measured(game: Minecraft, name: String): ScreenRectangle {
        val options = game.options
        val (wide, high) = game.window.guiScaledWidth to game.window.guiScaledHeight
        val height = if (ChatBox.isOpen) options.chatHeightFocused() else options.chatHeightUnfocused()
        val most = ChatComponent.getHeight(height.get())
        val usual = if (isFew && ChatBox.isOpen) FEW * LINE else most
        val (width, lines) = ChatComponent.getWidth(options.chatWidth().get()) to ChatBox.height(usual)
        val at = ScreenRectangle(0, high - ChatBox.bottom() - lines, ChatBox.right, lines)
        println(
            "chat size | $name | ${wide}x$high | vanilla ${width}x$usual | ours ${at.width() - AROUND}x$lines | $at",
        )
        val isSmaller = at.width() - AROUND < width || lines < usual
        if (isSmaller && wide >= ROOMY) wrong += "$name: $at is smaller than $width x $usual"
        val low = high - at.bottom()
        if (Hud.hasStrip && wide >= ROOMY && low != Hud.STRIP_HEIGHT) wrong += "$name: $at is not right on the bar"
        val cross = ScreenRectangle(wide / 2 - 7, high / 2 - 7, 15, 15)
        val own = mapOf(
            "the crosshair" to cross.takeIf { !ChatBox.isOpen },
            "the hearts" to ScreenRectangle(wide / 2 - 91, high - 39, 81, 9).takeIf { GameHud.hasHearts },
            "the hotbar" to ScreenRectangle(wide / 2 - 91, high - 22, 182, 22).takeIf { Hud.hasHotbar },
        )
        val parts = Hud.drawn.filterValues { it.height() > 0 }.mapKeys { it.key.name } + own
        wrong += parts.filterValues { it?.overlaps(at) == true }.map { "$name: $at lies on ${it.key} at ${it.value}" }
        return at
    }

    private fun window(name: String) =
        SIZES.getValue(name).let { (width, height, scale) -> context.window(width, height, scale) }

    /** For a look at both, side by side. */
    private fun vanilla() {
        context.on { Modules.runOnly("nothing") }
        for (name in SIZES.keys) {
            window(name)
            fake.chat("§7Again, in $name")
            context.takeScreenshot("chat-size-$name-vanilla-closed")
            context.input.pressKey { it.keyChat }
            context.settle()
            context.takeScreenshot("chat-size-$name-vanilla-open")
            context.setScreen { null }
        }
        context.on { Modules.runOnly(null) }
    }

    private companion object {
        val SIZES = mapOf(
            "user" to Triple(2576, 1415, 4),
            "640" to Triple(1920, 1053, 3),
            "480" to Triple(1440, 792, 3),
            "320" to Triple(960, 720, 3),
            "large" to Triple(2576, 1446, 6),
        )
        val BARS = mapOf("bar" to "on", "hotbar" to "off")
        const val MANY = 30
        const val FEW = 2
        const val LINE = 9

        /** From the middle of the words of a tab or of a box to the message below it. */
        const val NEXT = 10

        /** From the middle of the word at the right end of the row to the end of the chat. */
        const val AT_END = 32

        const val LEVEL = 42

        /** From the bottom of the screen to the lowest line in the game. */
        const val OF_GAME = 40

        /** In pixels of the window. */
        const val NEAR = 16

        /** The ground on both sides of the letters. */
        const val AROUND = 12

        /** From this width on the window has room for all of it. */
        const val ROOMY = 640
    }
}
