package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Press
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
        context.runOnClient<RuntimeException> { game ->
            with(scope) {
                Incoming.hud.listen {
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

    override fun close() = context.runOnClient<RuntimeException> { scope.stop() }
}

/**
 * A command from an open menu: Hypixel closes that menu, opens the next one in the same moment and fills it about 140 ms
 * later. So it was in all 14 changes of page that were recorded.
 */
class OpeningTest : FabricClientGameTest {
    /** What the server hears about menus. */
    private val heard = CopyOnWriteArrayList<String>()

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §aYour Island", PURSE, BITS)
            fake.chat("§aYou are playing on profile: §eCoconut§b (Co-op)")
            context.waitTicks(3)
            context.runOnClient<RuntimeException> { spy(it.connection!!.connection) }

            follows(context, fake)
            closes(context, fake)
            leaves(context, fake)
            carries(context, fake)
            otherScreen(context, fake)

            // The server closes the menu of who dies, and the screen of death stays.
            ask(context, fake)
            fake.wait = 0
            fake.closeMenu()
            world.server.runCommand("kill @p")
            context.waitTicks(8)
            check(context.on { it.gui.screen() } is DeathScreen) { "dead, and you see ${context.screen()}" }
            check(heard.isEmpty()) { "dead, and the server heard $heard" }
            context.runOnClient<RuntimeException> { it.player!!.respawn() }
            context.waitTicks(10)
            context.setScreen { null }
        }
    }

    /** Each menu of ours that sends commands, and one of our screens that lies over a menu. */
    private fun follows(context: ClientGameTestContext, fake: FakeSkyBlock) {
        for (title in listOf("SkyBlock Menu", "Wardrobe (1/2)", "Loadouts", "Storage", "Ender Chest (1/9)")) {
            ask(context, fake, title)
            context.input.setCursorPos(700.0, 300.0)
            val mouse = context.on { it.mouseHandler.xpos() to it.mouseHandler.ypos() }
            // A second press at once is not a second command.
            check(!context.on { send() }) { "two commands at once" }
            follow(context, fake, title)
            check(context.on { it.mouseHandler.xpos() to it.mouseHandler.ypos() } == mouse) { "$title: the mouse moved" }
        }
        ask(context, fake) { it.gui.setScreen(SettingsScreen()) }
        follow(context, fake, "our own screen")
        // Without a menu the server closes nothing, or says it all the same.
        context.setScreen { null }
        context.waitTicks(3)
        context.runOnClient<RuntimeException> { it.gui.setScreen(InventoryScreen(it.player!!)) }
        Thread.sleep(PAUSE)
        check(context.on { send() })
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
        context.waitTicks(4)
        check(context.on { it.gui.screen() } == null) { "after a warp you still see ${context.screen()}" }
        // Nobody asked for it: it closes at once.
        fake.wait = 3
        fake.menu("SkyBlock Menu", items("a"))
        context.waitTicks(12)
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
            context.runOnClient<RuntimeException> { game ->
                val slot = (game.gui.screen() as AbstractContainerScreen<*>).menu.slots.first { !it.item.isEmpty }
                Press.begin()
                Menus.click(slot.index)
                Press.end()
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
        context.waitTicks(3)
        check(heard.size == 1 && context.on { it.gui.screen() } == null) { "$heard, ${context.screen()}" }
    }

    /** What you hold when the server closes the menu comes back once, and is never in two places. */
    private fun carries(context: ClientGameTestContext, fake: FakeSkyBlock) {
        ask(context, fake)
        context.runOnClient<RuntimeException> {
            Press.begin()
            Menus.click(HELD)
            Press.end()
        }
        context.waitTicks(3)

        fun held() = context.on { game ->
            val mouse = (game.gui.screen() as? AbstractContainerScreen<*>)?.menu?.carried ?: ItemStack.EMPTY
            val own = game.player!!.inventory
            (0 until 36).map(own::getItem).plus(mouse).filter { it.`is`(Items.DIAMOND) }.sumOf { it.count }
        }
        check(held() == 7) { "the mouse holds ${held()} diamonds" }
        val seen = ArrayList<Int>()
        Frames(context).use {
            fake.lateMenu("Your Bags", items("b"), 3) { seen += held() }
            it.check("with an item on the mouse")
        }
        check(seen.all { it <= 7 } && seen.last() == 7) { "you saw $seen diamonds" }
        fake.closeMenu()
        context.waitTicks(3)
    }

    /** What you open while the old menu waits is not closed in its place. */
    private fun otherScreen(context: ClientGameTestContext, fake: FakeSkyBlock) {
        ask(context, fake)
        fake.wait = 0
        fake.closeMenu()
        context.waitTick()
        context.setScreen(::SettingsScreen)
        context.waitTicks(6)
        check(context.on { it.gui.screen() } is SettingsScreen) { "the settings became ${context.screen()}" }
        context.setScreen { null }
    }

    /** Opens a menu, and sends a command from there. */
    private fun ask(
        context: ClientGameTestContext,
        fake: FakeSkyBlock,
        title: String = "SkyBlock Menu",
        before: (Minecraft) -> Unit = {},
    ) {
        fake.wait = 3
        fake.menu(title, items("a"))
        context.waitTicks(12)
        context.runOnClient<RuntimeException> { before(it) }
        Thread.sleep(PAUSE)
        heard.clear()
        check(context.on { send() }) { "the command was not sent" }
        context.waitTicks(2)
    }

    private fun send(): Boolean {
        Press.begin()
        return Chats.send("/me hi").also { Press.end() }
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

    private fun ClientGameTestContext.screen() = on { it.gui.screen()?.let { "${it.javaClass.simpleName} ${it.title.string}" } }

    private fun <T> ClientGameTestContext.on(run: (Minecraft) -> T): T = computeOnClient<T, RuntimeException> { run(it) }

    private companion object {
        const val HELD = 20

        /** More than the least time between two commands. */
        const val PAUSE = 300L
    }
}
