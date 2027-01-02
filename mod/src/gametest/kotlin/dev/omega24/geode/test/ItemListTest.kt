package dev.omega24.geode.test

import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.rei.Rei
import io.netty.channel.Channel
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInboundHandlerAdapter
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry
import me.shedaniel.rei.api.common.plugins.PluginManager
import me.shedaniel.rei.api.common.registry.ReloadStage
import me.shedaniel.rei.impl.client.REIRuntimeImpl
import me.shedaniel.rei.impl.client.gui.ScreenOverlayImpl
import me.shedaniel.rei.impl.client.gui.widget.entrylist.EntryListStackEntry
import me.shedaniel.rei.impl.client.gui.widget.entrylist.PaginatedEntryListWidget
import me.shedaniel.rei.impl.common.plugins.PluginManagerImpl
import me.shedaniel.rei.impl.common.plugins.ReloadManagerImpl
import me.shedaniel.rei.plugin.client.runtime.PluginStageExecutionWatcher
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.Minecraft
import net.minecraft.network.Connection
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl

/** The item list after a change of the server while it loads, and the wheel over it. */
class ItemListTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        writeItemData()
        context.window(1920, 1056, 3)
        context.worldBuilder().create().use { world ->
            FakeSkyBlock(context, world).sidebar(" §7⏣ §bVillage", PURSE, BITS)
            listOf("recipes off", "recipes on").forEach(context::command)
            waitFor(context, { "no items" }) { SkyItems.catalog != null && isWhole() }
            wheel(context)
            serverChange(context, world)
        }
    }

    private fun serverChange(context: ClientGameTestContext, world: TestSingleplayerContext) {
        context.on { dropRecipes(it.connection!!.connection) }
        var tries = 0
        do {
            check(tries++ < TRIES) { "the reload was never cut off" }
            context.on { Rei.reload() }
            while (!isAtEnd() && ReloadManagerImpl.countRunningReloadTasks() > 0) Thread.sleep(1)
            world.server.runOnServer<RuntimeException> { it.playerList.players.first().connection.switchToConfig() }
            waitFor(context, { "still in the world" }) { isBetween() }
            waitFor(context, { "the reload goes on without a world" }) { ReloadManagerImpl.countRunningReloadTasks() == 0 }
            val isCut = context.on { notice().isNotEmpty() }
            println("ITEMLIST try $tries cut $isCut, flag ${context.on { PluginManager.areAnyReloading() }}")
            world.server.runOnServer<RuntimeException> { server ->
                server.connection.connections
                    .firstNotNullOf { it.packetListener as? ServerConfigurationPacketListenerImpl }
                    .returnToWorld()
            }
            waitFor(context, { "not back in the world" }) { !isBetween() }
        } while (!isCut)
        context.settle()
        open(context)
        context.shot("list-after-server-change")
        waitFor(context, { "the list says for good: ${notice()}, flag ${PluginManager.areAnyReloading()}" }) { isWhole() }
        context.settle()
        context.shot("list-after-reload")
        context.setScreen { null }
    }

    private fun isBetween() = Minecraft.getInstance().let { it.level == null || it.player == null }

    private fun wheel(context: ClientGameTestContext) {
        context.command("recipes off")
        waitFor(context, { "no vanilla items" }) { isWhole() && EntryRegistry.getInstance().size() > 1000 }
        open(context)
        waitFor(context, { "one page only" }) { list().totalPages > 9 }
        for ((name, at) in listOf("items" to 0.5, "number" to 0.03, "bottom" to 0.93)) {
            for (steps in listOf(List(1) { -1.0 }, List(4) { -0.25 }, List(20) { -0.05 }, List(1) { -3.0 }, List(6) { -1.0 })) {
                val (x, y) = context.on {
                    list().page = 0
                    val card = ScreenOverlayImpl.getInstance().bounds
                    card.centerX * 3.0 to (card.y + card.height * at) * 3.0
                }
                context.input.setCursorPos(x, y)
                context.waitTicks(3)
                steps.forEach { context.input.scroll(it) }
                context.waitTicks(2)
                println("ITEMLIST wheel $name ${steps.size} x ${steps[0]}: page ${context.on { list().page }} of ${context.on { list().totalPages }}")
            }
        }
        context.setScreen { null }
        context.command("recipes on")
        waitFor(context, { "no items" }) { SkyItems.catalog != null && isWhole() }
        open(context)
        var most = 0
        TallTooltip.seen = { most = maxOf(most, it.most) }
        for (i in 0 until context.on { items().size }) {
            val at = context.on { items()[i].bounds }
            most = 0
            context.input.setCursorPos(at.centerX * 3.0, at.centerY * 3.0)
            context.waitTicks(3)
            if (most > 0) println("ITEMLIST tall ${context.on { items()[i].currentEntry.asFormattedText().string }}: $most")
        }
        TallTooltip.seen = null
        context.setScreen { null }
    }

    private fun items() = list().children().filterIsInstance<EntryListStackEntry>().filter { !it.currentEntry.isEmpty }

    private fun list() = ScreenOverlayImpl.getEntryListWidget() as PaginatedEntryListWidget

    private fun open(context: ClientGameTestContext) {
        context.input.pressKey { it.keyInventory }
        context.settle()
    }

    private fun isAtEnd() = (PluginManager.getClientInstance() as PluginManagerImpl<*>).let {
        it.isReloading && ReloadStage.END in it.observedStages
    }

    private fun isWhole() = ReloadManagerImpl.countRunningReloadTasks() == 0 && notice().isEmpty() &&
        EntryRegistry.getInstance().size() > 0

    private fun notice() = REIRuntimeImpl
        .getInstance()
        .hintProviders
        .filterIsInstance<PluginStageExecutionWatcher>()
        .flatMap { it.notVisited() }

    /** Hypixel sends no recipes, and REI would start anew with those of a world here. */
    private fun dropRecipes(connection: Connection) {
        val channel = Connection::class.java
            .getDeclaredField("channel")
            .apply { isAccessible = true }
            .get(connection) as Channel
        channel.pipeline().addBefore(
            "packet_handler",
            "geode_no_recipes",
            object : ChannelInboundHandlerAdapter() {
                override fun channelRead(at: ChannelHandlerContext, packet: Any) {
                    if (packet !is ClientboundUpdateRecipesPacket) super.channelRead(at, packet)
                }
            },
        )
    }
}

private const val TRIES = 5
