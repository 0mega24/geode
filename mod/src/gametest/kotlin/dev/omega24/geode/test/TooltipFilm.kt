package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Texts
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.SettingsScreen
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry
import me.shedaniel.rei.api.common.plugins.PluginManager
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import kotlin.io.path.Path
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

/**
 * What a person does, for `scripts/obs-film`: `-Ponly=TooltipFilm -Pfilm=inventory` looks at many items, and
 * `-Pfilm=settings` changes how one looks, both with `-Plooks=<zip>` for the pictures of the server. The mouse goes by the clock, so it is as fast as it would be.
 */
class TooltipFilm : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock
    private lateinit var items: Map<String, RealItem>
    private var chest = mutableMapOf<Int, String>()

    @Volatile private var x = 1900.0

    @Volatile private var y = 1300.0

    @Volatile private var move: () -> Unit = {}

    /** The keys that are down, which a film does not show otherwise. */
    @Volatile private var keys = ""

    /** What the last picture wrote, and where. */
    @Volatile private var texts = emptyList<Pair<String, ScreenRectangle>>()
    private var next = mutableListOf<Pair<String, ScreenRectangle>>()

    override fun runTest(context: ClientGameTestContext) {
        val film = System.getProperty("geode.film")
        if (System.getProperty("geode.only") != "TooltipFilm" || film == null) return
        this.context = context
        writeItemData()
        System.getProperty("geode.looks")?.let { load(context, Path(it)) }
        context.runOnClient<RuntimeException> { game ->
            listOf("recipes off", "recipes on").forEach(Commands::run)
            listOf("menu", "storage").forEach { Modules.set(it, false) }
            game.options.guiScale().set(6)
            game.options.framerateLimit().set(260)
            game.options.enableVsync().set(false)
        }
        Texts.seen = { text, state -> state.bounds()?.let { next += "$text" to it } }
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            ScreenEvents.afterExtract(screen).register { _, graphics, _, _, _ ->
                val game = Minecraft.getInstance()
                mouse(game)
                graphics.nextStratum()
                Canvas(graphics, game.font, game.window.guiScale, 0f).pointer()
                texts = next
                next = mutableListOf()
            }
        }
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            waitFor(context) { SkyItems.catalog != null }
            fake.sidebar(" §7⏣ §bVillage", PURSE)
            context.waitTicks(5)
            items = context.computeOnClient<Map<String, RealItem>, RuntimeException> { realItems(hasLooks = true) }
            waitFor(context) { !PluginManager.areAnyReloading() && EntryRegistry.getInstance().size() > 1000 }
            skins(context, items.values.map { it.stack })
            fill()
            println("FILM start ${System.currentTimeMillis()}")
            if (film == "settings") settings() else inventory()
            val fps = context.computeOnClient<Int, RuntimeException> { it.fps }
            println("FILM end ${System.currentTimeMillis()}, $fps pictures a second")
        }
        Texts.seen = null
    }

    /** Also what is not in the chest, before the film, because the game tells of each new thing. */
    private fun fill() {
        chest = CHEST.toMutableMap()
        val others =
            items
                .filter { (key, item) -> item.kind != "Buttons" && key !in CHEST.values && "hard" !in key }
                .keys
                .toMutableList()
        for (slot in 0 until 54) if (slot !in chest && slot != 47 && slot != 51) chest[slot] = others.removeFirst()
        for ((slot, key) in others.take(36).withIndex()) fake.give((slot + 9) % 36, items.getValue(key).stack)
        repeat(60) {
            context.runOnClient<RuntimeException> { game ->
                game.gui.toastManager().clear()
                game.gui.hud.chat
                    .clearMessages(true)
            }
            rest(0.1)
        }
    }

    private fun inventory() {
        fake.menu("Large Chest", chest.mapValues { items.getValue(it.value).stack }, 6)
        rest(1.0)
        to("drill", 3.5)
        with("Alt") {
            rest(2.0)
            wheel(-14)
            rest(1.5)
        }
        with("Shift") { rest(2.5) }
        with("Alt + Shift") {
            rest(1.0)
            wheel(-26)
            rest(2.0)
        }
        to("gauntlet", 3.0)
        to("axe", 2.5)
        with("Shift") { rest(2.5) }
        with("Alt") { rest(2.5) }
        to("divan", 3.0)
        to("hyperion", 3.0)
        with("Alt") { rest(2.5) }
        to("pet", 3.0)
        to("rod", 2.5)
        to("dye", 3.5)
        to("rune", 2.5)
        to("booster", 3.0)
        to("annihilator", 3.0)
        to("book-flowstate", 2.5)
        to("button-craft", 2.5)
        to("button-heart", 3.5)
        to("button", 2.5)
        glide(1900.0, 1300.0)
        rest(0.7)
    }

    private fun settings() {
        fun look(seconds: Double) {
            // Not across the list of REI, which says something at each step.
            x = 890.0
            y = 150.0
            fake.menu("Chest", mapOf(11 to items.getValue("hyperion").stack, 13 to items.getValue("drill").stack), 3)
            rest(0.3)
            glide(13)
            rest(seconds)
            context.setScreen { null }
        }

        fun open() {
            rest(0.3)
            context.setScreen(::SettingsScreen)
            rest(0.7)
        }

        fun type(text: String) {
            for (letter in text) {
                context.input.typeChars("$letter")
                rest(0.14)
            }
            rest(0.8)
        }
        look(3.0)
        open()
        press(text("Item tooltips")!!)
        rest(0.5)
        press(text("Stats")!!)
        rest(0.8)
        glide(OPTIONS, 700.0)
        repeat(100) {
            if (row("Stats without Alt", "columns") == null) {
                context.input.scroll(-1.0)
                rest(0.08)
            }
        }
        rest(0.5)
        press(row("Stats without Alt", "columns")!!)
        rest(0.5)
        press(texts.last { it.first == "list" }.second)
        rest(0.8)
        look(4.0)
        open()
        type("enchants")
        press(row("Enchants", "never")!!)
        rest(1.0)
        look(3.5)
        open()
        press(text("Item tooltips")!!)
        rest(0.5)
        press(text("Short, or in full with Alt and Shift")!!)
        rest(0.8)
        val top = text("Order without Alt")!!.top()
        glide(texts.first { (text, at) -> text == "Abilities" && at.top() > top }.second)
        rest(0.4)
        context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
        rest(0.3)
        // The rows stand below the name of the list.
        glide(x + 10, (top + 20) * scale(), 1.8)
        rest(0.5)
        context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
        rest(1.0)
        look(3.5)
        open()
        press(text("Changed")!!)
        rest(1.5)
        press(row("Order without Alt", "Reset")!!)
        rest(1.0)
        press(row("Stats without Alt", "list")!!)
        rest(0.5)
        press(texts.last { it.first == "columns" }.second)
        rest(1.0)
        press(row("Enchants", "always")!!)
        rest(1.5)
        press(text("Done")!!)
        look(3.5)
    }

    private fun scale() = context.computeOnClient<Int, RuntimeException> { it.window.guiScale }.toDouble()

    private fun text(text: String) = texts.firstOrNull { it.first == text }?.second

    /** The button that says [choice] beside [title], or right below it. */
    private fun row(title: String, choice: String) = texts
        .filter { it.first == title }
        .flatMap { (_, at) ->
            texts
                .filter { it.first == choice && it.second.left() > at.left() && it.second.top() - at.top() in -3..20 }
                .map { it.second.top() - at.top() to it.second }
        }.minByOrNull { it.first }
        ?.second
        ?.takeIf { it.top() in 40..205 }

    private fun press(at: ScreenRectangle, wait: Double = 0.35) {
        glide(at)
        rest(wait)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
    }

    private fun wheel(notches: Int) = repeat(abs(notches)) {
        context.input.scroll(if (notches < 0) -1.0 else 1.0)
        rest(0.12)
    }

    private fun with(keys: String, act: () -> Unit) {
        this.keys = keys
        if ("Alt" in keys) context.input.holdAlt()
        if ("Shift" in keys) context.input.holdShift()
        act()
        if ("Shift" in keys) context.input.releaseShift()
        if ("Alt" in keys) context.input.releaseAlt()
        this.keys = ""
        rest(0.4)
    }

    private fun to(key: String, seconds: Double) {
        glide(CHEST.entries.first { it.value == key }.key)
        rest(seconds)
    }

    private fun glide(slot: Int) {
        val (x, y) = context.computeOnClient<Pair<Double, Double>, RuntimeException> { game ->
            val screen = game.gui.screen() as AbstractContainerScreen<*>
            val at = screen.menu.slots[slot]
            val scale = game.window.guiScale
            (field(screen, "leftPos") + at.x + 9.0) * scale to (field(screen, "topPos") + at.y + 9.0) * scale
        }
        glide(x, y)
    }

    private fun glide(at: ScreenRectangle) =
        glide((at.left() + at.right()) / 2 * scale(), (at.top() + at.bottom()) / 2 * scale())

    /** As a hand does: slow at both ends, and not quite straight. */
    private fun glide(toX: Double, toY: Double, seconds: Double? = null) {
        val (fromX, fromY) = x to y
        val far = hypot(toX - fromX, toY - fromY)
        during(seconds ?: (0.35 + far / 2200)) { part ->
            val at = part * part * (3 - 2 * part)
            val aside = sin(Math.PI * at) * 0.04
            x = fromX + (toX - fromX) * at - (toY - fromY) * aside
            y = fromY + (toY - fromY) * at + (toX - fromX) * aside
        }
    }

    private fun rest(seconds: Double) = during(seconds) {}

    /** The game draws many pictures between two ticks, and the mouse moves in each of them. */
    private fun during(seconds: Double, act: (Double) -> Unit) {
        val start = System.nanoTime()
        val end = start + (seconds * 1e9).toLong()
        move = { act(((System.nanoTime() - start) / 1e9 / seconds).coerceAtMost(1.0)) }
        do {
            context.waitTick()
        } while (System.nanoTime() < end)
        move = {}
        act(1.0)
        context.input.setCursorPos(x, y)
    }

    /** As [setCursorPos][net.fabricmc.fabric.api.client.gametest.v1.TestInput], which only a tick can do. */
    private fun mouse(game: Minecraft) {
        move()
        for ((name, at) in listOf("xpos" to x, "ypos" to y)) {
            game.mouseHandler.javaClass
                .getDeclaredField(name)
                .apply { isAccessible = true }
                .setDouble(game.mouseHandler, at)
        }
    }

    /** A hidden game has no mouse in its picture. */
    private fun Canvas.pointer() {
        at((x / guiScale).toFloat(), (y / guiScale).toFloat(), 4f / guiScale) {
            for ((down, row) in POINTER.withIndex()) {
                for ((right, dot) in row.withIndex()) {
                    if (dot != ' ') fill(right, down, 1, 1, if (dot == '#') BLACK else WHITE)
                }
            }
        }
        if (keys.isEmpty()) return
        at(6f, graphics.guiHeight() - 38f, 1.5f) {
            fill(0, 0, font.width(keys) + 8, 12, Theme.accent)
            fill(1, 1, font.width(keys) + 6, 10, BLACK)
            text(keys, 4, 2, WHITE)
        }
    }

    private companion object {
        const val BLACK = 0xFF000000.toInt()
        const val WHITE = -1

        /** In the middle of the list of settings. */
        const val OPTIONS = 1800.0

        val CHEST = mapOf(
            10 to "drill",
            12 to "gauntlet",
            14 to "axe",
            16 to "divan",
            25 to "hyperion",
            23 to "pet",
            21 to "rod",
            19 to "dye",
            37 to "rune",
            39 to "booster",
            41 to "annihilator",
            43 to "book-flowstate",
            50 to "button-craft",
            49 to "button-heart",
            48 to "button",
        )

        val POINTER =
            """
            #
            ##
            #.#
            #..#
            #...#
            #....#
            #.....#
            #......#
            #.......#
            #........#
            #.....####
            #..#..#
            #.# #..#
            ##  #..#
            #    #..#
                 #..#
                  ##
            """.trimIndent().lines()
    }
}
