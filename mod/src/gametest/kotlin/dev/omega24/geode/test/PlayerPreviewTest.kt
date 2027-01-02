package dev.omega24.geode.test

import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.hud.Cards
import dev.omega24.geode.loader.Clock
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.CameraType
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.awt.Color
import java.awt.image.BufferedImage
import java.util.function.LongSupplier
import javax.imageio.ImageIO
import kotlin.math.abs

/** You in the inventory and in the SkyBlock menu: your pet beside you, the sword beyond the frame, each when you want it. */
class PlayerPreviewTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private val faults = mutableListOf<String>()

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        writeItemData()
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            val replay = Replay(context, world, fake, recorded("menus.jsonl"))
            listOf("recipes off", "recipes on", "menu skyLook you", "menu pictures drawn").forEach(context::command)
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            fake.tab("Area: §bHub", "Profile: §aApple", " ", "§6§lPet:", " §7[Lvl 100] §6Bal", " §b§lMAX LEVEL")
            fake.give(0, ItemStack(Items.DIAMOND_SWORD))
            waitFor(context, { "the pet has no head" }) {
                SkyItems.catalog != null && Cards.petHead(ScreenTextReader.tab) != null
            }
            for ((name, window) in SIZES) {
                val (width, height, scale) = window
                context.window(width, height, scale)
                check(replay.show("menu", "SkyBlock Menu")) { "not recorded" }
                fake.select(EMPTY)
                pet("menu-$name")
                fake.select(0)
                sword("menu-$name", scale, isWhole = name != "small")
                context.setScreen { null }
                context.input.pressKey { it.keyInventory }
                fake.select(EMPTY)
                pet("inventory-$name")
                fake.select(0)
                picture("inventory-$name-both", pet = true, sword = true)
                context.setScreen { null }
            }
            tag()
            check(faults.isEmpty()) { "the pet lies on you, in pixels: $faults" }
            listOf("skyLook", "pictures", "previewPet", "previewOver").forEach { context.command("menu $it reset") }
        }
    }

    /** Your name hangs over you in the world, when you want it, but not in the picture. */
    private fun tag() {
        context.on { it.options.cameraType = CameraType.THIRD_PERSON_BACK }
        context.input.pressKey { it.keyInventory }
        context.input.setCursorPos(1.0, 1.0)
        val (without, again, with) = listOf("off", "off", "on").map { own ->
            context.command("names own $own")
            picture("name-$own", pet = false, sword = false)
        }
        val (noise, changed) = listOf(again, with).map { differs(without, it, it.width * 2 / 3) }
        check(changed <= 2 * noise + SEEN) { "your name is in the picture: $changed pixels change, $noise without it" }
        context.command("names own reset")
        context.on { it.options.cameraType = CameraType.FIRST_PERSON }
        context.setScreen { null }
    }

    private fun pet(name: String) {
        waitFor(context, { "no menu is open" }) { Minecraft.getInstance().gui.screen() is AbstractContainerScreen<*> }
        context.input.setCursorPos(1.0, 1.0)
        val plain = picture("$name-plain", pet = false, sword = false)
        // You breathe and what you wear shines. In the right third names shine.
        val noise = differs(plain, picture("$name-plain", pet = false, sword = false), plain.width * 2 / 3)
        val changed = differs(plain, picture("$name-pet", pet = true, sword = false), plain.width * 2 / 3)
        check(changed > 2 * noise) { "$name: the pet changes $changed pixels, $noise change without it" }
        val (width, height) = context.on { it.window.width to it.window.height }
        val parts = if (name.endsWith("small")) PARTS else 1
        for ((side, x) in listOf("left" to 1, "right" to width - 1)) {
            apart("$name-$side", x, List(parts + 1) { 1 + it * (height - 2) / parts })
        }
    }

    /**
     * Your head turns to the mouse, and stands highest with it a little above or below you. The pet is clear of it with
     * the mouse at each of [heights], also at the two ends of its way.
     */
    private fun apart(name: String, x: Int, heights: List<Int>) {
        fun mouse(y: Int) = context.input.setCursorPos(x.toDouble(), y.toDouble())
        mouse(heights.first())
        seen(false)
        val nobody = picture("$name-nobody", pet = false, sword = false)
        val clock = Clock.date
        val pet = ENDS.flatMap { end ->
            Clock.date = LongSupplier { clock.asLong / FLOATS * FLOATS + end }
            changed(nobody, picture("$name-alone$end", pet = true, sword = false))
        }
        Clock.date = clock
        seen(true)
        for (y in heights) {
            mouse(y)
            val you = changed(nobody, picture("$name-you$y", pet = false, sword = false))
            val touches = pet.intersect(you).size
            if (touches > 0) faults += "$name at $y: $touches"
        }
    }

    private fun seen(isSeen: Boolean) =
        context.runOnClient<RuntimeException> { checkNotNull(it.player).isInvisible = !isSeen }

    /** Without the right third: names shine there in colours that change. */
    private fun changed(
        one: BufferedImage,
        other: BufferedImage,
    ) = (0 until one.width * one.height).filterTo(HashSet()) {
        val (x, y) = it % one.width to it / one.width
        x < one.width * 2 / 3 && away(Color(one.getRGB(x, y)), Color(other.getRGB(x, y))) > CLEAR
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
        /** The steps of the mouse from the top of the small window to its bottom; its pictures are the quick ones. */
        const val PARTS = 12

        /** Milliseconds for the pet to go up and down once, and when it is at its two ends. */
        const val FLOATS = 3000L
        val ENDS = listOf(750L, 2250L)

        /** From the middle of the headline to where it starts, in pixels of the game. */
        const val HEADLINE = 15

        /** The end of a sword has more pixels than this in each window. */
        const val SEEN = 20

        /** With a sword in the hand its swaying would count. */
        const val EMPTY = 5

        /** The light of the world behind the page changes by less. */
        const val CLEAR = 60
    }
}
