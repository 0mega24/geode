package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.KeepMenuUntilLoaded
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.OneActionPerPress
import dev.omega24.geode.ui.SettingsScreen
import io.netty.channel.Channel
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelOutboundHandlerAdapter
import io.netty.channel.ChannelPromise
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.DeathScreen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.network.Connection
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket
import net.minecraft.util.Util
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.concurrent.CopyOnWriteArrayList

/** Counts the pictures without any screen, from now until it is closed. */
class Frames(private val context: ClientGameTestContext) : AutoCloseable {
    private val scope = Scope("frames")
    private var all = 0
    private var empty = 0

    init {
        context.on { game ->
            with(scope) {
                GameEvents.hud.listen {
                    all++
                    if (game.gui.screen() == null) empty++
                }
            }
        }
    }

    fun check(what: String) {
        println("FRAMES $what: $empty of $all without a screen")
        check(all > 0) { "$what: no picture was drawn" }
        check(empty == 0) { "$what: $empty of $all pictures without a screen" }
    }

    override fun close() = context.on { scope.stop() }
}

/** A command from an open menu: Hypixel closes that menu, opens the next one and fills it later. */
class OpeningTest : FabricClientGameTest {
    /** What the server hears about menus. */
    private val heard = CopyOnWriteArrayList<String>()
    private var sentAt = 0L

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §aYour Island", PURSE, BITS)
            fake.chat("§aYou are playing on profile: §eCoconut§b (Co-op)")
            context.on { spy(it.connection!!.connection) }

            pages(context, fake)
            follows(context, fake)
            closes(context, fake)
            leaves(context, fake)
            carries(context, fake)
            otherScreen(context, fake)
            inventory(context, fake)

