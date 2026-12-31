package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Dates
import dev.omega24.geode.game.Countdowns
import dev.omega24.geode.game.Due
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Cards
import dev.omega24.geode.mixin.MenuSizeAccessor
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.awt.Color
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

/**
 * Each row of `skyblock-menu.tsv` in each look that has it: what the SkyBlock menu can do, it can do however it looks.
 * `test SkyMenuTest pictures` only takes the pictures.
 */
class SkyMenuTest : FabricClientGameTest {
    private class Can(val kind: String, val what: String, val leads: String, val looks: List<String>, val back: Int)

    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock
    private lateinit var replay: Replay
    private lateinit var pointed: Pointed
    private val sent = mutableListOf<String>()
    private var sentAt = 0L

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        TestClock.readsNumbers = true
        this.context = context
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            replay = Replay(context, world, fake, recorded("menus.jsonl"))
            pointed = Pointed(context)
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            fake.tab("Area: §bHub", "Profile: §aApple")
            fake.give(9, ItemStack(Items.BEDROCK))
            val server = context.on { it.singleplayerServer }
            ClientSendMessageEvents.ALLOW_COMMAND.register { line ->
                if (Minecraft.getInstance().singleplayerServer !== server) return@register true
                sent += line
                sentAt = Dates.now()
                false
            }
            context.on {
                Countdowns.put(Due("forge.1", "Diamond Drill", Dates.now() - 1, "/warp forge", isTold = true))
            }
            PICTURES.forEach { (width, height, scale) ->
                context.window(width, height, scale)
                LOOKS.forEach { picture(it, "${width / scale}x${height / scale}") }
            }
            lit()
            preview()
            val sizes = if (System.getProperty("geode.rows") == "pictures") emptyList() else SIZES
            val wrong = sizes.flatMap { (width, height, scale) ->
                context.window(width, height, scale)
                LOOKS.flatMap { look -> misses(look, "${width / scale}x${height / scale}") }
            }
            val uneven = SIZES.flatMap { (width, height, scale) ->
                context.window(width, height, scale)
                stats("${width / scale}x${height / scale}")
            } + list()
            context.command("menu skyLook reset")
            context.command("menu shadow reset")
            context.on { Countdowns.remove("forge.1") }
            check(wrong.isEmpty()) { wrong.joinToString("\n", "The SkyBlock menu cannot do this:\n") }
            check(uneven.isEmpty()) { uneven.joinToString("\n", "The gaps of the SkyBlock menu are not even:\n") }
            Fits.checkScreens()
        }
    }

    /** The stats go from the top to the bottom of the window with you in it, all as far from each other. */
    private fun stats(size: String): List<String> {
        context.command("menu skyLook you")
        open(0)
        val scale = context.on { it.window.guiScale }
        val lines = STATS.map { Fits.find(context, it).second / scale }
        val steps = lines.zipWithNext { one, next -> next - one }
        val (first, last) = top(FIRST_LINE).toDouble() to top(LAST_LINE).toDouble()
        val line = (last - first) / LINES
        fake.closeMenu()
        return listOfNotNull(
            "the stats at $size are $steps apart".takeIf { steps.max() - steps.min() > ROUNDED },
            "the stats at $size touch: $steps".takeIf { steps.min() < line * STEP / PITCH - ROUNDED },
            "the last stat at $size is at ${lines.last()}, the last line of the list begins at $last"
                .takeIf { lines.last() < last + line / 4 },
        )
    }

    /** Where the thing begins that stands for [slot]. */
    private fun top(slot: Int) =
        context.on { field(it.gui.screen() as AbstractContainerScreen<*>, "topPos") } + slots()[slot].y

    /** Four columns with the notes below the names where there is room, else two. Shadows are no gap and no letter. */
    private fun list(): List<String> {
        val sizes = listOf(SIZES[0] to GROUPS.size, NARROW to GROUPS.size / 2)
        return sizes.flatMap { (size, most) ->
            context.window(size.first, size.second, size.third)
            context.command("menu shadow off")
            context.command("menu skyLook list")
            open(0)
            val columns = GROUPS.map { slots()[it].x }.distinct().size
            val isBelow =
                Fits.find(context, "average 50.5").second > Fits.find(context, "Skills").second + 2 * size.third
            val (title, head) = gaps(size.third)
            fake.closeMenu()
            listOfNotNull(
                "the list has $columns columns and not $most".takeIf { columns != most },
                "the notes stand below the names: $isBelow, with $most columns".takeIf { isBelow == (most == 2) },
                "below and above the title of a group are $title".takeIf { most == 2 && title != listOf(NEAR, APART) },
                "between the name of the profile and the level is $head".takeIf { head != APART },
            )
        }
    }

    /** What is free below and above a title, and below the name of the profile, in pixels of the game. */
    private fun gaps(scale: Int): Pair<List<Double>, Double> {
        val (left, top, wide) = context.on { game ->
            val screen = game.gui.screen() as AbstractContainerScreen<*>
            Triple(field(screen, "leftPos"), field(screen, "topPos"), field(screen, "imageWidth"))
        }
        val (x, y) = slots()[PROGRESS].run { left + x to top + y }
        val picture = ImageIO.read(context.takeScreenshot("sky-gaps").toFile())

        fun light(x: Int, y: Int) = Color(picture.getRGB(x, y)).run { maxOf(red, green, blue) }

        fun gaps(ys: IntProgression, xs: IntRange): List<Double> {
            val runs = mutableListOf<Pair<Boolean, Int>>()
            for (row in ys) {
                val isInk = xs.any { light(it, row) > light((left + 3) * scale, row) + BRIGHT }
                val last = runs.lastOrNull()
                if (last?.first == isInk) runs[runs.lastIndex] = isInk to last.second + 1 else runs += isInk to 1
            }
            return runs.dropWhile { !it.first }.filter { !it.first }.map { it.second / scale.toDouble() }
        }
        val title = gaps((y + 1) * scale + 1 downTo (top + 2) * scale, (x + 2) * scale..(x + 40) * scale)
        val right = left + wide - EDGE
        return title.take(2) to gaps((top + 2) * scale..(top + 40) * scale, (right - 20) * scale..right * scale).first()
    }

    private fun picture(look: String, size: String) {
        context.command("menu skyLook $look")
        open(0)
        context.shot("sky-${System.getProperty("geode.setup") ?: "default"}-$look-$size")
        fake.closeMenu()
    }

    /** With the mouse on a button. Its tooltip lies on the page, so nobody looks at the texts. */
    private fun lit() {
        context.window(SIZES[0].first, SIZES[0].second, SIZES[0].third)
        for ((look, name) in listOf("you" to "Pets", "map" to "The Barn", "chest" to "")) {
            context.command("menu skyLook $look")
            open(0)
            if (name.isEmpty()) {
                isOn(PETS)
            } else {
                Fits.find(context, name).let { (x, y) ->
                    context.input.setCursorPos(x, y)
                }
            }
            context.settle()
            context.takeScreenshot("sky-lit-$look")
            fake.closeMenu()
        }
    }

    /** Your pet is in the picture of you, and the sword in your hand goes beyond the frame, each as long as you want it. */
    private fun preview() {
        fake.tab("Area: §bHub", "Profile: §aApple", " ", "§6§lPet:", " §7[Lvl 100] §6Bal", " §b§lMAX LEVEL")
        fake.give(0, ItemStack(Items.DIAMOND_SWORD))
        fake.select(0)
        context.window(SIZES[0].first, SIZES[0].second, SIZES[0].third)
        context.command("menu skyLook you")
        waitFor(context, { "the pet has no head" }) { Cards.petHead(ScreenTextReader.tab) != null }
        val menus = listOf("menu" to { open(0) }, "inventory" to ::bag)
        for ((name, open) in menus) {
            open()
            val plain = "without pet and sword"
            val all = listOf(plain to "off off", "pet" to "on off", "sword" to "off on", "both" to "on on")
            val pictures = all.associate { (what, set) ->
                val (pet, over) = set.split(' ')
                context.command("menu previewPet $pet")
                context.command("menu previewOver $over")
                context.settle()
                what to ImageIO.read(context.takeScreenshot("preview-$name-${what.replace(' ', '-')}").toFile())
            }
            for (what in listOf("pet", "sword")) {
                val changed = differs(pictures.getValue(plain), pictures.getValue(what))
                check(changed > SEEN) { "$name: the $what changes $changed pixels" }
            }
            context.setScreen { null }
        }
        listOf("previewPet", "previewOver").forEach { context.command("menu $it reset") }
        fake.tab("Area: §bHub", "Profile: §aApple")
        fake.give(0, ItemStack.EMPTY)
    }

    private fun bag() {
        context.input.pressKey { it.keyInventory }
        waitFor(context, { "no inventory" }) { Minecraft.getInstance().gui.screen() is AbstractContainerScreen<*> }
        context.input.setCursorPos(1.0, 1.0)
        context.settle()
    }

    private fun differs(one: BufferedImage, other: BufferedImage) = (0 until one.height).sumOf { y ->
        (0 until one.width).count { x -> one.getRGB(x, y) != other.getRGB(x, y) }
    }

    private fun misses(look: String, size: String): List<String> {
        context.command("menu skyLook $look")
        return ROWS.filter { look in it.looks }.mapNotNull { row ->
            open(row.back)
            val found = runCatching { reach(row) }.getOrElse { "${it.message}" }
            fake.closeMenu()
            "$look at $size: ${row.kind} ${row.what} (${row.leads}): $found".takeIf { found != row.leads }
        }
    }

    private fun open(back: Int) {
        check(replay.show("menu", MENU, back)) { "not recorded" }
        context.input.setCursorPos(1.0, 1.0)
        context.settle()
    }

    /** Where the row leads: what a click took or sent. */
    private fun reach(row: Can): String = when (row.kind) {
        "slot", "right" -> {
            val slot = row.what.toInt()
            scrolled { isOn(slot) }
            pointed.at(slot, "the text") { row.leads in it.first() }
            press(if (row.kind == "right") InputConstants.MOUSE_BUTTON_RIGHT else InputConstants.MOUSE_BUTTON_LEFT)
            carried()
        }

        "yours" -> {
            scrolled { isOn(CHEST) }
            press(InputConstants.MOUSE_BUTTON_LEFT)
            if (carried() == "Bedrock") row.leads else "took '${carried()}'"
        }

        "command" -> {
            waitFor(context) { Dates.now() - sentAt > CALM_MS }
            sent.clear()
            var at: Pair<Double, Double>? = null
            scrolled { runCatching { at = Fits.find(context, row.what) }.isSuccess }
            at?.let { (x, y) -> context.input.setCursorPos(x, y) }
            context.settle()
            press(InputConstants.MOUSE_BUTTON_LEFT)
            sent.joinToString()
        }

        else -> {
            scrolled { runCatching { Fits.find(context, row.what) }.isSuccess }
            row.leads
        }
    }

    /** What has no room in the window is there after some turns of the wheel. */
    private fun scrolled(isThere: () -> Boolean) {
        repeat(TURNS) {
            if (isThere()) return
            context.input.scroll(-1.0)
            context.settle()
        }
        error("not there")
    }

    /** Puts the mouse on [slot]; false when that is out of sight. */
    private fun isOn(slot: Int): Boolean {
        if (slots()[slot].x < OUT) return false
        context.hover(slot)
        return context.on { (it.gui.screen() as MenuSizeAccessor).`geode$pointed`()?.index } == slot
    }

    private fun press(button: Int) {
        context.input.pressMouse(button)
        context.settle()
    }

    private fun slots() = (context.on { it.gui.screen() } as AbstractContainerScreen<*>).menu.slots

    private fun carried() = context.on { game ->
        game.player!!
            .containerMenu.carried
            .let { if (it.isEmpty) "" else it.plainName }
    }

    private companion object {
        const val MENU = "SkyBlock Menu"
        val LOOKS = listOf("you", "map", "list", "chest")
        val SIZES = listOf(Triple(1920, 1056, 3), Triple(2576, 1440, 6))

        /** Too narrow for four columns. */
        val NARROW = Triple(1300, 1056, 3)
        val PICTURES = SIZES +
            listOf(Triple(1920, 1056, 4), Triple(2576, 1440, 3), Triple(960, 720, 3), Triple(1920, 1440, 6))
        val ROWS = recorded("skyblock-menu.tsv").filter { !it.startsWith("#") }.map { line ->
            val (kind, what, leads, looks, back) = line.split('\t')
            Can(kind, what, leads, looks.split(' '), back.toInt())
        }

        const val PETS = 30

        /** The first of each group in the list; the title of the third has a letter that goes below its line. */
        val GROUPS = listOf(13, 25, 20, 47)
        const val PROGRESS = 20
        val STATS = listOf("Speed", "Strength", "Defense", "Crit Damage", "Crit Chance", "Health", "Intelligence")

        /** Skills and Recipes, the ends of the list beside you, and how many lines are between them. */
        const val FIRST_LINE = 19
        const val LAST_LINE = 21
        const val LINES = 5

        /** What a line of a list takes with its gap, and what a line of text takes at least with its gap. */
        const val PITCH = 22
        const val STEP = 10

        /** Places are known in whole pixels of the game. */
        const val ROUNDED = 1.0
        const val NEAR = 2.0
        const val APART = 4.0
        const val EDGE = 7

        /** So much brighter than the card is a letter or an edge. */
        const val BRIGHT = 25

        /** So many pixels are a pet or the end of a sword, and not a cloud behind the frame. */
        const val SEEN = 100

        /** The first of your own slots. */
        const val CHEST = 54

        /** Slots that you cannot see are far away from the menu. */
        const val OUT = -500
        const val TURNS = 30

        /** A bit more than `Chats` waits between two lines. */
        const val CALM_MS = 260
    }
}
