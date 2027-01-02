package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.TallTooltip
import dev.omega24.geode.loader.Clock
import dev.omega24.geode.ui.HudEditor
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.nio.file.Path
import kotlin.io.path.writeLines

/** The pages of each test. */
private object Parts {
    val editors = listOf("one", "columns", "models").map { "(1/3) Armor Sets as $it" }

    /** The pages for one part, and what you click for each. */
    val EDITOR = mapOf(
        "HUD editor: color wheel" to listOf("Style", "theme"),
        "HUD editor: place" to listOf("Place"),
        "HUD editor: when" to listOf("When"),
        "HUD editor: islands" to listOf("When", "Choose"),
    )
    val SCREENS =
        listOf("Components", "Settings", "HUD editor", "Inventory", "Storage", "Sort ideas", "Menu of a part") +
            listOf("Session items", "Wiki") + EDITOR.keys
    val MENUS = listOf("(1/3) Armor Sets", "(1/3) Loadouts", "Commissions", "Heart of the Mountain", "View Stash") +
        listOf("Cow Minion X", "Cow Minion XI", "Your Skills", "Lumber Merchant", "Accessory Bag Thaumaturgy") +
        "Anvil"
    val LOOKS = listOf("you", "map", "list").map { "SkyBlock Menu as $it" } +
        listOf("(1/2) Pets", "(1/1) Pets").flatMap { listOf("$it as grid", "$it as list") } + editors
    val ALL = SCREENS + MENUS + LOOKS
}

/** Our own screens, and that the test finds what it looks for. */
class MeasureScreensTest : MeasurePages(Parts.SCREENS) {
    override fun before() {
        val lost = Parts.ALL - listOf(this, MeasureMenusTest(), MeasureLooksTest()).flatMap { it.mine }.toSet()
        check(lost.isEmpty()) { "no test measures $lost" }
        Plant.entries.forEach(::finds)
        small()
    }
}

/** The menus that we draw, as they are recorded or full. */
class MeasureMenusTest : MeasurePages(Parts.MENUS)

/** The menus that have several looks. */
class MeasureLooksTest : MeasurePages(Parts.LOOKS)

/** Each page has the tooltip of a thing beside that thing, as a card of ours, and never on the title or on the thing. */
class TipPlacesTest : MeasurePages(emptyList()) {
    override fun before() {
        val faults = Parts.ALL.flatMap { page -> shown(page) { tips(page) } }
        check(faults.isEmpty()) { faults.joinToString("\n") }
    }
}

/**
 * Each page in each size by the numbers of the rules. What was wrong before this test stands in `page-faults.tsv`: a
 * new fault is red, and so is a line of a fault that is gone. What is there of [mine] now is `page-faults.tsv` in the
 * run folder. All pages are open once before that, because the inventory shows what other menus told.
 */
