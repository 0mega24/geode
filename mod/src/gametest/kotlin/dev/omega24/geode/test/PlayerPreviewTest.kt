package dev.omega24.geode.test

import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.hud.Cards
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.awt.Color
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.math.abs

/** You in the inventory and in the SkyBlock menu: your pet beside you, the sword beyond the frame, each when you want it. */
class PlayerPreviewTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        writeItemData()
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            val replay = Replay(context, world, fake, recorded("menus.jsonl"))
            listOf("recipes off", "recipes on", "menu skyLook you").forEach(context::command)
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            fake.tab("Area: §bHub", "Profile: §aApple", " ", "§6§lPet:", " §7[Lvl 100] §6Bal", " §b§lMAX LEVEL")
            fake.give(0, ItemStack(Items.DIAMOND_SWORD))
            fake.select(0)
            waitFor(context, { "the pet has no head" }) {
                SkyItems.catalog != null && Cards.petHead(ScreenTextReader.tab) != null
            }
            for ((name, window) in SIZES) {
                val (width, height, scale) = window
                context.window(width, height, scale)
                check(replay.show("menu", "SkyBlock Menu")) { "not recorded" }
                pet("menu-$name")
                sword("menu-$name", scale, isWhole = name != "small")
                context.setScreen { null }
                context.input.pressKey { it.keyInventory }
                pet("inventory-$name")
                picture("inventory-$name-both", pet = true, sword = true)
                context.setScreen { null }
            }
            listOf("skyLook", "previewPet", "previewOver").forEach { context.command("menu $it reset") }
        }
    }

    private fun pet(name: String) {
        waitFor(context, { "no menu is open" }) { Minecraft.getInstance().gui.screen() is AbstractContainerScreen<*> }
        context.input.setCursorPos(1.0, 1.0)
        val plain = picture("$name-plain", pet = false, sword = false)
        // You breathe and what you wear shines.
        val noise = differs(plain, picture("$name-plain", pet = false, sword = false), plain.width)
        val changed = differs(plain, picture("$name-pet", pet = true, sword = false), plain.width)
        check(changed > 2 * noise) { "$name: the pet changes $changed pixels, $noise change without it" }
    }

    /** Your stats have their headline above the frame. A page that scrolls cuts the frame, so nothing sticks out there. */
    private fun sword(name: String, scale: Int, isWhole: Boolean) {
        val frame = Fits.find(context, "Stats").first.toInt() - HEADLINE * scale
        context.input.setCursorPos(1.0, 1.0)
        val plain = picture("$name-plain", pet = false, sword = false)
        val changed = differs(plain, picture("$name-both", pet = true, sword = true), frame)
        check(changed > SEEN == isWhole) { "$name: $changed pixels of the sword are left of the frame" }
    }

    private fun picture(name: String, pet: Boolean, sword: Boolean): BufferedImage {
        context.command("menu previewPet ${if (pet) "on" else "off"}")
        context.command("menu previewOver ${if (sword) "on" else "off"}")
        context.settle()
        return ImageIO.read(context.takeScreenshot("preview-$name").toFile())
    }

    /** How many pixels are clearly different, from the left edge to [right]. */
    private fun differs(one: BufferedImage, other: BufferedImage, right: Int) = (0 until one.height).sumOf { y ->
        (0 until right).count { x -> away(Color(one.getRGB(x, y)), Color(other.getRGB(x, y))) > CLEAR }
    }

    private fun away(one: Color, other: Color) =
        abs(one.red - other.red) + abs(one.green - other.green) + abs(one.blue - other.blue)

    private companion object {
        /** From the middle of the headline to where it starts, in pixels of the game. */
        const val HEADLINE = 15

        /** The end of a sword has more pixels than this in each window. */
        const val SEEN = 20

        /** The light of the world behind the page changes by less. */
        const val CLEAR = 60
    }
}
