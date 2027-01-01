package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.game.ItemLook
import dev.omega24.geode.game.ItemLooks
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.item.properties.select.TrimMaterialProperty
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.Items
import net.minecraft.world.item.equipment.trim.TrimMaterials

/** `/geode look` opens a page on which each click changes the item at once, and each change has a way back. */
class LookTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            check(shown("look").startsWith("§c")) { "a page without an item: ${shown("look")}" }
            fake.give(0, item("one", "§6Coconut Tunic"))
            fake.give(1, FakeSkyBlock.item(Items.DIAMOND_SWORD, "SWORD", "§5Blade") { putString("uuid", "two") })
            fake.select(0)
            context.window(2576, 1415, SCALE)
            open()
            context.on { it.gui.toastManager().clear() }
            context.shot("look-first")
            changes()
            sizes()
            other()
        }
    }

    private fun item(uuid: String, name: String) =
        FakeSkyBlock.item(Items.LEATHER_CHESTPLATE, "TUNIC", name, "§6§lLEGENDARY CHESTPLATE") {
            putString("uuid", uuid)
        }

    private fun shown(line: String) = context.computeOnClient<String, RuntimeException> { Commands.run(line) }

    private fun open() {
        shown("look")
        waitFor(context, { "no page" }) { Minecraft.getInstance().gui.screen() != null }
        context.settle()
    }

    private fun look() = context.computeOnClient<ItemLook, RuntimeException> {
        ItemLooks.of(it.player!!.mainHandItem) ?: ItemLook()
    }

    /** The trim that the game draws on the picture of the item. */
    private fun pictured() = context.on {
        TrimMaterialProperty().get(it.player!!.mainHandItem, it.level, it.player, 0, ItemDisplayContext.GUI)
    }

    private fun click(words: String) {
        val (x, y) = Fits.find(context, words)
        press(x, y)
    }

    /** What has no words: so many pixels of the page below a title, and left of its middle, on the first slot. */
    private fun below(title: String, down: Int, isHeld: Boolean = false) {
        val (x, y) = Fits.find(context, title)
        press(x - LEFT * SCALE, y + down * SCALE, isHeld)
    }

    private fun press(x: Double, y: Double, isHeld: Boolean = false) {
        context.input.setCursorPos(x, y)
        context.settle()
        context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
        if (isHeld) context.settle()
        context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
    }

    private fun changes() {
        click("&6Coconut Tunic")
        context.input.typeChars("&bCoral")
        context.settle()
        check(look() == ItemLook(name = "§bCoral")) { "the name is ${look()}" }
        check(Fits.says(context, "Coral")) { "the new name is not on the page: ${Fits.all(context)}" }
        below("Color", WHEEL, isHeld = true)
        check(look().dye != null) { "the wheel gave no color" }
        below("Trim", SLOT)
        check(look().trim == "bolt amethyst") { "the trim is ${look().trim}" }
        check(pictured() == TrimMaterials.AMETHYST) { "the picture has the trim ${pictured()}" }
        click("Off")
        check(look().glint == false) { "the glint is ${look()}" }
        click("Search")
        context.input.typeChars("diamond chest")
        context.settle()
        below("Model", FOUND)
        check(look().model == "diamond_chestplate") { "the model is ${look().model}" }
        context.shot("look-changed")
        click("Reset all")
        check(look() == ItemLook()) { "after the reset it is ${look()}" }
        check(Fits.says(context, "Coconut Tunic")) { "the old name is not back" }
    }

    private fun sizes() = SIZES.forEach { (name, size) ->
        val (width, height, scale) = size
        context.window(width, height, scale)
        context.settle()
        val faults = Fits.measure(context).faults()
        check(faults.isEmpty()) { "$name: $faults" }
        context.shot("look-$name")
    }

    /** A sword takes neither a color nor a trim, so the page does not offer them. */
    private fun other() {
        context.setScreen { null }
        context.runOnClient<RuntimeException> { it.player!!.inventory.selectedSlot = 1 }
        open()
        check(Fits.says(context, "Blade") && Fits.says(context, "Glint")) { "no page for the sword" }
        check(Fits.says(context, "Trim", wanted = false)) { "a trim for a sword" }
        context.shot("look-sword")
    }

    private companion object {
        const val SCALE = 4
        const val LEFT = 6
        const val WHEEL = 30
        const val SLOT = 14
        const val FOUND = 32
    }
}