abstract class MeasurePages(val mine: List<String>) : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock
    private lateinit var replay: Replay

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        TestClock.readsNumbers = true
        this.context = context
        val clock = Clock.date
        // What is on the pages goes by the calendar, so the day stands still.
        Clock.date = { DAY }
        try {
            measure()
        } finally {
            Clock.date = clock
        }
    }

    private fun measure() {
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            replay = Replay(context, world, fake, recorded("menus.jsonl"))
            sidebar(COINS)
            fake.tab("Area: §bHub", "Profile: §aApple", " ", "§6§lPet:", " §7[Lvl 100] §6Bal", " §b§lMAX LEVEL")
            WINDOWS.first().let { (width, height, scale) -> context.window(width, height, scale) }
            turn(isOn = false)
            before()
            pages(Parts.ALL)
            compare(SETTINGS.flatMap(::faults))
            turn(isOn = false)
        }
    }

    protected open fun before() {}

    /** Always said: which of them are on at the start depends on how the game was opened. */
    private fun turn(
        isOn: Boolean,
    ) = listOf("strip", "grid").forEach { context.command("$it ${if (isOn) "on" else "off"}") }

    private fun sidebar(purse: String) = fake.sidebar(" §7⏣ §bVillage", "Purse: §6$purse", BITS)

    private fun components(number: String, plant: Plant?): Measured {
        context.on { it.gui.setScreen(ComponentsTest.AllPieces(number, plant)) }
        // As in the own inventory, or what is right only there would not be tried.
        return Fits.measure(context) { game ->
            Measured(
                game,
                game.player!!
                    .inventoryMenu.slots
                    .map { it.y },
            )
        }
    }

    /** The page of all components has no such fault, and has it when it is planted. */
    protected fun finds(plant: Plant) {
        fun faults(
            plant: Plant?,
        ) = components(COINS, plant).run { faults() + jumps(components("9", plant)) }.map { it.what }
        check(plant.fault !in faults(null)) { "the page of all components has already: ${plant.fault}" }
        val found = faults(plant)
        check(plant.fault in found) { "$plant is not found, only ${found.distinct()}" }
    }

    /** The window of a fresh game, in which the page of all components scrolls. */
    protected fun small() {
        context.window(854, 480, 2)
        val faults = components(COINS, null).faults()
        check(faults.isEmpty()) { "the page of all components in a small window: $faults" }
    }

    private fun faults(setting: String): List<String> {
        turn(setting == "strip")
        return WINDOWS.flatMap { (width, height, scale) ->
            context.window(width, height, scale)
            val size = "${width / scale}x${height / scale} at $scale"
            val large = pages(mine, "$setting ${width}x$height at $scale")
            sidebar("9")
            context.settle()
            val small = pages(mine)
            sidebar(COINS)
            large.flatMap { (page, seen) ->
                val all = seen.faults() + seen.jumps(small.getValue(page))
                all.forEach { println("$page\t$size\t$setting\t${it.what}: ${it.where}") }
                all.groupBy { it.what }.map { (what, each) -> "$page\t$size\t$setting\t$what\t${each.size}" }
            }
        }
    }

    /** With a picture of each when it has a [name]. */
    private fun pages(pages: List<String>, name: String = "") = pages.associateWith { page ->
        shown(page) {
            Fits.measure(context).also {
                if (name.isNotEmpty()) context.takeScreenshot("$page $name".replace('/', '-'))
            }
        }
    }

    /** What is wrong with the tooltips of this page: one thing of each size is pointed at. */
    protected fun tips(page: String): List<String> {
        val things =
            Fits.measure(context).things.distinctBy { Triple(it.kind, it.at.width.toInt(), it.at.height.toInt()) }
        return things.mapNotNull { thing ->
            var tip: TallTooltip.Seen? = null
            val (x, y) = (thing.at.left + thing.at.right) / 2 to (thing.at.top + thing.at.bottom) / 2
            context.input.setCursorPos(x.toDouble(), y.toDouble())
            context.settle()
            context.on { TallTooltip.seen = { tip = it } }
            context.waitTick()
            val scale = context.on { game -> game.window.guiScale.also { TallTooltip.seen = null } }
            tip?.let { fault(it, scale, x.toInt() / scale, y.toInt() / scale) }?.let { "$page: $thing at $x $y: $it" }
        }
    }

    private fun fault(tip: TallTooltip.Seen, scale: Int, x: Int, y: Int): String? {
        val sides = tip.sides ?: return "not our card"
        val beside = tip.beside ?: return "at the mouse"
        val (left, top) = sides.first / scale to tip.top / scale
        val card = ScreenRectangle(left, top, (sides.last - sides.first) / scale, (tip.bottom - tip.top) / scale)
        val at = beside.at
        val across = maxOf(at.left() - card.right(), card.left() - at.right())
        val along = maxOf(at.top() - card.bottom(), card.top() - at.bottom())
        return when {
            !at.containsPoint(x, y) -> "beside something else, $at"
            card.overlaps(at) -> "on the thing"
            maxOf(across, along) > Space.APART + 1 -> "far away from the thing"
            card.overlaps(beside.title) -> "on the title"
            else -> null
        }
    }

    protected fun <T> shown(page: String, act: () -> T): T {
        open(page)
        waitFor(context, { "$page does not open" }) { Minecraft.getInstance().gui.screen() != null }
        if (page in Parts.editors) edit()
        middle()
        return act().also {
            if (page in Parts.editors) edit()
            close()
            listOf("scoreboard column", "storage ideas").forEach { context.command("$it reset") }
            context.on { it.options.chatWidth().set(1.0) }
        }
    }

    /**
     * The game puts the mouse in the middle when a page opens, and a page can keep what you pointed at last. Whether it
     * saw the mouse there before it was moved away went by the speed of the PC, so each page sees it there.
     */
    private fun middle() {
        val (x, y) = context.on { it.window.width / 2.0 to it.window.height / 2.0 }
        context.input.setCursorPos(x, y)
        context.settle()
        context.input.setCursorPos(1.0, 1.0)
    }

    /** Opens the editor of the sets, and leaves it again: it stays when the menu comes a second time. */
    private fun edit() {
        val (x, y) = Fits.find(context, "Edit")
        context.input.setCursorPos(x, y)
        context.settle()
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
    }

    /** The answer of the server would close the next page. */
    private fun close() {
        if (context.on { it.gui.screen() is ContainerScreen }) fake.closeMenu() else context.setScreen { null }
        waitFor(context, { "the page stays open" }) { Minecraft.getInstance().gui.screen() == null }
    }

    private fun open(page: String) = when (page) {
        "Settings" -> {
            context.setScreen(::SettingsScreen)
        }

        "HUD editor" -> {
            context.setScreen { HudEditor(null) }
        }

        in Parts.EDITOR -> {
            part(Parts.EDITOR.getValue(page))
        }

        "Menu of a part" -> {
            // The open chat takes the left side, and a narrow one leaves the card its place in a small window.
            listOf("editor menu on", "scoreboard column right").forEach(context::command)
            context.on { it.options.chatWidth().set(0.2) }
            context.setScreen { ChatScreen("", false) }
            val (x, y) = Fits.find(context, "Hub")
            context.input.setCursorPos(x, y)
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT)
            context.settle()
        }

        "Components" -> {
            context.setScreen { ComponentsTest.AllPieces() }
        }

        "Session items" -> {
            context.openTable()
        }

        "Wiki" -> {
            WikiSample.write()
            context.command("wiki-page ${WikiSample.NAME}")
            check(Fits.says(context, "Shop Purchase")) { "the page of the wiki is not read" }
        }

        "Inventory" -> {
            context.on { it.gui.setScreen(InventoryScreen(it.player!!)) }
        }

        "Storage" -> {
            storage()
        }

        "Sort ideas" -> {
            context.command("storage ideas on")
            // One in another place is an idea too.
            fake.menu("Ender Chest (2/9)", mapOf(9 to ItemStack(Items.DIAMOND)))
            context.settle()
            storage()
        }

        else -> {
            val (menu, look) = "$page as ".split(" as ")
            if (look.isNotEmpty()) context.command("menu ${setting(menu)} $look")
            val full = FullMenus.all[menu]
            if (full != null) fake.menu(menu, full) else check(replay.show("menu", menu)) { "$menu is not recorded" }
        }
    }

    private fun storage() =
        fake.menu("Ender Chest (1/9)", (9..40).associateWith { ItemStack(Items.DIAMOND, it) })

    /** What the look of a menu is called in the settings. */
    private fun setting(menu: String) = when {
        "Pets" in menu -> "pets"
        "Sets" in menu -> "edit"
        else -> "skyLook"
    }

    /** The page of one part, by a click on each of [words]. */
    private fun part(words: List<String>) {
        context.setScreen { HudEditor(null) }
        for (word in listOf("Scoreboard") + words) {
            val (x, y) = Fits.find(context, word)
            context.input.setCursorPos(x, y)
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.settle()
        }
    }

    private fun compare(now: List<String>) {
        Path.of(FILE).writeLines(now)
        // A line of a page that no test has is red in each of them.
        val known = recorded(FILE).filter { it.isNotEmpty() && it.substringBefore('\t') !in Parts.ALL - mine }
        val (new, gone) = (now - known.toSet()) to (known - now.toSet())
        check(new.isEmpty() && gone.isEmpty()) {
            (new.map { "new: $it" } + gone.map { "gone, take its line out: $it" }).joinToString("\n", "$FILE:\n")
        }
    }

    private companion object {
        /** 31 December 2026, noon. */
        const val DAY = 1_798_718_400_000L
        const val FILE = "page-faults.tsv"
        val SETTINGS = listOf("default", "strip")
        val WINDOWS = listOf(640 to 351, 480 to 264, 320 to 240).flatMap { (width, height) ->
            listOf(3, 6).map { Triple(width * it, height * it, it) }
        }
    }
}
