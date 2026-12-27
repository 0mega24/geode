package dev.omega24.geode.test

import com.google.gson.JsonObject
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.dataDir
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.writeText

/** Beams on things that lie around, a page of the wiki, and the inventory without cards in the way. */
class WorldTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        context.input.resizeWindow(2576, 1415)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(4) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bRoyal Mines", "Purse: §6189,155")
            fake.tab("§b§lInfo", "Area: §bDwarven Mines", "", "§9§lCommissions:", " §fRoyal Mines Titanium: §aDONE", "")
            world.server.runCommand("time set midnight")
            world.server.runCommand("execute at @p run tp @p ~ ~ ~ 0 10")
            drop(world, "~2 ~ ~7", "name_tag", "MINING_RAFFLE_TICKET", "UNCOMMON")
            drop(world, "~-2 ~ ~7", "prismarine_shard", "DIVAN_DRILL", "LEGENDARY DRILL")
            drop(world, "~ ~ ~7", "cobblestone", "COBBLESTONE", "COMMON")
            context.waitTicks(20)
            context.takeScreenshot("beams")

            context.runOnClient<RuntimeException> {
                it.gui.setScreen(InventoryScreen(it.player!!))
            }
            context.waitTicks(5)
            context.takeScreenshot("inventory-clean")
            context.setScreen { null }

            wiki(context)
        }
    }

    private fun wiki(context: ClientGameTestContext) {
        val file = dataDir.resolve("wiki").createDirectories().resolve("test+drill.json")
        val html = "<div class='infobox'><div class='infobox-row-label'>Sell</div>" +
            "<div class='infobox-row-value'>56,000</div></div><p>A <a href='/w/Drill'>Drill</a>.</p>"
        val page = JsonObject().apply {
            addProperty("title", "Test Drill")
            addProperty("text", html.replace('\'', '"'))
        }
        file.writeText(JsonObject().apply { add("parse", page) }.toString())
        context.runOnClient<RuntimeException> { Commands.run("wiki-page Test Drill") }
        repeat(20) {
            context.waitTick()
            Thread.sleep(20)
        }
        context.takeScreenshot("wiki")
        context.runOnClient<RuntimeException> { game ->
            val screen = game.gui.screen()
            check(screen != null && screen.title.string == "Wiki") { "the wiki did not open: $screen" }
            screen.mouseScrolled(0.0, 0.0, 0.0, -14.0)
        }
        context.waitTicks(2)
        context.takeScreenshot("wiki-lower")
        context.setScreen { null }
    }

    private fun drop(
        world: TestSingleplayerContext,
        place: String,
        item: String,
        id: String,
        rarity: String,
    ) = world.server.runCommand(
        "execute at @p run summon item $place {PickupDelay:32767s,Item:{id:\"minecraft:$item\",count:1," +
            "components:{\"minecraft:custom_data\":{id:\"$id\"},\"minecraft:lore\":[\"$rarity\"]}}}",
    )
}
