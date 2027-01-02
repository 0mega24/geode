package dev.omega24.geode.test

import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Scope
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Texts
import dev.omega24.geode.hud.VanillaHud
import dev.omega24.geode.hud.redraw
import me.shedaniel.rei.api.client.REIRuntime
import me.shedaniel.rei.api.client.registry.screen.ScreenRegistry
import me.shedaniel.rei.impl.client.gui.ScreenOverlayImpl
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.renderer.state.gui.GuiTextRenderState
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.InteractionResult

/**
 * No text of the HUD may run out of its part, and none may lie on another one. It tells of the last frame, because
 * things that slide in or grow are out of their place for a moment.
 */
object Fits {
    private class Text(val words: String, val at: ScreenRectangle)

    private val found = sortedSetOf<String>()
    private val texts = mutableListOf<Text>()
    private val drawn = HashSet<String>()

    fun start() {
        found.clear()
        Texts.seen = { text, state ->
            val words = words(text)
            state.bounds()?.let { if (words.isNotBlank()) texts += Text(words, it) }
        }
        Hud.seen = { part ->
            // The same part again is the next frame.
            if (!drawn.add(part.name)) {
                found.clear()
                drawn.clear()
                drawn += part.name
            }
            val box = Hud.drawn.getValue(part)
            for ((i, text) in texts.withIndex()) {
                val at = text.at
                // The picture of a dot is as wide as a letter, but empty behind the dot.
                val dots = if (text.words.endsWith("..")) 6 * at.height() / LINE else 0
                // What slides in is cut at the left edge.
                val left = if (part.slides) 0 else box.left() - at.left()
                val out = maxOf(
                    maxOf(left, at.right() - box.right() - dots),
                    maxOf(box.top() - at.top(), at.bottom() - box.bottom()),
                )
                // The shadow of a letter, and the room that a line has below it, both larger in a large text. Parts of the
                // whole width give none.
                if (out * LINE > 6 * at.height() &&
                    box.width() > 0
                ) {
                    found += "${part.name}: '${text.words}' runs out by $out"
                }
                if (isCut(text.words)) found += "${part.name}: '${text.words}' is cut"
                for (other in texts.drop(i + 1)) {
                    val both = at.intersection(other.at) ?: continue
                    if (both.width() > 4 && both.height() > 2) {
                        found += "${part.name}: '${other.words}' lies on '${text.words}'"
                    }
                }
            }
            texts.clear()
        }
    }

    internal fun words(text: Any) = when (text) {
        is Component -> {
            text.string
        }

        is FormattedCharSequence -> {
            buildString {
                text.accept { _, _, letter ->
                    appendCodePoint(letter)
                    true
                }
            }
        }

        else -> {
            "$text"
        }
    }

    fun stop() {
        Texts.seen = null
        Hud.seen = null
    }

    /** Throws when it is still wrong after all has slid into its place. */
    fun check(context: ClientGameTestContext) {
        repeat(60) {
            if (found.isEmpty()) return
            context.waitTick()
            Thread.sleep(20)
        }
        check(found.isEmpty()) { found.joinToString("\n", "These texts do not fit:\n") }
    }

    /** Where each part of the HUD is now, with the chat, and what the game itself draws at the bottom. */
    fun places(game: Minecraft): Map<String, ScreenRectangle> {
        // While a world loads there is no HUD.
        if (Hud.drawn.isEmpty()) return emptyMap()
        val (width, height) = game.window.guiScaledWidth to game.window.guiScaledHeight
        val chatHeight = ChatBox.height(CHAT_HEIGHT)
        val chat = ScreenRectangle(0, height - ChatBox.bottom() - chatHeight, ChatBox.width(CHAT_WIDTH), chatHeight)
        val own = mapOf(
            VanillaHudElements.HOTBAR to ScreenRectangle(width / 2 - 91, height - 22, 182, 22),
            VanillaHudElements.INFO_BAR to ScreenRectangle(width / 2 - 91, height - 29, 182, 5),
            VanillaHudElements.CROSSHAIR to ScreenRectangle(width / 2 - 7, height / 2 - 7, 15, 15),
        )
        return Hud.drawn.filterValues { it.width() > 0 }.mapKeys { it.key.name } +
            ("chat" to chat) +
            listOfNotNull(itemList(game)?.let { "the item list" to it }) +
            own
                .filterKeys {
                    !VanillaHud.covers(it) && (it == VanillaHudElements.CROSSHAIR || !Modules.isRunning("gamehud"))
                }.mapKeys { "the game's ${it.key.path}" }
    }