            // The server closes the menu of who dies, and the screen of death stays.
            ask(context, fake)
            fake.wait = 0
            fake.closeMenu()
            world.server.runCommand("kill @p")
            waitFor(context, { "dead, and you see ${context.screen()}" }) {
                Minecraft.getInstance().gui.screen() is DeathScreen
            }
            answered(context)
            check(context.on { it.gui.screen() } is DeathScreen) { "dead, and you see ${context.screen()}" }
            check(heard.isEmpty()) { "dead, and the server heard $heard" }
            context.on { it.player!!.respawn() }
            waitFor(context, { "you are still dead" }) { Minecraft.getInstance().player!!.isAlive }
            context.setScreen { null }
        }
    }

    /** From page to page, in the times of Hypixel. */
    private fun pages(context: ClientGameTestContext, fake: FakeSkyBlock) {
        for (page in PAGES) {
            ask(context, fake, page.from)
            Frames(context).use {
                context.waitTicks(page.answers / TICK)
                if (page.opens > 0) {
                    fake.wait = 0
                    fake.closeMenu()
                    context.waitTick()
                }
                fake.lateMenu(page.to, items("b"), (page.fills + TICK - 1) / TICK) {}
                it.check("${page.from} to ${page.to}")
            }
            check(context.on { Menus.title } == page.to) { "it shows ${context.screen()}, not ${page.to}" }
            check(heard.isEmpty()) { "from ${page.from} to ${page.to} the server heard $heard" }
        }
    }

    /** Each menu of ours that sends commands, and one of our screens that lies over a menu. */
    private fun follows(context: ClientGameTestContext, fake: FakeSkyBlock) {
        for (title in listOf("SkyBlock Menu", "Wardrobe (1/2)", "Loadouts", "Storage", "Ender Chest (1/9)")) {
            ask(context, fake, title)
            // A second press at once is not a second command.
            check(!context.on { send() }) { "two commands at once" }
            // The game asks the display for it when a screen opens, and a hidden display knows nothing of a test.
            context.on { it.mouseHandler.resyncMousePosition() }
            val mouse = context.mouse()
            follow(context, fake, title)
            context.mouse().let { check(it == mouse) { "$title: the mouse went from $mouse to $it" } }
        }
        ask(context, fake) { it.gui.setScreen(SettingsScreen()) }
        follow(context, fake, "our own screen")
        // Without a menu the server closes nothing, or says it all the same.
        context.setScreen { null }
        context.settle()
        context.on { it.gui.setScreen(InventoryScreen(it.player!!)) }
        send(context)
        follow(context, fake, "the inventory")
        check(heard.isEmpty()) { "between two menus the server heard $heard" }
        context.setScreen { null }
    }

    private fun follow(context: ClientGameTestContext, fake: FakeSkyBlock, from: String) = Frames(context).use {
        fake.lateMenu("Your Bags", items("b"), 3) {}
        it.check("from $from")
        check(context.on { Menus.title } == "Your Bags") { "$from: it shows ${context.screen()}" }
    }

    /** A warp: the menu closes and nothing follows. */
    private fun closes(context: ClientGameTestContext, fake: FakeSkyBlock) {
        ask(context, fake)
        fake.wait = 0
        fake.closeMenu()
        var ticks = 0
        waitFor(context, { "after a warp the menu stays" }) {
            ticks++ > 0 && Minecraft.getInstance().gui.screen() == null
        }
        check(ticks <= HOLDS) { "after a warp the menu stayed for $ticks ticks" }
        // Nobody asked for it: it closes at once.
        fake.wait = 3
        open(context, fake, "SkyBlock Menu")
        answered(context)
        fake.wait = 0
        fake.closeMenu()
        context.waitTick()
        check(context.on { it.gui.screen() } == null) { "the server closed it, and you see ${context.screen()}" }
        check(heard.isEmpty()) { "the server closed the menu, and heard $heard" }
    }

    /** Escape and the inventory key while the old menu waits: it goes at once, and the next one does not suffer. */
    private fun leaves(context: ClientGameTestContext, fake: FakeSkyBlock) {
        for (key in listOf(InputConstants.KEY_ESCAPE, InputConstants.KEY_E)) {
            ask(context, fake)
            fake.wait = 0
            fake.closeMenu()
            context.waitTick()
            check(context.on { it.gui.screen() } is AbstractContainerScreen<*>) { "the old menu did not wait" }
            context.on { game ->
                val slot = (game.gui.screen() as AbstractContainerScreen<*>).menu.slots.first { !it.item.isEmpty }
                OneActionPerPress.begin()
                Menus.click(slot.index)
                OneActionPerPress.end()
            }
            context.input.pressKey(key)
            check(context.on { it.gui.screen() } == null) { "you left, and still see ${context.screen()}" }
            fake.lateMenu("Your Bags", items("b"), 3) {}
            check(heard.isEmpty()) { "the menu was closed already, and the server heard $heard" }
            check(context.on { it.player!!.containerMenu is ChestMenu && Menus.title == "Your Bags" }) {
                "the next menu does not work: ${context.screen()}"
            }
        }
        // Once the next one is there it is that one which you leave.
        ask(context, fake)
        fake.lateMenu("Your Bags", emptyMap(), 1) {}
        context.input.pressKey(InputConstants.KEY_ESCAPE)
        context.settle()
        check(heard.size == 1 && context.on { it.gui.screen() } == null) { "$heard, ${context.screen()}" }
    }

    /** What you hold when the server closes the menu comes back once, and is never in two places. */
    private fun carries(context: ClientGameTestContext, fake: FakeSkyBlock) {
        ask(context, fake)
        context.on {
            OneActionPerPress.begin()
            Menus.click(HELD)
            OneActionPerPress.end()
        }
        context.settle()

        fun held() = context.on { game ->
            val mouse = (game.gui.screen() as? AbstractContainerScreen<*>)?.menu?.carried ?: ItemStack.EMPTY
            val own = game.player!!.inventory
            (0 until 36)
                .map(own::getItem)
                .plus(mouse)
                .filter { it.`is`(Items.DIAMOND) }
                .sumOf { it.count }
        }
        check(held() == 7) { "the mouse holds ${held()} diamonds" }
        val seen = ArrayList<Int>()
        Frames(context).use {
            fake.lateMenu("Your Bags", items("b"), 3) { seen += held() }
            it.check("with an item on the mouse")
        }
        check(seen.all { it <= 7 } && seen.last() == 7) { "you saw $seen diamonds" }
        fake.closeMenu()
        context.settle()
    }

    /** What you open while the old menu waits is not closed in its place. */
    private fun otherScreen(context: ClientGameTestContext, fake: FakeSkyBlock) {
        ask(context, fake)
        fake.wait = 0
        fake.closeMenu()
        context.waitTick()
        context.setScreen(::SettingsScreen)
        answered(context)
        check(context.on { it.gui.screen() } is SettingsScreen) { "the settings became ${context.screen()}" }
        context.setScreen { null }
    }

    /** The same for the inventory, when the old one went without a word to the server: a menu, and a screen of ours. */
    private fun inventory(context: ClientGameTestContext, fake: FakeSkyBlock) {
        for (before in listOf("a menu", "no menu")) {
            ask(context, fake) {
                if (before == "no menu") {
                    it.player!!.closeContainer()
                    it.gui.setScreen(SettingsScreen())
                }
            }
            fake.wait = 0
            fake.closeMenu()
            context.waitTick()
            check(context.on { it.gui.screen() } != null) { "$before: the old screen did not wait" }
            context.setScreen { null }
            context.input.pressKey { it.keyInventory }
            answered(context)
            check(context.on { (it.gui.screen() as? AbstractContainerScreen<*>)?.menu === it.player!!.inventoryMenu }) {
                "$before, then the inventory, and you see ${context.screen()}"
            }
            context.setScreen { null }
        }
    }

    /** Opens a menu, and sends a command from there. */
    private fun ask(
        context: ClientGameTestContext,
        fake: FakeSkyBlock,
        title: String = "SkyBlock Menu",
        before: (Minecraft) -> Unit = {},
    ) {
        open(context, fake, title)
        context.on { before(it) }
        heard.clear()
        send(context)
        context.settle()
    }

    private fun open(context: ClientGameTestContext, fake: FakeSkyBlock, title: String) {
        fake.wait = 3
        fake.menu(title, items("a"))
        waitFor(context, { "$title did not open" }) { Menus.title == title }
    }

    /** From now on a menu that the server closes has nothing to do with the command. */
    private fun answered(context: ClientGameTestContext) =
        waitFor(context, { "the clock stands still" }) { Util.getMillis() - sentAt > ANSWERED }

    /** As soon as Geode lets it go: two commands need some time between them. */
    private fun send(context: ClientGameTestContext) {
        waitFor(context, { "the command was not sent" }) { send() }
        sentAt = context.on { Util.getMillis() }
    }

    private fun send(): Boolean {
        OneActionPerPress.begin()
        return Chats.send("/me hi").also { OneActionPerPress.end() }
    }

    private fun items(name: String) = (0 until 54).associateWith {
        if (it == HELD) ItemStack(Items.DIAMOND, 7) else FakeSkyBlock.item(Items.PAPER, "", "$name $it")
    }

    private fun spy(connection: Connection) {
        val channel = Connection::class.java
            .getDeclaredField("channel")
            .apply { isAccessible = true }
            .get(connection) as Channel
        channel.pipeline().addBefore(
            "packet_handler",
            "geode_spy",
            object : ChannelOutboundHandlerAdapter() {
                override fun write(at: ChannelHandlerContext, packet: Any, promise: ChannelPromise) {
                    if (packet is ServerboundContainerClosePacket) heard += "close ${packet.containerId}"
                    if (packet is ServerboundContainerClickPacket) heard += "click ${packet.containerId()}"
                    super.write(at, packet, promise)
                }
            },
        )
    }

    private fun ClientGameTestContext.mouse() = on { it.mouseHandler.xpos() to it.mouseHandler.ypos() }

    private fun ClientGameTestContext.screen() = on {
        it.gui.screen()?.let { "${it.javaClass.simpleName} ${it.title.string}" }
    }

    /**
     * The server [answers] after so many milliseconds. It closes [from] and [opens] [to] later, and [to] has its items
     * after [fills].
     */
    private class Page(val from: String, val to: String, val opens: Int, val fills: Int, val answers: Int = 0)

    private companion object {
        const val HELD = 20
        const val TICK = 50

        /** In milliseconds. */
        const val ANSWERED = KeepMenuUntilLoaded.ANSWER_MS + 100L

        /** So many ticks at most an old menu waits for a next one, with the way of the packet. */
        const val HOLDS = 5

        /**
         * Recorded on 29 December 2026: each time that the server closed one page and opened the next. The player left the
         * third before it had its items, so that one has the longest time of the others. The last is made up: a slow moment.
         */
        val PAGES = listOf(
            Page("Storage", "Ender Chest (4/9)", opens = 0, fills = 231),
            Page("Storage", "Ender Chest (5/9)", opens = 0, fills = 211),
            Page("Ender Chest (5/9)", "Ender Chest (4/9)", opens = 8, fills = 231),
            Page("Storage", "Ender Chest (3/9)", opens = 0, fills = 214),
            Page("Ender Chest (3/9)", "Ender Chest (4/9)", opens = 8, fills = 231, answers = 800),
        )
    }
}
