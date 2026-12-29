package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Modules
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Zone
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.Registries
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.TooltipDisplay
import net.minecraft.world.item.enchantment.Enchantments

/** Each line of the longest item can be read in each kind of menu, and the HUD lies below the tooltip. */
class TooltipsTest : FabricClientGameTest {
    private class Tip(val top: Int, val bottom: Int, val room: Int)

    private var tip: Tip? = null

    /** What was drawn, in its order. */
    private val drawn = mutableListOf<String>()

    private val wrong = mutableListOf<String>()

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        val before = Hud.seen
        Hud.seen = {
            before?.invoke(it)
            if (it.zone == Zone.STRIP) drawn += "hud"
        }
        TallTooltip.seen = { top, bottom, room ->
            tip = Tip(top, bottom, room)
            drawn += "tooltip"
        }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bVillage", "Purse: §61,204,551")
            val drill = context.computeOnClient<ItemStack, RuntimeException> { drill(it) }
            fake.give(0, drill)
            context.waitTicks(5)
            for ((scale, width, height) in listOf(Triple(3, 1920, 1056), Triple(6, 2576, 1440))) {
                context.input.resizeWindow(width, height)
                context.runOnClient<RuntimeException> { it.options.guiScale().set(scale) }
                context.waitTicks(3)

                context.input.pressKey { it.keyInventory }
                look(context, "inventory-$scale", 36)
                // A list of ours with one row in the middle, a page of the storage, and a chest as the game draws it.
                fake.menu("Your Skills", mapOf(20 to drill))
                look(context, "menu-$scale", null)
                fake.menu("Ender Chest (2/9)", mapOf(9 to drill))
                look(context, "storage-$scale", 9)
                context.runOnClient<RuntimeException> { modules(false) }
                fake.menu("Chest", mapOf(13 to drill), 3)
                look(context, "chest-$scale", 13)
                context.runOnClient<RuntimeException> { modules(true) }
            }
        }
        TallTooltip.seen = null
        Hud.seen = before
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
        context.input.resizeWindow(1920, 1056)
        // All of them at once, so one run tells everything.
        check(wrong.isEmpty()) { wrong.joinToString("\n", "Tooltips:\n") }
    }

    private fun modules(on: Boolean) = listOf("menu", "storage").forEach { Modules.set(it, on) }

    private fun look(context: ClientGameTestContext, name: String, slot: Int?) {
        fun expect(isRight: Boolean, says: () -> String) {
            if (!isRight) wrong += "$name: ${says()}"
        }
        context.waitTicks(5)
        if (slot != null) {
            context.hover(slot)
        } else {
            val (x, y) = context.computeOnClient<Pair<Double, Double>, RuntimeException> {
                it.window.width / 2.0 to it.window.height / 2.0 + 6 * it.window.guiScale
            }
            context.input.setCursorPos(x, y)
        }
        context.waitTicks(3)
        context.runOnClient<RuntimeException> {
            tip = null
            drawn.clear()
        }
        context.waitTicks(4)
        val order = context.computeOnClient<List<String>, RuntimeException> { drawn.toList() }
        check("tooltip" in order) { "$name: no tooltip" }
        expect(order.zipWithNext().all { (one, next) -> one != next }) { "not one HUD below each tooltip: $order" }
        context.takeScreenshot("tooltip-$name")

        context.input.holdShift()
        context.waitTicks(3)
        context.takeScreenshot("tooltip-$name-shift")
        expect(tip!!.top >= 0) { "it starts at ${tip!!.top}" }
        expect(tip!!.bottom > tip!!.room) { "it is not tall, so this tests nothing" }
        // With Shift down some systems send the wheel as sideways.
        val start = tip!!.top
        repeat(5) { context.input.scroll(-1.0, 0.0) }
        context.waitTicks(2)
        expect(tip!!.top < start) { "the wheel with Shift does not move it" }
        repeat(40) { context.input.scroll(-1.0) }
        context.waitTicks(3)
        expect(tip!!.bottom <= tip!!.room) { "the last line is at ${tip!!.bottom} of ${tip!!.room}" }
        context.takeScreenshot("tooltip-$name-end")
        repeat(60) { context.input.scroll(1.0) }
        context.waitTicks(3)
        expect(tip!!.top >= 0) { "the first line does not come back: ${tip!!.top}" }
        // A touchpad sends many small steps, each less than a pixel.
        repeat(600) { context.input.scroll(-0.04) }
        context.waitTicks(3)
        expect(tip!!.bottom <= tip!!.room) { "small steps end at ${tip!!.bottom} of ${tip!!.room}" }
        context.input.releaseShift()
        context.setScreen { null }
        context.waitTicks(2)
    }

    /** The longest item of our recordings. The game itself has the enchantment too, as on Hypixel. */
    private fun drill(game: Minecraft): ItemStack {
        val stack = FakeSkyBlock.item(
            Items.PRISMARINE_SHARD,
            "GEMSTONE_DRILL_2",
            "§9Scraped Gemstone Drill LT-522",
            *LORE.lines().toTypedArray(),
        ) {
            putLong("timestamp", 1_766_465_761_769)
            put(
                "enchantments",
                CompoundTag().apply {
                    putInt("ultimate_flowstate", 3)
                    putInt("fortune", 4)
                    putInt("efficiency", 5)
                },
            )
        }
        val all = game.level!!.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
        stack.enchant(all.getOrThrow(Enchantments.EFFICIENCY), 5)
        // Hypixel hides this and more, but not the enchantments.
        stack.set(
            DataComponents.TOOLTIP_DISPLAY,
            TooltipDisplay.DEFAULT.withHidden(DataComponents.ATTRIBUTE_MODIFIERS, true),
        )
        return stack
    }

    private companion object {
        val LORE =
            """
            §8Breaking Power 9

            §7Damage: §c+75
            §7Mining Speed: §6+410
            §7Pristine: §5+1
            §7Mining Fortune: §6+55 §d(+10)
            §7Gemstone Fortune: §6+80
            §7Mining Wisdom: §3+1 §9(+1)
            §7Gemstones: §8[§7§8] §9[§a§9]

            §d§lFlowstate III
            §7Consecutive blocks broken grant
            §6+3 Mining Speed§7. Stops after §a10s
            §7of not mining and caps at §a200 §7blocks.
            §9Efficiency V
            §7Grants §a+110 §6 Mining Speed§7.
            §9Fortune IV
            §7Grants §6+45 Mining Fortune§7, which
            §7increases your chance for multiple
            §7drops.

            §7Grants §d+10% §dGemstone Powder§7, and
            §6+800 Mining Speed §7when mining
            §dGemstones§7.

            §7Fuel Tank: §cNot Installed
            §7Increases fuel capacity with part
            §7installed.

            §7Drill Engine: §cNot Installed
            §7Increases §6 Mining Speed §7with part
            §7installed.

            §7Upgrade Module: §cNot Installed
            §7Applies a passive upgrade with part
            §7installed.

            §7Apply Drill Parts to this Drill by
            §7talking to a §2Drill Mechanic§7!

            §7Fuel: §23,000§8/3k

            §6Ability: Pickobulus §e§lRIGHT CLICK
            §7Throw your pickaxe to create an
            §7explosion mining all ores in a §a3 §7block
            §7radius.
            §8Cooldown: §a50s

            §9Scraped Bonus
            §7If the block you are mining has the
            §7same §2 Breaking Power §7as this item,
            §6+25 Mining Fortune§7.

            §8§l* §8Co-op Soulbound §8§l*
            §9§lRARE DRILL
            """.trimIndent()
    }
}