    /** Where REI draws its list beside the open menu; it asks the same ones whether it may. */
    internal fun itemList(game: Minecraft): ScreenRectangle? {
        val screen = game.gui.screen() ?: return null
        val answer = ScreenRegistry
            .getInstance()
            .getDeciders(screen)
            .map { it.shouldScreenBeOverlaid(screen) }
            .firstOrNull { it != InteractionResult.PASS }
        val rei = REIRuntime.getInstance()
        if (answer == null || answer == InteractionResult.FAIL || !rei.isOverlayVisible) return null
        return (rei.overlay.orElse(null) as? ScreenOverlayImpl)?.bounds?.let {
            ScreenRectangle(it.x, it.y, it.width, it.height)
        }
    }

    /** The parts of the HUD that leave the screen or lie on another one now. */
    fun parts(game: Minecraft): List<String> {
        val screen = ScreenRectangle(0, 0, game.window.guiScaledWidth, game.window.guiScaledHeight)
        val all = places(game).toList().sortedBy { it.first }
        return all.filter { (_, at) -> at.intersection(screen) != at }.map { "${it.first} leaves the screen" } +
            all.flatMapIndexed { i, (name, at) ->
                // Bars may stand inside the strip.
                all
                    .drop(i + 1)
                    .filter { (other, its) -> "strip" !in name && "strip" !in other && at.overlaps(its) }
                    .map { (other, _) -> "$name is on $other" }
            }
    }

    /** What is wrong with the texts of the last picture. The numbers in it change, so they are left out. */
    fun texts() = found.map { WORDS.replace(it) { words -> words.value.replace(NUMBER, "#") } }

    /** A name may end early, a number never. */
    internal fun isCut(words: String) = CUT.containsMatchIn(words)

    private val CUT = Regex("""\d[^ ]*\.\.$|^\.\.$""")
    private val WORDS = Regex("""'.*?'""")
    private val NUMBER = Regex("""\d[\d,.:]*""")
    private const val LINE = 9
    private const val MOVES = 60
    private const val CHAT_HEIGHT = 90
    private const val CHAT_WIDTH = 320

    /** The same for the open screen: no text may lie on another one or run out of the window. */
    fun screen(context: ClientGameTestContext, name: String) {
        val first = onScreen(context)
        // A menu whose title just changed has both of them once.
        val wrong = if (first.isEmpty()) first else first intersect onScreen(context)
        // All of them at once, so one run tells everything.
        if (wrong.isNotEmpty()) println("$name: these texts do not fit: ${wrong.take(8)}")
        bad += wrong.map { "$name: $it" }
    }

    private fun onScreen(context: ClientGameTestContext): Set<String> {
        val shown = LinkedHashMap<Pair<String, ScreenRectangle>, Text>()
        val (oldText, oldHud) = Texts.seen to Hud.seen
        Texts.seen = { text, state ->
            val words = words(text)
            state.bounds()?.let { if (words.isNotBlank()) shown[words to it] = Text(words, it) }
        }
        // The HUD is drawn first and lies below the screen.
        Hud.seen = { shown.clear() }
        context.waitTicks(2)
        Texts.seen = oldText
        Hud.seen = oldHud
        val width = context.computeOnClient<Int, RuntimeException> { it.window.guiScaledWidth }
        val all = shown.values.toList()
        return (
            all.filter { it.at.left() < 0 || it.at.right() > width + 1 }.map { "'${it.words}' leaves the window" } +
                all.flatMapIndexed { i, text ->
                    all.drop(i + 1).mapNotNull { other ->
                        val both = text.at.intersection(other.at) ?: return@mapNotNull null
                        "'${other.words}' lies on '${text.words}'".takeIf { both.width() > 2 && both.height() > 2 }
                    }
                }
        ).toSet()
    }

