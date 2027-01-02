package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Modules
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.GameHud
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Pulse
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.HudEditor
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.CameraType
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.renderer.state.gui.GuiRenderState
import net.minecraft.util.ARGB
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.math.abs
import net.minecraft.client.CameraType.FIRST_PERSON as FIRST
import net.minecraft.client.CameraType.THIRD_PERSON_BACK as BACK
import net.minecraft.client.CameraType.THIRD_PERSON_FRONT as FRONT

/** The bars of the game stand where it has them until you move them; its crosshair and level number in other colors. */
class GameHudTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bCrystal Hollows")
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows")
            fake.level(34, 0.6f)
            fake.give(0, ItemStack(Items.REDSTONE_BLOCK))
            // Without our bars all of the game's stand there.
            listOf("bars off", "strip off", "grid off").forEach(context::command)
            context.window(1920, 1056, SCALE)
            fake.actionBar(LINE)
            context.settle()
            asInTheGame()
            moved()
            larger()
            crosshair()
            camera()
            level()
            pulse()
            rows()
            world.server.runCommand("effect give @p minecraft:speed 60")
            hidden()
            world.server.runCommand("summon horse ~ ~ ~ {Tame:1b,NoAI:1b,equipment:{saddle:{id:\"minecraft:saddle\"}}}")
            world.server.runCommand("ride @p mount @e[type=horse,limit=1]")
            horse()
            check(Modules.isRunning("gamehud")) { "the module stopped" }
            listOf("bars on", "strip on").forEach(context::command)
        }
    }

    private fun asInTheGame() {
        context.on { it.gui.toastManager().clear() }
        val (width, height) = context.on { it.window.guiScaledWidth to it.window.guiScaledHeight }
        same("hotbar", ScreenRectangle(width / 2 - 91, height - 22, 182, 22))
        same("xpbar", ScreenRectangle(width / 2 - 91, height - 36, 182, 12))
        val line = context.on { it.font.width(LINE) }
        same("actionbar", ScreenRectangle(width / 2 - line / 2, height - 72, line, 9))
        isItem("in its place")
    }

    private fun moved() {
        context.command("gamehud hotbarPlace left top 0 0")
        context.command("gamehud xpbarPlace right top 0 0")
        context.command("gamehud actionbarPlace left middle 0 0")
        fake.actionBar(LINE)
        fake.select(1)
        fake.select(0)
        context.settle()
        val room = context.on { Hud.area(it.window.guiScaledWidth, it.window.guiScaledHeight) }
        same("hotbar", ScreenRectangle(room.left(), room.top(), 182, 22))
        check(place("xpbar").right() == room.right()) { "the XP bar is at ${place("xpbar")}" }
        isItem("moved")
        context.setScreen { HudEditor(null) }
        context.settle()
        context.takeScreenshot("gamehud-editor")
        context.setScreen { null }
        listOf("hotbar", "xpbar", "actionbar").forEach { context.command("gamehud ${it}Place reset") }
        context.settle()
        asInTheGame()
    }

    /** What stands on the hotbar goes up with it. */
    private fun larger() {
        context.command("gamehud hotbarSize large")
        fake.actionBar(LINE)
        context.settle()
        val bar = place("hotbar")
        check(bar.width() > 182 && bar.top() - place("xpbar").bottom() == 2) { "$bar is under ${place("xpbar")}" }
        isItem("large")
        listOf("xpbar", "actionbar").forEach { context.command("gamehud ${it}Size large") }
        fake.actionBar(LINE)
        context.settle()
        check(place("actionbar").bottom() < place("xpbar").top()) { "the line is at ${place("actionbar")}" }
        context.takeScreenshot("gamehud-large")
        listOf("hotbar", "xpbar", "actionbar").forEach { context.command("gamehud ${it}Size reset") }
    }

    /** The grid has four rows, one or three. With only the inventory the hotbar of the game stays, and nothing is on it. */
    private fun rows() {
        for (slot in 9..11) fake.give(slot, ItemStack(Items.EMERALD, 64))
        context.command("grid on")
        for ((name, window) in SIZES) {
            val (width, height, scale) = window
            context.window(width, height, scale)
            for (strip in listOf("on", "off")) {
                context.command("strip $strip")
                for ((rows, count) in mapOf("hotbar" to 1, "inventory" to 3, "both" to 4)) {
                    row(rows, count, strip == "on", "$rows-$name-$strip")
                }
            }
        }
        mapOf("both" to 3, "hotbar" to 0).forEach(::held)
        listOf("grid rows reset", "grid off", "strip off").forEach(context::command)
        context.window(1920, 1056, SCALE)
        context.settle()
    }

    /** The light lies on the slot that you hold, one pixel larger on each side: the hotbar is [row] of the grid. */
    private fun held(rows: String, row: Int) {
        context.command("grid rows $rows")
        for (slot in listOf(0, 4, 8)) {
            fake.select(slot)
            context.settle()
            context.takeScreenshot("grid-held-$rows-${slot + 1}")
        }
        for (slot in 0..8) {
            fake.select(slot)
            val wanted = ScreenRectangle(slot * PITCH - 1, row * PITCH - 1, PITCH + 1, PITCH + 1)
            waitFor(context, { "$rows: no light on slot $slot at $wanted" }) { wanted in drawn("grid") }
        }
        fake.select(0)
    }

    /** Where each shape of this part of the HUD lies in it. */
    private fun drawn(part: String): List<ScreenRectangle> {
        val game = Minecraft.getInstance()
        val (drawn, found) = GuiRenderState() to mutableListOf<ScreenRectangle?>()
        val canvas = Canvas(GuiGraphicsExtractor(game, drawn, 0, 0), game.font, game.window.guiScale, 0f)
        canvas.part(Hud.drawn.keys.first { it.name == part })
        drawn.forEachElement({ found += it.bounds() }, GuiRenderState.TraverseRange.ALL)
        return found.filterNotNull()
    }

    private fun row(rows: String, count: Int, hasStrip: Boolean, where: String) {
        context.command("grid rows $rows")
        context.settle()
        val parts = context.on { Hud.drawn.entries.associate { it.key.name to it.value } }
        val grid = checkNotNull(parts["grid"]) { "$where: no grid in ${parts.keys}" }
        val high = grid.height().toDouble() / grid.width()
        check(abs(high - (count * 19 - 1) / 170.0) < 0.02) { "$where: it is $grid" }
        val isOfGame = rows == "inventory"
        check(context.on { Hud.hasHotbar } == isOfGame) { "$where: the hotbar of the game" }
        val (right, low) = context.on { it.window.guiScaledWidth to it.window.guiScaledHeight }
        check(grid.left() >= 0 && grid.right() <= right && grid.bottom() <= low) { "$where: it is $grid" }
        for ((other, at) in parts - "grid") check(!at.overlaps(grid)) { "$where: $other is on it: $at" }
        val hearts = checkNotNull(context.on { GameHud.hearts(right, low) }) { "$where: no hearts" }
        check((hearts.height() > HEARTS) == (isOfGame && hasStrip)) { "$where: the hearts are $hearts" }
        check(!hearts.overlaps(grid)) { "$where: the hearts are on it: $hearts, it is $grid" }
        context.takeScreenshot("grid-$where")
    }

    private fun crosshair() {
        val red = context.on { Theme.named("red")!! }
        context.command("gamehud crossColor red")
        for (shape in listOf("cross", "open cross", "dot", "vanilla")) {
            context.command("gamehud cross $shape")
            context.settle()
            val picture = picture("cross-${shape.replace(' ', '-')}")
            val isRed = near(picture.getRGB(picture.width / 2, picture.height / 2), red)
            check(isRed == (shape != "open cross")) { "$shape: the middle is red: $isRed" }
        }
        context.command("gamehud cross dot")
        context.on { it.options.cameraType = CameraType.THIRD_PERSON_BACK }
        context.settle()
        val before = picture("cross-third-off")
        check(!near(before.getRGB(before.width / 2, before.height / 2), red)) { "a crosshair in third person" }
        context.command("gamehud crossThird on")
        context.settle()
        val after = picture("cross-third")
        check(near(after.getRGB(after.width / 2, after.height / 2), red)) { "no crosshair in third person" }
        context.on { it.options.cameraType = CameraType.FIRST_PERSON }
        listOf("cross", "crossColor", "crossThird").forEach { context.command("gamehud $it reset") }
    }

    /** As in the game at first. With the switch the camera key has one view, and Shift with it the other. */
    private fun camera() {
        val key = InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_V)

        fun bind(to: InputConstants.Key) = context.on {
            it.options.keyTogglePerspective.setKey(to)
            KeyMapping.resetMapping()
        }

        fun press(isShift: Boolean): CameraType {
            if (isShift) context.input.holdKey(InputConstants.KEY_LSHIFT)
            context.input.pressKey(key.value)
            context.settle()
            if (isShift) context.input.releaseKey(InputConstants.KEY_LSHIFT)
            return context.on { it.options.cameraType }
        }
        bind(key)
        val seen = List(3) { press(false) }
        check(seen == listOf(BACK, FRONT, FIRST)) { "without the switch the key goes to $seen" }
        context.command("zoom front on")
        val alone = listOf(press(false), press(false))
        check(alone == listOf(BACK, FIRST)) { "the key alone goes to $alone" }
        val shifted = listOf(press(true), press(true), press(true), press(false), press(true), press(true))
        check(shifted == listOf(FRONT, FIRST, FRONT, BACK, FRONT, FIRST)) { "with Shift it goes to $shifted" }
        context.command("zoom front reset")
        bind(context.on { it.options.keyTogglePerspective.defaultKey })
    }

    private fun level() {
        val purple = context.on { Theme.named("purple")!! }
        check(count(picture("level-before"), place("xpbar"), purple) == 0) { "purple before it is chosen" }
        context.command("gamehud level purple")
        context.command("gamehud outline off")
        context.settle()
        check(count(picture("level"), place("xpbar"), purple) > 0) { "the level number is not purple" }
        listOf("level", "outline").forEach { context.command("gamehud $it reset") }
    }

    /** A hit colors the hotbar red and moves it, and it comes back; mana colors it too, and little of it does not. */
    private fun pulse() {
        fun bar(
            health: Int,
            mana: Int,
        ) = fake.actionBar("§c$health/1,000\uE010     §a336\uE008     §b$mana/1,000\uE003")

        fun now() = context.on { GameHud.pulse }

        /** The change that shows, once it does. */
        fun change(name: String): Pulse.Change? {
            waitFor(context, { "$name: nothing shows" }) { context.on { now()?.shown != null } }
            context.takeScreenshot("gamehud-pulse-$name")
            return context.on { now()?.shown }
        }

        fun calm() = waitFor(context, { "it does not end" }) {
            context.on { now()?.shown == null && now()?.right == 0f }
        }
        check(now() == null) { "it is there at first" }
        context.command("gamehud pulse color, shake")
        bar(900, 900)
        context.settle()
        check(context.on { now()?.shown } == null) { "something shows without a change" }
        bar(600, 900)
        check(change("damage") == Pulse.Change.DAMAGE) { "no damage" }
        calm()
        bar(800, 900)
        check(change("healing") == Pulse.Change.HEALING) { "no healing" }
        calm()
        bar(800, 500)
        check(change("mana") == Pulse.Change.MANA) { "no mana" }
        calm()
        bar(790, 490)
        context.settle()
        check(context.on { now()?.shown } == null) { "one percent shows" }
        context.command("grid on")
        context.settle()
        bar(300, 490)
        change("grid")
        val edge = place("grid").let { picture("pulse-edge").getRGB(it.left() * SCALE, it.top() * SCALE + 30) }
        check(ARGB.red(edge) > ARGB.green(edge) + NEAR) { "no red on our grid, but ${edge.toHexString()}" }
        calm()
        context.command("grid off")
        context.command("gamehud pulse reset")
        check(now() == null) { "it is still there" }
    }

    private fun horse() {
        waitFor(context, { "not on the horse" }) { context.on { it.player?.jumpableVehicle() != null } }
        check(context.on { Hud.drawn.keys.none { it.name == "jump" } }) { "our jump bar is there at first" }
        context.command("gamehud jump on")
        context.input.holdKey { it.keyJump }
        context.settle()
        context.takeScreenshot("gamehud-jump")
        check(place("jump").let { it.height() > it.width() }) { "the jump bar does not stand" }
        context.input.releaseKey { it.keyJump }
        context.command("gamehud jump reset")
    }

    /** The icon of an effect is away, and the shadow of the line above the hotbar. */
    private fun hidden() {
        fun corner(name: String) = picture(name).let { it.getRGB(it.width - 12 * SCALE, 3 * SCALE) }

        fun shadows(name: String) = count(picture(name), place("actionbar"), SHADOW)
        fake.actionBar(LINE)
        waitFor(context, { "no effect" }) { context.on { it.player?.activeEffects?.isNotEmpty() == true } }
        context.settle()
        val icon = corner("effects")
        check(shadows("shadow") > 0) { "the line has no shadow at first" }
        listOf("effects on", "itemName on", "actionbarShadow off").forEach { context.command("gamehud $it") }
        fake.actionBar(LINE)
        fake.select(1)
        fake.select(0)
        context.settle()
        check(!near(corner("hidden"), icon)) { "the icon of the effect is still there" }
        check(shadows("no-shadow") == 0) { "the line still has a shadow" }
        listOf("effects", "itemName", "actionbarShadow").forEach { context.command("gamehud $it reset") }
        behind()
    }

    /** The game draws nothing of its hotbar while F3 is open, when you want that. */
    private fun behind() {
        fun corner(name: String) = place("xpbar").let { at ->
            picture(name).getRGB(at.left() * SCALE + 1, (at.bottom() + 3) * SCALE)
        }

        fun toggle() = context.on<Unit> { it.debugEntries.toggleDebugOverlay() }
        val bar = corner("hotbar-there")
        context.command("gamehud hotbarBehindF3 on")
        context.settle()
        check(near(corner("hotbar-still-there"), bar)) { "the hotbar is away before F3" }
        toggle()
        context.settle()
        check(!near(corner("hotbar-away"), bar)) { "the hotbar stays behind F3" }
        check(context.on { Hud.drawn.keys.none { it.name == "hotbar" } }) { "the hotbar has a place while it is away" }
        toggle()
        context.command("gamehud hotbarBehindF3 reset")
    }

    private fun place(name: String) = context.on {
        Hud.drawn.entries
            .firstOrNull { it.key.name == name }
            ?.value ?: error("$name is not there")
    }

    private fun same(name: String, at: ScreenRectangle) = place(name).let {
        check(it == at) { "$name: $it and not $at" }
    }

    /** The redstone block in the first slot is where the hotbar says it is. */
    private fun isItem(where: String) {
        val bar = place("hotbar")
        val scale = SCALE * bar.height() / 22.0
        val x = bar.left() * SCALE + (11 * scale).toInt()
        val color = picture("hotbar-$where").getRGB(x, bar.top() * SCALE + (14 * scale).toInt())
        check(ARGB.red(color) > 2 * ARGB.green(color)) { "$where: no item at $bar, but ${color.toHexString()}" }
    }

    private fun count(picture: BufferedImage, at: ScreenRectangle, color: Int) =
        (at.left() * SCALE until at.right() * SCALE).sumOf { x ->
            (at.top() * SCALE until at.bottom() * SCALE).count { y -> near(picture.getRGB(x, y), color) }
        }

    private fun near(one: Int, other: Int) = abs(ARGB.red(one) - ARGB.red(other)) < NEAR &&
        abs(ARGB.green(one) - ARGB.green(other)) < NEAR && abs(ARGB.blue(one) - ARGB.blue(other)) < NEAR

    private fun picture(name: String): BufferedImage =
        ImageIO.read(context.takeScreenshot("gamehud-${name.replace(' ', '-')}").toFile())

    private companion object {
        /** From one slot of the grid to the next. */
        const val PITCH = 19

        const val SCALE = 3
        const val NEAR = 6

        /** How high the hearts of the game stand in the game. */
        const val HEARTS = 49

        /** A quarter of the yellow of the line, as the game has it. */
        val SHADOW = ARGB.color(63, 63, 21)
        const val LINE = "§eYou found a §6Treasure Chest§e!"
    }
}
