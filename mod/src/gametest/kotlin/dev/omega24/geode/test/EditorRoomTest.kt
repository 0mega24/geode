package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.Weight
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.ui.HudEditor
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.Minecraft

/** With little room, in a full column and while a part comes and goes, each stays where you put it. */
class EditorRoomTest : EditorStage() {
    override fun edit(world: TestSingleplayerContext) {
        val scale = 3
        fill(scale)
        shrunk(scale)
        buttons(scale)
        runsOut(scale)
        context.setScreen { null }
        clear()
        hidesSmall()
        // Without any module on there is no part, and it opens all the same.
        context.on { Modules.runOnly("nothing") }
        context.setScreen { HudEditor(null) }
        context.settle()
        context.setScreen { null }
        context.on { Modules.runOnly(null) }
    }

    /** A part stays where you drop it, also when a column grows meanwhile, and when it was small in a full one. */
    private fun shrunk(scale: Int) {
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

    /** Up and Down in a column, Snap, and Reset of one part. */
    private fun buttons(scale: Int) {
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
}
