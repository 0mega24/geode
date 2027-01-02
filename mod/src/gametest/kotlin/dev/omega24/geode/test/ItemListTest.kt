package dev.omega24.geode.test

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.hud.RecipeViewer
import dev.omega24.geode.rei.Rei
import io.netty.channel.Channel
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInboundHandlerAdapter
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry
import me.shedaniel.rei.api.common.plugins.PluginManager
import me.shedaniel.rei.api.common.registry.ReloadStage
import me.shedaniel.rei.impl.client.REIRuntimeImpl
import me.shedaniel.rei.impl.client.gui.ScreenOverlayImpl
import me.shedaniel.rei.impl.client.gui.widget.entrylist.PaginatedEntryListWidget
import me.shedaniel.rei.impl.common.plugins.PluginManagerImpl
import me.shedaniel.rei.impl.common.plugins.ReloadManagerImpl
import me.shedaniel.rei.plugin.client.runtime.PluginStageExecutionWatcher
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.network.Connection
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** The item list after a change of the server while it loads, and the wheel over it. */
class ItemListTest : FabricClientGameTest {
    private var tip: TallTooltip.Seen? = null

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        writeItemData(::addLongItems)
        context.window(1920, 1056, 3)
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            listOf("recipes off", "recipes on").forEach(context::command)
            waitFor(context, { "no items" }) { isWhole() && isSkyBlock() }
            wheel(context)
            longTooltips(context, fake)
            serverChange(context, world)
        }
    }

    private fun serverChange(context: ClientGameTestContext, world: TestSingleplayerContext) {
        context.on { dropRecipes(it.connection!!.connection) }
        var tries = 0
        do {
            check(tries++ < TRIES) { "the reload was never cut off" }
            context.on { Rei.reload() }
            waitFor(context, { "the reload never got to its end" }) { isAtEnd() || !isRunning() }
            world.server.runOnServer<RuntimeException> {
                it.playerList.players
                    .first()
                    .connection
                    .switchToConfig()
            }
            waitFor(context, { "still in the world" }) { isBetween() }
            waitFor(context, { "the reload goes on without a world" }) { !isRunning() }
            val isCut = context.on { notice().isNotEmpty() }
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
        waitFor(context, { "the list still loads: ${notice()}" }) { isWhole() && isSkyBlock() }
        context.settle()
        context.shot("list-after-reload")
        context.setScreen { null }
    }

    private fun isBetween() = Minecraft.getInstance().let { it.level == null || it.player == null }

    /** One notch is one page, in how many events it may come, everywhere on the list. */
    private fun wheel(context: ClientGameTestContext) {
        context.command("recipes off")
        waitFor(context, { "no vanilla items" }) { isWhole() && EntryRegistry.getInstance().size() > 1000 }
        open(context)
        val wrong = ArrayList<String>()
        for ((place, down) in PLACES) {
            for ((name, steps, pages) in WHEEL) {
                val (x, y) = context.on {
                    list().page = 0
                    val card = ScreenOverlayImpl.getInstance().bounds
                    card.centerX * SCALE to (card.y + card.height * down) * SCALE
                }
                context.input.setCursorPos(x, y)
                context.settle()
                steps.forEach(context.input::scroll)
                context.settle()
                val page = context.on { list().page }
                if (page != pages) wrong += "$name over the $place: $page pages, not $pages"
            }
        }
        context.shot("list-wheel")
        check(wrong.isEmpty()) { wrong.joinToString("\n") }
        context.setScreen { null }
        context.command("recipes on")
        waitFor(context, { "no items" }) { isWhole() && isSkyBlock() }
    }

    /** More than one page of items whose tooltips are longer than the screen. */
    private fun addLongItems(files: JsonObject) {
        val lore = JsonArray().apply { repeat(LINES) { add("§7Line $it of a long text") } }
        for (i in 0 until LONG_ITEMS) {
            val item = files.getAsJsonObject("items/DIAMOND.json").deepCopy()
            val id = "LONG_ITEM_$i"
            item.addProperty("internalname", id)
            item.addProperty("displayname", "§aA Long Item $i")
            item.addProperty("nbttag", item["nbttag"].asString.replace("\"DIAMOND\"", "\"$id\""))
            item.add("lore", lore)
            listOf("vanilla", "recipe").forEach(item::remove)
            files.add("items/$id.json", item)
        }
    }

    /** What scrolls under the mouse has the wheel, and with Alt the tooltip. Where nothing scrolls the tooltip has it. */
    private fun longTooltips(context: ClientGameTestContext, fake: FakeSkyBlock) {
        TallTooltip.seen = { tip = it }

        fun turn(): Int {
            context.settle()
            tip = null
            context.settle()
            check(context.on { tip!!.most } > 0) { "the tooltip is not long" }
            val before = context.on { tip!!.offset }
            context.input.scroll(-1.0)
            context.settle()
            return context.on { tip?.offset ?: before } - before
        }

        fun withAlt(): Int {
            context.input.holdAlt()
            return turn().also { context.input.releaseAlt() }
        }
        open(context)
        val (x, y) = context.on {
            list().page = 0
            list().updateEntriesPosition()
            val card = ScreenOverlayImpl.getInstance().bounds
            card.centerX * SCALE to card.centerY * SCALE
        }
        context.input.setCursorPos(x, y)
        check(turn() == 0 && context.on { list().page } == 1) { "over the list the tooltip has the wheel" }
        check(withAlt() > 0 && context.on { list().page } == 1) { "with Alt over the list the tooltip does not move" }
        context.shot("list-long-tooltip")
        context.setScreen { null }

        val long = context.on { SkyItems.stack("LONG_ITEM_0") }
        fake.menu("Chest", mapOf(13 to long), 3)
        context.hover(13)
        check(turn() > 0) { "in a chest the tooltip does not move" }
        check(withAlt() > 0) { "in a chest with Alt the tooltip does not move" }
        context.setScreen { null }

        context.window(960, 720, 3)
        val lore = arrayOf("§7Cost", "§6100 Coins", "") + Array(LINES) { "§7Line $it of a long text" }
        val offer = FakeSkyBlock.item(Items.DIAMOND, "OFFER", "§aOffer", *lore)
        val sell = FakeSkyBlock.item(Items.HOPPER, "", "§aSell Item")
        fake.menu("Lumber Merchant", (0 until OFFERS).associateWith { offer } + (49 to sell))
        context.hover(OFFER)
        val top = top(context)
        check(turn() == 0 && top(context) < top) { "over a page of ours that scrolls the tooltip has the wheel" }
        context.hover(OFFER)
        val moved = top(context)
        check(withAlt() > 0 && top(context) == moved) { "with Alt over a page of ours the tooltip does not move" }
        context.shot("page-long-tooltip")
        context.setScreen { null }
        context.window(1920, 1056, 3)
        TallTooltip.seen = null
    }

    /** Where the offer in the middle of the list is. */
    private fun top(context: ClientGameTestContext) =
        context.on { (it.gui.screen() as AbstractContainerScreen<*>).menu.slots[OFFER].y }

    private fun list() = ScreenOverlayImpl.getEntryListWidget() as PaginatedEntryListWidget

    private fun open(context: ClientGameTestContext) {
        waitFor(context, { "a screen is open" }) { Minecraft.getInstance().gui.screen() == null }
        context.input.pressKey { it.keyInventory }
        waitFor(context, { "no list" }) { RecipeViewer.hasList() }
        context.settle()
    }

    private fun isAtEnd() = (PluginManager.getClientInstance() as PluginManagerImpl<*>).let {
        it.isReloading && ReloadStage.END in it.observedStages
    }

    private fun isRunning() = ReloadManagerImpl.countRunningReloadTasks() > 0

    private fun isWhole() = !isRunning() && notice().isEmpty()

    private fun isSkyBlock() = EntryRegistry.getInstance().entryStacks.anyMatch {
        (it.value as? ItemStack)?.let(SkyItems::id) == "ASPECT_OF_THE_END"
    }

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
private const val SCALE = 3.0
private const val LINES = 60
private const val LONG_ITEMS = 200
private const val OFFERS = 16
private const val OFFER = 4

/** How far down the card of the list. */
private val PLACES = mapOf("items" to 0.5, "page number" to 0.03, "last row" to 0.93)

private val WHEEL = listOf(
    Triple("a notch", listOf(-1.0), 1),
    Triple("a touchpad", List(8) { -0.125 }, 1),
    Triple("a fast wheel", listOf(-3.0), 3),
    Triple("six notches", List(6) { -1.0 }, 6),
    Triple("down and up", listOf(-1.0, -1.0, 1.0), 1),
)
