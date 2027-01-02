package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.SeenCounts
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.world.item.Items

/** The way to a new goal on the Goals screen: its kind, its name and how many. */
class GoalStepsTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        writeItemData()
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            context.window(2576, 1415, 4)
            listOf("recipes off", "recipes on", "goal on").forEach(context::command)
            waitFor(context, { "no item data" }) { SkyItems.catalog != null }
            fake.chat("§aYou are playing on profile: §eKiwi")
            fake.give(9, item(Items.DIAMOND, "ENCHANTED_DIAMOND", "§aEnchanted Diamond").copyWithCount(3))
            fake.give(10, item(Items.DIAMOND, "DIAMOND", "§fDiamond").copyWithCount(40))
            context.on {
                Goals.change { emptyList() }
                SeenCounts.see("Wolf Slayer", 7)
                SeenCounts.see("Mining", 59)
            }
            steps()
            context.on { Goals.change { listOf(Goal("Coins", 5_000_000), Goal("Mining", 60)) } }
            for ((width, height, scale) in listOf(Triple(2576, 1415, 4), Triple(2576, 1415, 5), Triple(960, 720, 3))) {
                context.window(width, height, scale)
                open()
                room("${width / scale}")
            }
            context.on { Goals.change { emptyList() } }
            context.setScreen { null }
            Fits.checkScreens()
        }
    }

    /** Each step by the mouse and by Enter, with Back at each. Without a goal the first one is there by itself. */
    private fun steps() {
        open()
        says("Slayer levels")
        click("Back")
        check(context.on { it.gui.screen() } == null) { "without a goal there is nothing else to go back to" }
        open()
        picture("goals-step-kind")
        click("Slayer levels")
        says("Wolf Slayer 7/8")
        picture("goals-step-name")
        enter()
        says("7 of 8")
        picture("goals-step-level")
        click("+")
        enter()
        check(context.on { "${Goals.all}" } == "[Wolf Slayer 9]") { "added ${Goals.all}" }
        outOfReach()
        back()
        ownName()
    }

    /** A level that there is not is no goal, and the line says which there are. */
    private fun outOfReach() {
        click("Add")
        click("Slayer levels")
        context.input.typeChars("zombie")
        context.settle()
        enter()
        context.input.typeChars("99")
        says("A level from 1 to 9")
        enter()
        check(first("Zombie Slayer") == null) { "added ${Goals.all}" }
        click("-")
        click("Add goal")
        check(first("Zombie Slayer")?.amount == 8L) { "added ${Goals.all}" }
    }

    /** Coins have one name, so they go from the kind to the number and back. What was counted so far stays. */
    private fun back() {
        click("Add")
        click("Coins")
        says("Amount")
        click("Back")
        says("Slayer levels")
        click("Slayer levels")
        click("Spider Slayer")
        says("Level")
        click("Back")
        says("Spider Slayer")
        click("Back")
        click("Back")
        says("Track")
        context.on { Goals.change { listOf(Goal("Nucleus runs", 20, 7.0)) } }
        click("Add")
        click("Dungeon and other runs")
        context.input.typeChars("nucleus")
        context.settle()
        enter()
        says("7 of 20")
        click("+")
        click("Add goal")
        check(first("Nucleus runs") == Goal("Nucleus runs", 30, 7.0)) { "added ${Goals.all}" }
    }

    /** What you carry stands first, any other item is looked for, and a note is what you write. */
    private fun ownName() {
        click("Add")
        click("Items")
        says("Diamond 40/64")
        picture("goals-step-gathered")
        context.input.typeChars("aspect of the end")
        says("Aspect of the End")
        picture("goals-step-item")
        enter()
        context.input.typeChars("3")
        enter()
        check(first("Aspect of the End") == Goal("Aspect of the End", 3)) { "added ${Goals.all}" }
        click("Add")
        kind("Notes")
        context.input.typeChars("ask Jax about bows")
        click("Add goal")
        check(first("ask Jax about bows")?.amount == 0L) { "added ${Goals.all}" }
    }

    /** One that is further down comes with the wheel. */
    private fun kind(name: String) {
        val (x, y) = Fits.find(context, "Items")
        context.input.setCursorPos(x, y)
        repeat(KINDS) { if (name !in Fits.all(context)) context.input.scroll(-1.0) }
        context.input.scroll(-1.0)
        context.settle()
        click(name)
    }

    private fun says(words: String, wanted: Boolean = true) =
        check(Fits.says(context, words, wanted)) { "$words, wanted $wanted: ${Fits.all(context)}" }

    private fun enter() {
        context.input.pressKey(InputConstants.KEY_RETURN)
        context.settle()
    }

    /** Each step has room in this [window], and its first line is in sight also where it stands below the goals. */
    private fun room(window: String) {
        click("Add")
        fits("the kinds in $window")
        kind("Skills")
        fits("the names in $window")
        picture("goals-step-$window")
        click("Mining")
        fits("the level in $window")
    }

    /** A goal that you have may stand in its list and among what you can add. */
    private fun fits(what: String) {
        val own = context.on { Goals.all.map { "'${it.item}'" } }
        val faults =
            Fits.measure(context).faults().filterNot { it.what.startsWith("the same text") && it.where in own }
        check(faults.isEmpty()) { "$what: $faults" }
    }

    private fun picture(name: String) {
        context.on { it.gui.toastManager().clear() }
        context.takeScreenshot(name)
    }

    private fun first(name: String) = context.on { Goals.all.firstOrNull { it.item == name } }

    private fun open() {
        context.setScreen { null }
        context.command("goals")
        context.settle()
        Fits.screen(context, "goals")
    }

    private fun click(words: String) = Fits.press(context, words, InputConstants.MOUSE_BUTTON_LEFT)

    private companion object {
        /** More turns of the wheel than it takes to the last kind in the smallest window. */
        const val KINDS = 30
    }
}
