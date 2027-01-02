package dev.omega24.geode.test

import dev.omega24.geode.core.Modules
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.GameHud
import dev.omega24.geode.hud.Hud
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.math.abs

/** The chat is never smaller than that of the game where the window has the room, and its tabs keep their place. */
class ChatSizeTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock
    private val wrong = ArrayList<String>()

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
            repeat(2) { fake.chat("§7Few, number $it") }
            val few = all("few")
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
            for ((name, tabs) in all("many")) {
                if (few[name] != tabs) wrong += "$name: the tabs go from ${few[name]} to $tabs with more lines"
            }
            boxes()
            vanilla()
            check(wrong.isEmpty()) { wrong.joinToString("\n", "The chat is not as it should be:\n") }
            below()
            context.command("timers on")
        }
    }

    /** With the bottom bar and the item grid of ours, and with the hotbar of the game. */
    private fun all(lines: String) = BARS
        .flatMap { (bar, switch) ->
            for (part in listOf("strip", "grid")) context.command("$part $switch")
            SIZES.keys.map { name -> "$name $bar" to looks(name, "$bar-$lines") }
        }.toMap()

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

    /** Where the tabs are, in pixels of the window, after a look at the closed and at the open chat. */
    private fun looks(name: String, lines: String): Pair<Double, Double> {
        window(name)
        repeat(2) { context.settle() }
        context.takeScreenshot("chat-size-$name-$lines-closed")
        val closed = context.on { measured(it, name) }
        return opened {
            context.takeScreenshot("chat-size-$name-$lines-open")
            val open = context.on { measured(it, "$name, open") }
            if (open.width() != closed.width()) wrong += "$name: $closed is not as wide as $open"
            Fits.find(context, "All").also { (_, y) ->
                val scale = context.on { it.window.guiScale }
                if (y / scale > open.top()) wrong += "$name: the tabs at ${y / scale} are not above $open"
            }
        }
    }

    private fun measured(game: Minecraft, name: String): ScreenRectangle {
        val options = game.options
        val (wide, high) = game.window.guiScaledWidth to game.window.guiScaledHeight
        val height = if (ChatBox.isOpen) options.chatHeightFocused() else options.chatHeightUnfocused()
        val usual = ChatComponent.getHeight(height.get())
        val (width, lines) = ChatComponent.getWidth(options.chatWidth().get()) to ChatBox.height(usual)
        val at = ScreenRectangle(0, high - ChatBox.bottom() - lines, ChatBox.right, lines)
        println(
            "chat size | $name | ${wide}x$high | vanilla ${width}x$usual | ours ${at.width() - AROUND}x$lines | $at",
        )
        val isSmaller = at.width() - AROUND < width || lines < usual
        if (isSmaller && wide >= ROOMY) wrong += "$name: $at is smaller than $width x $usual"
        val low = high - at.bottom()
        if (low < BOTTOM ||
            (Hud.hasStrip && wide >= ROOMY && low > BOTTOM)
        ) {
            wrong += "$name: $at is not where the game has it"
        }
        val cross = ScreenRectangle(wide / 2 - 7, high / 2 - 7, 15, 15)
        val own = mapOf(
            "the crosshair" to cross.takeIf { !ChatBox.isOpen },
            "the hearts" to GameHud.hearts(wide, high),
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
        )
        val BARS = mapOf("bar" to "on", "hotbar" to "off")
        const val MANY = 30

        /** From the lowest line of the chat to the end of the screen, as the game has it. */
        const val BOTTOM = 40

        /** In pixels of the window. */
        const val NEAR = 16

        /** The ground on both sides of the letters. */
        const val AROUND = 12

        /** From this width on the window has room for all of it. */
        const val ROOMY = 640
    }
}
