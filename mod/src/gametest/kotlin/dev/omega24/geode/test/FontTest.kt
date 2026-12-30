package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Letters
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry
import me.shedaniel.rei.api.common.plugins.PluginManager
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.CloudStatus
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.world.item.Items
import java.awt.image.BufferedImage
import java.nio.ByteBuffer
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import javax.imageio.ImageIO
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.outputStream
import kotlin.io.path.writeText
import kotlin.math.abs

/** The letters change while a menu is open, and nothing but the two fonts is ever on the screen. */
class FontTest : FabricClientGameTest {
    /** Every letter of the picture, in the large and the small font, on one colour: the same in every start. */
    private class Sheet : Screen(Component.literal("Letters")) {
        override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partial: Float) =
            graphics.fill(0, 0, width, height, -0xdfdfe0)

        override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partial: Float) {
            super.extractRenderState(graphics, mouseX, mouseY, partial)
            LINES.forEachIndexed { i, line ->
                graphics.text(font, Component.literal(line), 10, 10 + i * 12, -1, true)
                val small = Component.literal(line).withStyle { it.withFont(ChatBox.SMALL) }
                graphics.text(font, small, 10, 90 + i * 12, -1, false)
                graphics.text(font, Component.literal("§l$line"), 10, 170 + i * 12, -0x5600, true)
            }
        }
    }

    private lateinit var context: ClientGameTestContext

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        this.context = context
        writeItemData()
        context.input.resizeWindow(1920, 1056)
        context.runOnClient<RuntimeException> {
            it.options.guiScale().set(3)
            it.options.cloudStatus().set(CloudStatus.OFF)
            it.options.showAutosaveIndicator().set(false)
            it.options.glintStrength().set(0.0)
        }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bVillage", "Purse: §6336,742")
            context.runOnClient<RuntimeException> {
                Commands.run("recipes off")
                Commands.run("recipes on")
            }
            waitFor(context) { SkyItems.catalog != null }
            context.waitTicks(5)
            waitFor(context) { !PluginManager.areAnyReloading() && EntryRegistry.getInstance().size() > 0 }
            // Only the letters may move in the pictures.
            listOf("gamerule advance_time false", "time set noon", "tick freeze").forEach(world.server::runCommand)
            context.setScreen { Sheet() }
            context.input.setCursorPos(5.0, 5.0)
            live("sheet")
            context.setScreen { null }
            val lore =
                arrayOf("§7Mining Speed: §a+1,960", "", "§6Ability: Pickobulus §e§lRIGHT CLICK", "§8Cooldown: 110s")
            fake.menu("Heart of the Mountain", mapOf(13 to item(Items.PRISMARINE_SHARD, "DRILL", "§6Drill", *lore)))
            context.waitTicks(5)
            context.hover(13)
            most = 12
            live("menu")
            context.setScreen { null }
            context.input.pressKey { it.keyInventory }
            context.waitTicks(5)
            // The first item of the list. The figure at the left never stands still.
            context.input.setCursorPos(1430.0, 118.0)
            from = 800
            live("list")
            from = 0
            context.setScreen { null }
            fake.menu("Heart of the Mountain", emptyMap())
            unicode()
            most = 0
            context.setScreen { Sheet() }
            reloads()
            otherPack()
            println("FONT all is well")
        }
    }

    /** Only what is right of this counts. */
    private var from = 0

    private fun picture(name: String): BufferedImage =
        ImageIO.read(context.takeScreenshot("font-$name").toFile()).let {
            it.getSubimage(from, 0, it.width - from, it.height)
        }

    private fun BufferedImage.hash(): String {
        val pixels = getRGB(0, 0, width, height, null, 0, width)
        val bytes = ByteBuffer.allocate(pixels.size * 4).also { it.asIntBuffer().put(pixels) }.array()
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)).take(16)
    }

    /** How far the light of the sky may move between two pictures; letters differ by much more. */
    private var most = 0

    /** How many pixels differ. */
    private fun BufferedImage.off(other: BufferedImage): Int {
        val (one, two) = listOf(this, other).map { it.getRGB(0, 0, width, height, null, 0, width) }
        return one.indices.count { i ->
            listOf(16, 8, 0).any { abs((one[i] shr it and 255) - (two[i] shr it and 255)) > most }
        }
    }

    private fun BufferedImage.isLike(other: BufferedImage) = off(other) == 0

    /** The same letters, but the texture may have them in another order, which moves some pixels at their edges. */
    private fun BufferedImage.hasLettersOf(other: BufferedImage) = off(other) < EDGES

    private fun widths() = context.computeOnClient<List<Int>, RuntimeException> { game ->
        LINES.flatMap { line -> line.map { game.font.width("$it") } }
    }

    private fun run(line: String) = context.runOnClient<RuntimeException> { Commands.run(line) }

    /** Off and on, twice. Each picture on the way is one of the two, and there is no way back. */
    private fun live(name: String) {
        val first = still("$name-first")
        val wide = widths()
        val off = change("$name-off", first) { switch(false) }
        check(widths() == wide) { "$name: other letters need other room" }
        // The game puts letters into its texture in the order in which it meets them, and rounds their edges by the
        // place there. Each picture began with an empty texture, but other texts of the HUD may have come first.
        val on = change("$name-on", off) { switch(true) }
        val offAgain = change("$name-off-again", on) { switch(false) }
        val onAgain = change("$name-on-again", offAgain) { switch(true) }
        check(offAgain.off(off) < ROUNDED) { "$name: off again is another picture than off" }
        check(onAgain.off(on) < ROUNDED) { "$name: on again is another picture than on" }
        println("FONT $name first ${first.hash()} on ${on.hash()} off ${off.hash()}")
    }

    /** The sky, a note of the game or a figure may move; the letters are compared when nothing does. */
    private fun still(name: String): BufferedImage {
        var last = picture(name)
        waitUntil {
            context.waitTicks(20)
            val before = last
            last = picture(name)
            last.isLike(before)
        }
        return last
    }

    private fun switch(on: Boolean) {
        run("font ${if (on) "on" else "off"}")
        check(Modules.isRunning("font") == on)
    }

    private fun change(name: String, from: BufferedImage, change: () -> Unit): BufferedImage {
        change()
        val seen = mutableListOf<BufferedImage>()
        val end = System.nanoTime() + 20_000_000_000
        // The font comes by the clock and not by ticks; every frame until then and some after it are looked at.
        while (seen.count { !it.isLike(from) } < 5) {
            check(System.nanoTime() < end) { "$name: the letters did not change" }
            seen += picture("$name-turns")
            context.waitTick()
        }
        check(seen.dropWhile { it.isLike(from) }.all { it.isLike(seen.last()) }) { "$name: a wrong frame on the way" }
        return seen.last()
    }

    /** An option of the game that takes other letters at once, too. */
    private fun unicode() {
        fun force(on: Boolean) = context.runOnClient<RuntimeException> { it.options.forceUnicodeFont().set(on) }
        val before = still("unicode-before")
        val narrow = change("unicode-on", before) { force(true) }
        change("unicode-off", narrow) { force(false) }
    }

    private fun overlay() = context.computeOnClient<Boolean, RuntimeException> { it.gui.overlay() != null }

    /** F3 and T. */
    private fun reload() {
        context.input.holdKey(InputConstants.KEY_F3)
        context.input.pressKey(InputConstants.KEY_T)
        context.input.releaseKey(InputConstants.KEY_F3)
        context.waitTicks(2)
        check(overlay()) { "F3 and T did nothing" }
        waitUntil { !overlay() }
        context.waitTicks(5)
    }

    /** Like [waitFor], for what the client thread cannot answer by itself. */
    private fun waitUntil(done: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!done()) {
            check(System.nanoTime() < end) { "nothing changed in 20 seconds" }
            context.waitTick()
        }
    }

    private fun reloads() {
        val on = still("reload-on")
        reload()
        check(picture("reload-on-after").hasLettersOf(on)) { "a reload changed the smooth letters" }
        run("font off")
        waitUntil { !picture("reload-off").hasLettersOf(on) }
        val off = picture("reload-off")
        reload()
        check(picture("reload-off-after").hasLettersOf(off)) { "a reload changed the letters of the game" }
        context.runOnClient<RuntimeException> { Letters.draw = { error("cannot draw") } }
        context.waitTick()
        Thread.sleep(500)
        context.waitTicks(5)
        check(picture("reload-broken").hasLettersOf(off)) { "without a drawing the letters are not those of the game" }
        // Faster than one load of the fonts: the last word counts.
        listOf("on", "off", "on", "off", "on").forEach {
            run("font $it")
            context.waitTick()
        }
        waitUntil { picture("reload-fast").hasLettersOf(on) }
        Thread.sleep(500)
        context.waitTicks(5)
        check(picture("reload-fast").hasLettersOf(on)) { "the letters are not those of the switch" }
    }

    /** A resource pack of the player with its own letters wins, whatever the switch says. */
    @OptIn(ExperimentalPathApi::class)
    private fun otherPack() {
        val folder = context.computeOnClient<Path, RuntimeException> { it.resourcePackDirectory }
        val pack = folder.resolve("font-test")
        val file = pack.resolve("assets/minecraft/textures/font/ascii.png")
        file.parent.createDirectories()
        pack.resolve("pack.mcmeta").writeText("""{"pack":{"description":"","min_format":97,"max_format":999}}""")
        val blocks = BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until 128) for (x in 0 until 128) if (x % 8 in 1..4 && y % 8 in 1..5) blocks.setRGB(x, y, -1)
        file.outputStream().use { ImageIO.write(blocks, "png", it) }
        try {
            select("file/font-test", true)
            reload()
            val on = picture("pack-on")
            run("font off")
            context.waitTick()
            Thread.sleep(500)
            context.waitTicks(5)
            check(picture("pack-off").hasLettersOf(on)) { "the letters of the pack did not win" }
            run("font on")
        } finally {
            select("file/font-test", false)
            pack.deleteRecursively()
            reload()
        }
    }

    private fun select(pack: String, on: Boolean) = context.runOnClient<RuntimeException> { game ->
        val packs = game.resourcePackRepository
        packs.reload()
        check(if (on) packs.addPack(pack) else packs.removePack(pack)) { "no pack $pack in ${packs.availableIds}" }
    }

    private companion object {
        const val EDGES = 400

        /** Less than one letter. */
        const val ROUNDED = 30
        val LINES = (' '..'~').joinToString("").chunked(32) + "▏░▒▓│┤╡╢╖╕╣║╗╝╜╛┐└┴┬├─┼ ±≥≤÷≈°√ Ünïcödé Привет"
    }
}
