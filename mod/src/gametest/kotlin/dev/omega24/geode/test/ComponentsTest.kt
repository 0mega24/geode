package dev.omega24.geode.test

import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LineText
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.PageButton
import dev.omega24.geode.ui.components.PageFoot
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.SideCard
import dev.omega24.geode.ui.components.Sides
import dev.omega24.geode.ui.components.Spot
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.Tip
import dev.omega24.geode.ui.components.Window
import dev.omega24.geode.ui.components.bar
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.chart
import dev.omega24.geode.ui.components.details
import dev.omega24.geode.ui.components.head
import dev.omega24.geode.ui.components.itemTip
import dev.omega24.geode.ui.components.line
import dev.omega24.geode.ui.components.plate
import dev.omega24.geode.ui.components.sign
import dev.omega24.geode.ui.components.slot
import dev.omega24.geode.ui.components.slots
import dev.omega24.geode.ui.components.window
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import javax.imageio.ImageIO

/** Each shared menu part in each state on one page: all of it can be read and pressed in a normal and in a tight window. */
class ComponentsTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            FakeSkyBlock(context, world).sidebar(" §7⏣ §bVillage", PURSE, BITS)
            context.command("strip on")
            context.command("menu solid 50")
            for ((width, height, scale) in SIZES) {
                context.window(width, height, scale)
                val name = "components-${width / scale}x${height / scale}"
                val screen = context.on { game -> AllPieces().also { game.gui.setScreen(it) } }
                Fits.screen(context, name)
                Fits.find(context, "A line").let { (x, y) -> context.input.setCursorPos(x, y) }
                context.settle()
                context.shot(name)
                presses(context, screen, name)
                context.on { screen.page.wheel(-FAR) }
                context.shot("$name-end")
                presses(context, screen, name)
                check(screen.pressed.keys.containsAll(ALL)) { "$name: nothing presses ${ALL - screen.pressed.keys}" }
                for (above in 0..3) around(context, name, above)
            }
            context.command("menu card off")
            context.shot("components-no-card")
            context.command("menu card reset")
            context.command("menu solid reset")
            context.setScreen { null }
            Fits.checkScreens()
        }
    }

    /** Beside a window the card has one colour from above the window to below it: no row is drawn twice or left out. */
    private fun around(context: ClientGameTestContext, name: String, above: Int) {
        val screen = context.on { game -> OneWindow(above).also { game.gui.setScreen(it) } }
        context.settle()
        val picture = ImageIO.read(context.takeScreenshot("$name-window-$above").toFile())
        val (card, hole) = context.on { screen.page.card to screen.page.hole!! }
        val scale = context.on { it.window.guiScale }
        for ((where, x, beyond) in listOf(Triple("card", card.left() + 3, 4), Triple("plate", hole.right() + 3, 2))) {
            val rows = (hole.top() - beyond) * scale until (hole.bottom() + beyond) * scale
            val colors = rows.groupBy { picture.getRGB(x * scale, it) }
            check(colors.size == 1) {
                "$name: the $where beside the window below $above texts has ${colors.size} colours: ${colors.values}"
            }
        }
    }

    /** With so many small texts [above] the window, it does not begin on a whole pixel of the game. */
    private class OneWindow(above: Int) : CanvasScreen("Window") {
        val page = MenuPage {
            val small = List(above) { text("§7Small text", isSmall = true) }
            rows(small + plate(window(0.65f, 4, Window { _, _, _, _ -> })))
        }

        override fun Canvas.draw() {
            fill(0, 0, width, height, GRAY)
            page.draw(this, clicks)
        }
    }

    /** Presses each place that is in sight twice; both have to arrive at the piece that is lit there. */
    private fun presses(context: ClientGameTestContext, screen: AllPieces, name: String) {
        for (y in STEP until screen.height step STEP) {
            for (x in STEP until screen.width step STEP) {
                val before = context.on { screen.pressed.values.sum() }
                val isThere = context.on { screen.presses(x, y) && screen.presses(x, y) }
                val new = context.on { screen.pressed.values.sum() } - before
                check(new == if (isThere) 2 else 0) { "$name: $x $y was pressed twice and answered $new times" }
            }
        }
    }

    /** With this [number] in it, and with a fault when one is [planted]. */
    internal class AllPieces(private val number: String = COINS, private val planted: Plant? = null) :
        CanvasScreen("Components") {
        val pressed = HashMap<String, Int>()

        private fun press(name: String): () -> Unit = { pressed.merge(name, 1, Int::plus) }

        private fun touch(name: String, tip: Tip? = null) = Press(tip, click = press(name))

        /** As the mouse does it, without the sound. */
        fun presses(x: Int, y: Int) = clicks.has(x, y) && clicks.click(x, y)

        private fun press(item: Item, name: String, isChosen: Boolean = false) =
            PageButton(ItemStack(item), name, isChosen, press(name))

        val page = MenuPage(
            PageFoot(
                listOf(
                    press(Items.ARROW, "back"),
                    press(Items.MAP, "page 1", isChosen = true),
                    press(Items.MAP, "page 2"),
                    press(Items.HOPPER, "sort"),
                    press(Items.BARRIER, "close"),
                ),
            ),
            sides = Sides(
                right = SideCard {
                    val lines =
                        listOf("§7What a thing says about itself, in the size that you read second.", "", "§eClick")
                    details(ItemStack(Items.DIAMOND_PICKAXE), "§6Details of a thing", lines)
                },
            ),
        ) { all() }

        override fun Canvas.draw() {
            page.draw(this, clicks)
            planted?.ground?.invoke(this)
        }

        private fun StyledComponents.all() = groups(
            headline("§eEach piece in each state", "§6$number"),
            head("How far you are", "§7with a name", 0.6f, "§bLevel 210"),
            *listOfNotNull(planted?.piece?.invoke(this, number)).toTypedArray(),
            slots(slots(), WIDE),
            rows(
                line(ItemStack(Items.IRON_SWORD), LineText("A line", "§b42"), press = touch("line")),
                line(
                    ItemStack(Items.WHEAT),
                    LineText("With a bar below", "§f62%", share = 0.62f),
                    press = touch("bar line"),
                ),
                line(
                    ItemStack(Items.CHEST),
                    LineText("To claim", "§6$number", share = 1f),
                    MenuItemState.CLAIM,
                    touch("claim line"),
                ),
                line(
                    ItemStack(Items.BOOK),
                    LineText("Chosen, with a name that is much too long for it", "§bon"),
                    MenuItemState.CHOSEN,
                ),
                line(ItemStack(Items.IRON_BARS), LineText("Locked", "§cSkill 40"), MenuItemState.LOCKED),
            ),
            rows(bar(0.35f, "§f35 of 100"), bar(1f, "§afull")),
            grid(
                List(3) { plate(rows(text("§7Plate $it", isSmall = true), row("ready $it")), press = touch("plate")) },
                3,
            ),
            columns(
                list("Signs", listOf(grid(List(3) { sign(ItemStack(Items.MAP), "$it", click = press("sign")) }, 3))),
                list(
                    "A note",
                    listOf(line(ItemStack(Items.BONE), LineText("Pets", note = "§7Mole"), press = touch("note"))),
                ),
            ),
            chart(WIDTH, spots()),
            beside(
                button("Button", click = press("button")),
                button("Chosen", isChosen = true, click = press("chosen")),
                button("Main", isMain = true, click = press("main")),
            ),
            rows(
                text("Normal text goes on in the next row when there is no room."),
                text("§7And small.", isSmall = true),
            ),
        )

        private fun spots(): List<Spot> {
            val hub = Spot(WIDTH / 2, 40, ItemStack(Items.NETHER_STAR), "Hub", null, true, press("hub"))
            return listOf(hub, Spot(40, 15, ItemStack(Items.WHEAT), "The Barn", hub, false, press("barn")))
        }

        private fun StyledComponents.slots(): List<Box> {
            val paper = ItemStack(Items.PAPER)
            return listOf(
                slot(ItemStack.EMPTY),
                ItemStack(Items.COAL, 64).let { slot(it, press = touch("slot", itemTip(it))) },
            ) +
                MenuItemState.entries.map { slot(paper, it, press = touch("slot $it", itemTip(paper))) } +
                slot(ItemStack(Items.NETHER_STAR), isPinned = true) +
                Rarity.entries.map { slot(ItemStack(Items.DIAMOND_SWORD), rarity = it) }
        }
    }

    private companion object {
        val SIZES = listOf(Triple(1920, 1056, 3), Triple(1920, 1056, 4))
        val ALL =
            (
                "back,page 1,page 2,sort,close,slot,slot CLAIM,line,bar line,claim line,button,chosen,main," +
                    "plate,sign,note,hub,barn"
            ).split(",")
                .toSet()
        const val WIDE = 9
        const val WIDTH = 200
        const val STEP = 6
        const val GRAY = 0xFF808080.toInt()
        const val FAR = 1000.0
    }
}
