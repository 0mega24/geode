package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.hud.Texts
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.math.abs

/** What we add to a card, and the looks that are not the usual one. */
class TooltipLinesTest : FabricClientGameTest {
    @Volatile private var lines = emptyList<String>()

    @Volatile private var tip: TallTooltip.Seen? = null
    private val drawn = mutableListOf<String>()

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        writeItemData()
        run(context, "recipes off", "recipes on")
        ItemTooltipCallback.EVENT.register { _, _, _, all -> lines = all.map { it.string } }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            waitFor(context) { SkyItems.catalog != null }
            fake.sidebar(" §7⏣ §bVillage", "Purse: §61,204,551")
            context.input.resizeWindow(2576, 1440)
            context.runOnClient<RuntimeException> {
                it.options.guiScale().set(4)
                listOf("menu", "storage").forEach { id -> Modules.set(id, false) }
            }
            lines(context, fake)
            looks(context, fake)
            context.runOnClient<RuntimeException> {
                it.options.guiScale().set(3)
                listOf("menu", "storage").forEach { id -> Modules.set(id, true) }
            }
        }
        context.input.resizeWindow(1920, 1056)
    }

    private fun run(context: ClientGameTestContext, vararg lines: String) =
        context.runOnClient<RuntimeException> { lines.forEach(Commands::run) }

    private fun sword(more: CompoundTag.() -> Unit) = FakeSkyBlock.item(
        Items.DIAMOND_SWORD,
        "ASPECT_OF_THE_END",
        "§9Aspect of the End",
        "§7Damage: §c+100",
        "",
        "§9§lRARE SWORD",
        more = more,
    )

    private fun lines(context: ClientGameTestContext, fake: FakeSkyBlock) {
        val stacks = context.computeOnClient<List<ItemStack>, RuntimeException> {
            listOf(
                sword {
                    putLong("timestamp", 1_766_491_200_000)
                    putInt("baseStatBoostPercentage", 50)
                    putInt("item_tier", 7)
                },
                // As the items from before 2023 have it.
                sword {
                    putString("timestamp", "3/14/21 1:59 PM")
                    putInt("baseStatBoostPercentage", 31)
                },
                sword { putBoolean("donated_museum", true) },
            )
        }

        fun has(slot: Int, line: String, isThere: Boolean = true) {
            context.hover(slot)
            context.waitTicks(3)
            check(lines.any { line in it } == isThere) {
                "'$line' of $slot ${if (isThere) "missing" else "there"}: $lines"
            }
        }
        fake.menu("Chest", mapOf(0 to stacks[0], 1 to stacks[1]), 3)
        context.waitTicks(3)
        has(0, "Quality 50/50 from F7 or M4")
        has(1, "Quality 31/50")
        has(1, "from", isThere = false)
        has(0, "Since", isThere = false)
        context.input.holdAlt()
        has(0, "Since 23 Dec 2025")
        has(1, "Since 14 Mar 2021")
        context.input.releaseAlt()

        context.input.holdShift()
        has(0, "museum", isThere = false)
        run(context, "tooltips museum on")
        has(0, "Not in your museum")
        // The one in the museum says so, and then it is known of all others.
        fake.answer(mapOf(2 to stacks[2]))
        has(2, "museum", isThere = false)
        has(0, "museum", isThere = false)
        run(context, "tooltips museum reset")
        context.input.releaseShift()
        context.setScreen { null }
        context.waitTicks(2)
    }

    private fun looks(context: ClientGameTestContext, fake: FakeSkyBlock) {
        val drill =
            context.computeOnClient<ItemStack, RuntimeException> { realItems().getValue("drill-gemstone").stack }
        fake.menu("Chest", mapOf(0 to drill), 3)
        context.waitTicks(3)
        context.hover(0)
        context.input.holdAlt()
        TallTooltip.seen = { tip = it }
        // The rainbow would be another one in each picture.
        val clock = TallTooltip.millis
        TallTooltip.millis = { 0 }

        fun picture(name: String, vararg set: String): BufferedImage {
            run(context, *set)
            context.waitTicks(3)
            val sides = tip!!.sides!!
            val all = ImageIO.read(context.takeScreenshot("tooltip-look-$name").toFile())
            return all.getSubimage(sides.first, tip!!.top, sides.last - sides.first, tip!!.bottom - tip!!.top)
        }

        fun BufferedImage.light(x: Int, y: Int) = getRGB(x, y).let {
            (it shr 16 and 0xFF) + (it shr 8 and 0xFF) + (it and 0xFF)
        }

        // The free edge has no text: the colour is strong at the top and gone at the bottom.
        val plain = picture("off", "tooltips rarity off", "tooltips scroll off")
        val gradient = picture("gradient", "tooltips rarity gradient")
        val far =
            listOf(plain.height / 10, plain.height * 9 / 10).map { abs(gradient.light(8, it) - plain.light(8, it)) }
        check(far[0] > 20 && far[1] < far[0] / 2) { "the gradient is $far off the ground at its top and bottom" }

        // What is cut off goes into the ground; the arrow in the middle says that there is more.
        val fade = picture("fade", "tooltips rarity off", "tooltips scroll fade")
        check(fade.width == plain.width && fade.height == plain.height) { "the fade changes the size" }
        val sides = (0 until plain.width).filter { abs(it - plain.width / 2) > 40 }

        fun all(image: BufferedImage, rows: IntRange) = rows.sumOf { y -> sides.sumOf { image.light(it, y) } }
        val low = plain.height * 9 / 10 until plain.height
        check(all(fade, low) < all(plain, low) * 0.95) { "nothing fades at the end" }
// Above it nothing changes; the picture in the head can shine.
        val high = plain.height / 3 until plain.height / 2
        check(all(fade, high) == all(plain, high)) { "more fades than the end" }
        val middle = (plain.width / 2 - 8..plain.width / 2 + 8).flatMap { x -> low.map { x to it } }
        check(middle.maxOf { (x, y) -> fade.light(x, y) } > 300) { "no arrow says that there is more" }

        // The wheel turns the pages, and the last one has the last line.
        picture("pages", "tooltips scroll pages")
        val pages = tip!!.most + 1
        check(pages > 1) { "it has no pages" }
        Texts.seen = { text, _ -> drawn += if (text is Component) text.string else "" }

        fun shows(line: String): Boolean {
            context.runOnClient<RuntimeException> { drawn.clear() }
            context.waitTicks(3)
            return context.computeOnClient<Boolean, RuntimeException> { line in drawn }
        }
        val end = lines.last { it.isNotBlank() && '/' !in it }
        check(shows("1/$pages") && !shows(end)) { "the first of $pages pages: $drawn" }
        repeat(pages - 1) { context.input.scroll(-1.0) }
        check(shows("$pages/$pages") && shows(end)) { "the last of $pages pages without '$end': $drawn" }
        Texts.seen = null
        TallTooltip.seen = null
        TallTooltip.millis = clock
        run(context, "tooltips rarity reset", "tooltips scroll reset")
        context.input.releaseAlt()
        context.setScreen { null }
        context.waitTicks(2)
    }
}
