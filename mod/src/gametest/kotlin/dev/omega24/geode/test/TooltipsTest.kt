package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Texts
import dev.omega24.geode.hud.Zone
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.Registries
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.TooltipDisplay
import net.minecraft.world.item.enchantment.Enchantments

/**
 * Each line of the longest item can be read in each kind of menu, no text runs out of the card or lies on another, and
 * the HUD lies below it.
 */
class TooltipsTest : FabricClientGameTest {
    private var tip: TallTooltip.Seen? = null

    /** What was drawn, in its order. */
    private val drawn = mutableListOf<String>()

    /** What the last thing on the screen wrote, and where. */
    private val texts = mutableListOf<Pair<String, ScreenRectangle>>()

    /** The name on the card is another object when the card was made anew. */
    private var title: Component? = null
    private var added: String? = null

    /** REI makes new lines of ours, none wider than it wants. */
    private var isBroken = false
    private val wrong = linkedSetOf<String>()

    private fun fits(tip: TallTooltip.Seen) {
        val scale = Minecraft.getInstance().window.guiScale
        val sides = tip.sides ?: return
        for ((i, text) in texts.withIndex()) {
            val (words, at) = text
            val out = maxOf(
                maxOf(sides.first / scale - at.left(), at.right() - sides.last / scale - 1),
                maxOf(tip.top / scale - at.top(), at.bottom() - tip.bottom / scale - 1),
            )
            if (out > 1) wrong += "'${words.take(80)}' runs out by $out at scale $scale"
            for ((other, there) in texts.drop(i + 1)) {
                val both = at.intersection(there) ?: continue
                if (both.width() > 2 && both.height() > 2) wrong += "'${other.take(80)}' lies on '${words.take(80)}'"
            }
        }
    }

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        val before = Hud.seen
        Hud.seen = {
            before?.invoke(it)
            if (it.zone == Zone.STRIP || it.hidesStrip) drawn += "hud"
            texts.clear()
        }
        Texts.seen = { text, state ->
            if (text is Component && TITLE.containsMatchIn(text.string)) title = text
            state.bounds()?.let { texts += "$text" to it }
        }
        TallTooltip.seen = {
            tip = it
            drawn += "tooltip"
            fits(it)
            texts.clear()
        }
        // Another mod may add a line of its own; it registers after us.
        ItemTooltipCallback.EVENT.register { _, _, _, lines ->
            added?.let { lines += Component.literal(it) }
            if (isBroken) {
                val all = lines.flatMap { it.string.replace("your ", "your\n").lines() }
                lines.clear()
                lines += all.map(Component::literal)
            }
        }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bVillage", PURSE)
            // It tells that the HUD was drawn, and the storage does in its place.
            context.command("strip on")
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
                fake.menu("Chest", mapOf(13 to drill, 14 to drill.copy()), 3)
                others(context, "others-$scale")
                val button = context.computeOnClient<ItemStack, RuntimeException> { button() }
                fake.menu("Chest", mapOf(13 to button), 3)
                button(context, "button-$scale")
                again(context, fake, drill, "again-$scale")
                // Once: with a second one the chat has another height.
                if (scale == 3) strangers(context, fake, "strangers-$scale")
                context.runOnClient<RuntimeException> { modules(true) }
            }
        }
        TallTooltip.seen = null
        Texts.seen = null
        Hud.seen = before
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
        context.input.resizeWindow(1920, 1056)
        // All of them at once, so one run tells everything.
        check(wrong.isEmpty()) { wrong.joinToString("\n", "Tooltips:\n") }
    }

    private fun modules(on: Boolean) = listOf("menu", "storage").forEach { Modules.set(it, on) }

    /** Another slot starts at the top again, and a line of another mod stands on the card. */
    private fun others(context: ClientGameTestContext, name: String) {
        context.waitTicks(5)
        context.hover(13)
        context.input.holdAlt()
        context.waitTicks(3)
        repeat(3) { context.input.scroll(-1.0) }
        context.waitTicks(3)
        if (tip!!.offset == 0) wrong += "$name: the wheel does not move it"
        context.hover(14)
        context.waitTicks(3)
        if (tip!!.offset != 0) wrong += "$name: another slot starts at ${tip!!.offset}"
        val most = tip!!.most
        added = OTHER
        context.waitTicks(3)
        if (tip!!.sides == null || tip!!.most <= most) wrong += "$name: the line of another mod is not on the card"
        // Each frame has a new line of it, but it says the same.
        val made = title
        context.waitTicks(3)
        if (title !== made) wrong += "$name: the line of another mod makes the card anew in every frame"
        // It breaks; that nothing runs out is looked at in every frame.
        added = LONG
        repeat(60) { context.input.scroll(-1.0) }
        context.waitTicks(3)
        context.takeScreenshot("tooltip-$name")
        added = null
        context.input.releaseAlt()
        context.setScreen { null }
        context.waitTicks(2)
    }

    /** A button of a menu has our card too, with what another mod writes on it, and a switch gives it back. */
    private fun button(context: ClientGameTestContext, name: String) {
        context.waitTicks(5)
        context.hover(13)
        context.waitTicks(3)
        val ours = tip!!
        if (ours.sides == null) wrong += "$name: the game draws it"
        added = OTHER
        context.waitTicks(3)
        val other = tip!!
        if (other.sides == null || other.bottom - other.top <= ours.bottom - ours.top) {
            wrong += "$name: the line of another mod is not on the card"
        }
        context.takeScreenshot("tooltip-$name")
        isBroken = true
        context.waitTicks(3)
        if (tip!!.sides != other.sides || tip!!.bottom - tip!!.top != other.bottom - other.top) {
            wrong += "$name: lines that REI broke are on the card twice, or the card is gone"
        }
        isBroken = false
        added = null
        context.runOnClient<RuntimeException> { Commands.run("tooltips buttons off") }
        context.waitTicks(3)
        if (tip!!.sides != null) wrong += "$name: switched off it still has our card"
        context.runOnClient<RuntimeException> { Commands.run("tooltips buttons reset") }
        context.setScreen { null }
        context.waitTicks(2)
    }

    /** The server sends an item again and again: only one that is another one now is another card. */
    private fun again(context: ClientGameTestContext, fake: FakeSkyBlock, drill: ItemStack, name: String) {
        fake.menu("Chest", mapOf(13 to drill.copy()), 3)
        context.waitTicks(5)
        context.hover(13)
        context.waitTicks(3)
        val made = title

        fun stack() = context.computeOnClient<ItemStack, RuntimeException> {
            (it.gui.screen() as AbstractContainerScreen<*>).menu.slots[13].item
        }
        val before = stack()
        fake.answer(mapOf(13 to drill.copy()))
        context.waitTicks(3)
        check(stack() !== before) { "$name: the item was not sent again, so this tests nothing" }
        if (title !== made) wrong += "$name: the same item sent again makes the card anew"
        val other = drill.copy().apply { set(DataComponents.CUSTOM_NAME, Component.literal("§9Scraped Drill")) }
        fake.answer(mapOf(13 to other))
        context.waitTicks(3)
        if ("Gem" in title!!.string) wrong += "$name: the card is still that of the item before"

        // A mod or the server may write a line without an end, which only the game can draw.
        fake.answer(mapOf(13 to FakeSkyBlock.item(Items.PAPER, "PAPER", "Paper", "§7Fuel: " + "ab ".repeat(2000))))
        context.waitTicks(3)
        if (tip!!.sides != null) wrong += "$name: a line without an end is on a card"
        fake.answer(mapOf(13 to drill.copy()))
        context.waitTicks(3)
        if (tip!!.sides == null) wrong += "$name: after a line without an end there are no cards"

        // A button of the mouse can be the key.
        context.runOnClient<RuntimeException> {
            Commands.run("tooltips wholeKey ${InputConstants.Type.MOUSE.getOrCreate(SIDE).name}")
        }
        context.waitTicks(3)
        val short = tip!!.most
        context.input.holdMouse(SIDE)
        context.waitTicks(3)
        if (tip!!.most <= short) wrong += "$name: a button of the mouse does not show the whole item"
        context.input.releaseMouse(SIDE)
        context.waitTicks(3)
        if (tip!!.most != short) wrong += "$name: the whole item stays when the button of the mouse is up"
        context.runOnClient<RuntimeException> { Commands.run("tooltips wholeKey reset") }
        context.waitTicks(3)
        check(stack().count == 1) { "$name: the button took the item" }
        context.setScreen { null }
        context.waitTicks(2)
    }

    /** What is no item has nothing of the item before, also with an empty line as our cards have them. */
    private fun strangers(context: ClientGameTestContext, fake: FakeSkyBlock, name: String) {
        val lines = listOf("Party of a friend", "", "Click to join").map(Component::literal)

        fun expectGame(what: String) {
            this.tip = null
            context.waitTicks(4)
            val seen = checkNotNull(tip) { "$name: $what shows no tooltip, so this tests nothing" }
            context.takeScreenshot("tooltip-$name-${what.replace(' ', '-')}")
            if (seen.sides != null) wrong += "$name: $what shows the card of the item before"
        }
        val text = Component.literal(lines.joinToString("\n") { it.string })
        fake.chat(
            Component.literal("Point at this text of the chat").withStyle {
                it.withHoverEvent(HoverEvent.ShowText(text))
            },
        )
        context.setScreen { ChatScreen("", false) }
        val (scale, line) = context.on {
            it.window.guiScale to it.window.guiScaledHeight - ChatBox.bottom() - 4.0
        }
        context.input.setCursorPos(40.0 * scale, line * scale)
        expectGame("the chat")
        context.setScreen {
            object : Screen(Component.empty()) {
                override fun extractRenderState(graphics: GuiGraphicsExtractor, x: Int, y: Int, part: Float) {
                    super.extractRenderState(graphics, x, y, part)
                    graphics.setTooltipForNextFrame(font, lines.map { it.visualOrderText }, x, y)
                }
            }
        }
        expectGame("another mod")
        context.setScreen { null }
        context.waitTicks(2)
    }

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

        expect(tip!!.sides != null) { "the game draws it" }
        context.input.holdAlt()
        context.waitTicks(3)
        context.takeScreenshot("tooltip-$name-alt")
        expect(tip!!.top >= 0) { "it starts at ${tip!!.top}" }
        expect(tip!!.bottom <= tip!!.room) { "it ends at ${tip!!.bottom} of ${tip!!.room}" }
        expect(tip!!.most > 0) { "it is not tall, so this tests nothing" }
        // With Shift down some systems send the wheel as sideways.
        repeat(5) { context.input.scroll(-1.0, 0.0) }
        context.waitTicks(2)
        expect(tip!!.offset > 0) { "a wheel that goes sideways does not move it" }
        repeat(60) { context.input.scroll(-1.0) }
        context.waitTicks(3)
        expect(tip!!.offset == tip!!.most) { "the last line is at ${tip!!.offset} of ${tip!!.most}" }
        context.takeScreenshot("tooltip-$name-end")
        repeat(80) { context.input.scroll(1.0) }
        context.waitTicks(3)
        expect(tip!!.offset == 0) { "the first line does not come back: ${tip!!.offset}" }
        // A touchpad sends many small steps, each less than a pixel.
        repeat(900) { context.input.scroll(-0.04) }
        context.waitTicks(3)
        expect(tip!!.offset == tip!!.most) { "small steps end at ${tip!!.offset} of ${tip!!.most}" }
        context.input.releaseAlt()
        context.setScreen { null }
        context.waitTicks(2)
    }

    private fun button() = FakeSkyBlock
        .item(Items.PAPER, "", "§aSettings", "§7View your settings.", "", "§eClick to view!")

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
        val TITLE = Regex("^Scraped (?:Gem|Drill)")

        /** The first button beside left, middle and right. */
        const val SIDE = 4
        const val OTHER = "§9Another mod"
        const val LONG = "§9Another mod that has much more to say about this item than there is room for on any card"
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