    /** Where [words] stand on the open screen, in the pixels of the window; the last one when there are more. */
    fun find(context: ClientGameTestContext, words: String): Pair<Double, Double> {
        var at: ScreenRectangle? = null
        val old = Texts.seen
        Texts.seen = { text, state -> if (words(text) == words) at = state.bounds() ?: at }
        context.waitTicks(2)
        Texts.seen = old
        val found = checkNotNull(at) { "nowhere on the screen: $words" }
        val scale = context.computeOnClient<Int, RuntimeException> { it.window.guiScale }
        return (found.left() + found.right()) / 2.0 * scale to (found.top() + found.bottom()) / 2.0 * scale
    }

    fun press(context: ClientGameTestContext, words: String, button: Int) {
        val (x, y) = find(context, words)
        context.input.setCursorPos(x, y)
        context.input.pressMouse(button)
        context.settle()
    }

    /** All that stands on the screen, in the order in which it is drawn. */
    fun all(context: ClientGameTestContext): String {
        val out = LinkedHashSet<String>()
        val old = Texts.seen
        Texts.seen = { text, _ -> out += words(text) }
        context.waitTicks(2)
        Texts.seen = old
        return out.joinToString(" ")
    }

    /** All texts of one frame of the open screen, also what the game draws by itself, such as a hover text. */
    fun frame(context: ClientGameTestContext) = texts(context).joinToString("") { words(TEXT.get(it)) + "\n" }

    /** Where the topmost of these [words] starts in such a frame, from the top of the screen. */
    fun top(context: ClientGameTestContext, words: String) = texts(context)
        .filter { words(TEXT.get(it)) == words }
        .mapNotNull { it.bounds()?.top() }
        .minOrNull()

    private fun texts(context: ClientGameTestContext): List<GuiTextRenderState> {
        var out = emptyList<GuiTextRenderState>()
        context.on { game ->
            ScreenEvents.afterExtract(checkNotNull(game.gui.screen())).register { _, graphics, _, _, _ ->
                out = buildList { graphics.guiRenderState.forEachText(::add) }
            }
        }
        context.settle()
        return out
    }

    private val TEXT = GuiTextRenderState::class.java.getDeclaredField("text").apply { isAccessible = true }

    /** Waits as long as [waitFor]: cards are read once a second, and some pages load on another thread. */
    fun says(context: ClientGameTestContext, text: String, wanted: Boolean = true): Boolean {
        val end = System.nanoTime() + LIMIT_MS * 1_000_000
        while ((text in all(context)) != wanted) {
            if (System.nanoTime() > end) return false
            Thread.sleep(1)
        }
        return true
    }

    /** How often the game draws the hearts, the crosshair and the line above the hotbar in a moment. */
    fun draws(context: ClientGameTestContext): List<Int> {
        val parts = listOf(
            VanillaHudElements.HEALTH_BAR,
            VanillaHudElements.CROSSHAIR,
            VanillaHudElements.OVERLAY_MESSAGE,
        )
        val counts = IntArray(parts.size)
        val scope = Scope("draws")
        context.on {
            parts.forEachIndexed { i, part ->
                scope.redraw(part) { _, draw ->
                    counts[i]++
                    draw.run()
                }
            }
        }
        context.settle()
        context.on { scope.stop() }
        return counts.toList()
    }

    /** Where all things of the open screen stand, as soon as nothing slides or grows any more. */
    fun measure(context: ClientGameTestContext, read: (Minecraft) -> Measured = { Measured(it) }): Measured {
        var last = context.on(read)
        repeat(MOVES) {
            context.settle()
            val now = context.on(read)
            if (now.isAs(last)) return now
            last = now
        }
        error("the screen does not come to rest")
    }

    private val bad = sortedSetOf<String>()

    /** Throws when a screen since the last call had a text in the wrong place. */
    fun checkScreens() {
        val all = bad.toList()
        bad.clear()
        check(all.isEmpty()) { all.joinToString("\n", "These texts do not fit:\n") }
    }
}

/** A picture of the open screen, which also looks at where its texts are. */
fun ClientGameTestContext.shot(name: String) {
    takeScreenshot(name)
    Fits.screen(this, name)
}
