package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.game.ItemLook
import dev.omega24.geode.game.ItemLooks
import dev.omega24.geode.game.TrimTemplate
import dev.omega24.geode.game.TrimTextures
import dev.omega24.geode.hud.Theme
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.renderer.item.properties.select.TrimMaterialProperty
import net.minecraft.client.resources.model.EquipmentClientInfo.LayerType
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.Items
import net.minecraft.world.item.equipment.trim.TrimMaterials
import java.awt.image.BufferedImage
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText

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
        name()
        click("Dye")
        check(Fits.says(context, "Coral")) { "the name is not beside the dye" }
        below("Name", DYES)
        val dye = look().dye
        check(dye != null) { "a color with one click gave none" }
        below("Name", WHEEL, isHeld = true)
        check(look().dye !in listOf(null, dye)) { "the wheel gave no color" }
        context.shot("look-dye")
        click("Trim")
        click("Vanilla")
        context.shot("look-trim-list")
        click("Amethyst Shard")
        click("Bolt Armor Trim")
        click("Coast Armor Trim")
        check(look().trim == "coast amethyst") { "the trim is ${look().trim}" }
        check(pictured() == TrimMaterials.AMETHYST) { "the picture has the trim ${pictured()}" }
        context.shot("look-trim")
        painted()
        files()
        moving()
        click("Reset trim")
        check(look().trim == null && look() == ItemLook(name = look().name, dye = look().dye) && look().dye != null) {
            "after the reset of the trim: ${look()}"
        }
        click("Glint")
        click("Off")
        check(look().glint == false) { "the glint is ${look()}" }
        click("Model")
        click("Vanilla")
        context.input.typeChars("diamond chest")
        context.settle()
        context.shot("look-model-list")
        click("Diamond Chestplate")
        check(look().model == "diamond_chestplate") { "the model is ${look().model}" }
        context.shot("look-model")
        click("Reset all")
        check(look() == ItemLook()) { "after the reset it is ${look()}" }
        check(Fits.says(context, "Coconut Tunic")) { "the old name is not back" }
        click("Name")
    }

    /** Colors that no material has, on you and not only in the file, and the way back to a material. */
    private fun painted() {
        click("Color wheel")
        below("Color", ON_WHEEL, isHeld = true)
        val one = look().trimColors.orEmpty()
        check(one.size == 1 && Fits.says(context, "Custom")) { "the wheel gave the trim $one" }
        context.shot("look-trim-wheel")
        click("Color wheel")
        click("None")
        click("Sunset")
        check(look().trimColors == Theme.gradients["Sunset"]) { "the gradient is ${look().trimColors}" }
        context.shot("look-trim-gradient")
        click("Coast Armor Trim")
        click("Silence Armor Trim")
        check(look().trimColors == Theme.gradients["Sunset"]) { "another pattern lost the colors: ${look()}" }
        context.shot("look-trim-silence")
        click("Silence Armor Trim")
        // The list is longer than the window and begins at the chosen one.
        context.input.typeChars("coast")
        context.settle()
        click("Coast Armor Trim")
        val names = context.on {
            (0..MANY).map { color ->
                val look = look().copy(trimColors = listOf(color))
                checkNotNull(TrimTextures.of(look, LayerType.HUMANOID)) { "no texture for $look" }.textureLocation()
            }
        }
        check(names.distinct().size in 2..<MANY) { "${names.distinct().size} textures are kept for $MANY colors" }
        context.settle()
        context.shot("look-trim-again")
        click("Custom")
        click("Gold Ingot")
        check(look().trim == "coast gold" && look().trimColors == null) { "a material again: ${look()}" }
        check(pictured() == TrimMaterials.GOLD) { "the picture has the trim ${pictured()}" }
    }

    /** Files as they come from the desktop: one in the grays takes the color, one in colors keeps its own. */
    private fun files() {
        check(Fits.says(context, "Get template")) { "no way to the template: ${Fits.all(context)}" }
        val from = createTempDirectory("trims")
        TrimTemplate.write(from)
        val names = listOf("Template.png", "Template_legs.png")
        drop(names.map(from::resolve))
        check(look().trimFile == "Template" && Fits.says(context, "Color wheel")) { "the template: ${look()}" }
        click("None")
        click("Sunset")
        context.shot("look-trim-template")
        val picture = BufferedImage(FILE, FILE / 2, BufferedImage.TYPE_INT_ARGB)
        for (i in 0 until FILE * FILE / 2) picture.setRGB(i % FILE, i / FILE, if (i % 3 == 0) STRIPE else 0)
        ImageIO.write(picture, "png", from.resolve("Stripes.png").toFile())
        drop(listOf(from.resolve("Stripes.png")))
        check(look().trimFile == "Stripes" && Fits.says(context, "It has its own colors")) { "the stripes: ${look()}" }
        context.shot("look-trim-stripes")
        ImageIO.write(picture.getSubimage(0, 0, FILE / 2, FILE / 2), "png", from.resolve("Square.png").toFile())
        drop(listOf(from.resolve("Square.png")))
        check(Fits.says(context, "Square.png is 32x32, not 64x32") && look().trimFile == "Stripes") {
            "the square: ${look()}"
        }
        context.shot("look-trim-fault")
        click("Stripes")
        context.shot("look-trim-files")
        click("Template")
        check(Fits.says(context, "is 32x32", wanted = false)) { "an old fault stays" }
        click("Custom")
        click("Gold Ingot")
        click("None")
        click("Custom")
        context.window(1920, 1056, SCALE)
        context.settle()
        val faults = Fits.measure(context).faults()
        check(faults.isEmpty() && Fits.says(context, "Open folder")) { "the small screen: $faults" }
        context.shot("look-trim-480")
        context.window(2576, 1415, SCALE)
        context.settle()
    }

    /** What moves has one texture, which the card keeps, and each picture is another part of it. */
    private fun moving() {
        click("Custom")
        click("Galaxy")
        check(places().size == 1) { "a still trim moves: ${places()}" }
        click("Animate")
        check(look().trimMoves == true && places().size > 2) { "the colors stand still: ${places()} of ${look()}" }
        film("trim-colors")
        val from = createTempDirectory("moving")
        val picture = BufferedImage(FILE, FILE * 2, BufferedImage.TYPE_INT_ARGB)
        for (i in 0 until FILE * FILE * 2) {
            val (x, y) = i % FILE to i / FILE
            if ((x + y % (FILE / 2) + y / (FILE / 2) * 2) % 8 < 2) picture.setRGB(x, y, STRIPE)
        }
        ImageIO.write(picture, "png", from.resolve("Waves.png").toFile())
        drop(listOf(from.resolve("Waves.png")))
        check(Fits.says(context, "Waves.png needs a .mcmeta to move")) {
            "no word of the .mcmeta: ${Fits.all(context)}"
        }
        from.resolve("Waves.png.mcmeta").writeText("""{"animation": {"frametime": 2}}""")
        drop(listOf(from.resolve("Waves.png")))
        check(look().trimFile == "Waves" && places().size == 4) { "the waves: ${places()} of ${look()}" }
        context.shot("look-trim-waves")
        film("trim-file")
        context.on { ItemLooks.hasMoves = false }
        check(places().size == 1) { "it moves when nothing may: ${places()}" }
        context.on { ItemLooks.hasMoves = true }
    }

    /** Where the trim is on its texture in each tick of a second. */
    private fun places(): Set<Pair<Float, Float>> {
        val all = mutableSetOf<Pair<Float, Float>>()
        repeat(SECOND) {
            val part = context.on { checkNotNull(TrimTextures.of(look(), LayerType.HUMANOID)) }
            all += part.getU(0f) to part.getV(0f)
            context.waitTick()
        }
        return all
    }

    private fun drop(files: List<Path>) {
        context.on { it.gui.screen()?.onFilesDrop(files) }
        context.settle()
    }

    /** As the keyboard sends it; the keys of a test have no letter, and a field goes by that. */
    private fun key(code: Int, modifiers: Int) {
        context.on { game -> game.gui.screen()?.keyPressed(KeyEvent(0, code, modifiers)) }
        context.settle()
    }

    private fun colors() = look().name.orEmpty().map { it.color }

    /** A gradient with one press, and then one letter of it alone. */
    private fun name() {
        click("Coconut Tunic")
        key('a'.code, CONTROL)
        context.input.typeChars("Coral")
        context.settle()
        check(look().name?.joinToString("") { it.text } == "Coral") { "the name is ${look()}" }
        check(Fits.says(context, "Coral")) { "the new name is not on the page: ${Fits.all(context)}" }
        click("None")
        context.shot("look-gradient-list")
        click("Sunset")
        val gradient = colors()
        check(gradient.distinct().size == gradient.size) { "no gradient: $gradient" }
        key(HOME, 0)
        key(RIGHT, SHIFT)
        below("Color", SLOT)
        check(colors() == listOf(0) + gradient.drop(1)) { "one letter: ${colors()} after $gradient" }
        key('b'.code, CONTROL)
        check(look().name.orEmpty().map { it.formats.size } == listOf(1, 0, 0, 0, 0)) { "bold: ${look().name}" }
        check(Fits.says(context, "Changes 1 letter")) { "the page does not say what is marked" }
        key('a'.code, CONTROL)
        click("None")
        click("Custom")
        context.shot("look-custom")
        check(colors() != gradient && Fits.says(context, "Custom")) { "no gradient of your own: ${colors()}" }
        click("Custom")
        click("Galaxy")
        check(Fits.says(context, "Galaxy")) { "the page does not say which gradient it has" }
        click("Animate")
        context.shot("look-name")
        film("name")
    }

    /** Small, or it has too few pictures a second. */
    private fun film(name: String) {
        if (System.getProperty("geode.film") == null) return
        context.window(960, 528, 2)
        context.film(name, 4.0)
        context.window(2576, 1415, SCALE)
    }

    private fun sizes() = (SIZES + ("480" to Triple(1920, 1056, SCALE))).forEach { (name, size) ->
        val (width, height, scale) = size
        context.window(width, height, scale)
        context.settle()
        val faults = Fits.measure(context).faults()
        check(faults.isEmpty()) { "$name: $faults" }
        context.shot("look-$name")
        click("None")
        click("Custom")
        context.shot("look-$name-custom")
        click("Custom")
        click("Galaxy")
        click("Reset name")
    }

    /** A sword takes neither a color nor a trim, so the page does not offer them. */
    private fun other() {
        context.setScreen { null }
        context.runOnClient<RuntimeException> { it.player!!.inventory.selectedSlot = 1 }
        open()
        check(Fits.says(context, "Blade") && Fits.says(context, "Model")) { "no page for the sword" }
        check(Fits.says(context, "Trim", wanted = false)) { "a trim for a sword" }
        context.shot("look-sword")
    }

    private companion object {
        const val SCALE = 4
        const val LEFT = 6
        const val DYES = 20
        const val WHEEL = 60
        const val SLOT = 14
        const val ON_WHEEL = 45
        const val MANY = 100
        const val SECOND = 20
        const val FILE = 64
        const val STRIPE = 0xFF40E0D0.toInt()
        const val HOME = 1_073_741_898
        const val RIGHT = 1_073_741_903
        const val SHIFT = 1
        const val CONTROL = 64
    }
}
