package dev.omega24.geode.test

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Modules
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Samples
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.ui.HudEditor
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import kotlin.math.abs

/** All parts of all modules at once, each at a place of its own, also after a restart. */
class EditorPartsTest : EditorStage() {
    override fun edit(world: TestSingleplayerContext) {
        val scale = 3
        fill(scale)
        // Each alert counts how often it came. A digit more, or one that ends, would push what was dropped beside them.
        context.command("alerts seconds 10")
        repeat(9) { feed() }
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
        context.setScreen { null }
        clear()
        context.command("alerts seconds reset")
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
}
