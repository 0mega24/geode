package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.configDir
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.game.Stats
import dev.omega24.geode.hud.Theme
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** The HUD in the scene of the look board, and the vanilla HUD again outside SkyBlock. */
class HudTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (System.getProperty("geode.bench") != null) return
        // The size of the look board, so the two can lie on top of each other.
        context.input.resizeWindow(1920, 1056)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            world.server.runCommand("time set noon")
            context.takeScreenshot("hud-vanilla")
            items(fake)
            fake.tab(*TAB)
            fake.sidebar(*(SIDEBAR - "Brand new event 12").toTypedArray())
            room(world, "hollow")
            fake.actionBar(
                "§c1,992/2,400\uE010     §b+274.4 Mining (62.1%)     §a318\uE008     §b844/1,170\uE003     §6Odd new thing",
            )
            context.waitTicks(60)
            fake.actionBar(
                "§c1,992/2,400\uE010     §b+274.4 Mining (62.1%)     §a318\uE008     §b844/1,170\uE003     §6Odd new thing",
            )
            check(Stats.sidebar.none { it.text.contains("Odd") })
            context.takeScreenshot("hud")
            // The bright sky is the worst place to read the HUD.
            room(world, "air")
            fake.sidebar(*SIDEBAR.toTypedArray())
            context.takeScreenshot("hud-sky")

            context.runOnClient<RuntimeException> { Commands.run("off strip") }
            context.waitTicks(3)
            context.takeScreenshot("hud-no-strip")
            context.runOnClient<RuntimeException> { Commands.run("on strip") }

            context.input.resizeWindow(854, 480)
            context.takeScreenshot("hud-small")
            context.input.resizeWindow(1920, 1056)

            val settings = configDir.resolve("settings.json")
            settings.writeText("""{ "hud.scoreboard.card": false }""")
            // The file watcher goes by the clock, not by ticks.
            Thread.sleep(1000)
            context.waitTicks(3)
            context.takeScreenshot("hud-text-only")
            settings.writeText("{}")

            theme(context)
            unknown(context)
            println("PERF " + context.computeOnClient<String, RuntimeException> { Commands.run("perf") })
            fake.sidebar("Rank: MVP")
            fake.tab("Someone")
            context.waitTicks(3)
            context.takeScreenshot("hud-outside")
            check(listOf("grid", "bars", "scoreboard", "strip").all(Modules::isRunning)) { "a HUD module stopped" }
        }
    }

    private fun items(fake: FakeSkyBlock) {
        fun put(slot: Int, stack: ItemStack, count: Int = 1) = fake.give(slot, stack.copyWithCount(count))
        put(0, FakeSkyBlock.item(Items.DIAMOND_SWORD, "ASPECT_OF_THE_END", "§5Aspect of the End", "", "§5§lEPIC SWORD"))
        put(
            1,
            FakeSkyBlock
                .item(
                    Items.PRISMARINE_SHARD,
                    "DIVAN_DRILL",
                    "§dDivan's Drill",
                    "§d§l§ka§r §d§l§d§lMYTHIC DRILL §d§l§ka",
                ),
        )
        put(2, FakeSkyBlock.item(Items.BOW, "RUNAANS_BOW", "§6Runaan's Bow", "§6§lLEGENDARY BOW"))
        put(4, FakeSkyBlock.item(Items.ENDER_PEARL, "ENDER_PEARL", "§fEnder Pearl", "§f§lCOMMON"), 14)
        put(8, ItemStack(Items.NETHER_STAR))
        put(9, FakeSkyBlock.item(Items.PLAYER_HEAD, "FLAWLESS_RUBY_GEM", "§5Flawless Ruby", "§5§lEPIC"), 3)
        put(10, FakeSkyBlock.item(Items.PRISMARINE_CRYSTALS, "ENCHANTED_PRISM", "§9Prism", "§9§lRARE"), 41)
        put(13, FakeSkyBlock.item(Items.COAL, "ENCHANTED_COAL", "§aEnchanted Coal", "§a§lUNCOMMON"), 64)
        put(20, FakeSkyBlock.item(Items.TNT, "SUPERBOOM_TNT", "§9Superboom", "§9§lRARE"), 20)
        put(35, FakeSkyBlock.item(Items.EMERALD, "ENCHANTED_EMERALD", "§aEnchanted Emerald", "§a§lUNCOMMON"), 16)
        fake.select(1)
    }

    /** A dark room, close to the cave behind the look board. */
    private fun room(world: TestSingleplayerContext, kind: String) {
        val space = "~-7 ~-1 ~-7 ~7 ~6 ~7"
        val block = if (kind ==
            "air"
        ) {
            "fill ~-7 ~ ~-7 ~7 ~6 ~7 air"
        } else {
            "fill $space polished_blackstone_bricks hollow"
        }
        world.server.runCommand("execute at @p run $block")
        if (kind != "air") world.server.runCommand("execute at @p run setblock ~ ~5 ~4 shroomlight")
    }

    /** Saving the theme in an editor changes the running game. */
    private fun theme(context: ClientGameTestContext) {
        val file = configDir.resolve("theme.json")
        val before = file.readText()
        file.writeText("""{ "coins": "#123456" }""")
        waitFor(context) { Theme.coins == 0xFF123456.toInt() }
        file.writeText(before)
        waitFor(context) { Theme.coins == 0xFFFFB84D.toInt() }
    }

    private fun unknown(context: ClientGameTestContext) {
        context.runOnClient<RuntimeException> { Stats.save() }
        val file = dataDir.resolve("unknown.json")
        waitFor(context) { runCatching { "Odd new thing" in file.readText() }.getOrDefault(false) }
        check("Brand new event" in file.readText() && "m123AB" !in file.readText())
    }

    private fun waitFor(context: ClientGameTestContext, done: () -> Boolean) {
        repeat(50) {
            context.waitTick()
            if (context.computeOnClient<Boolean, RuntimeException> { done() }) return
            Thread.sleep(100)
        }
        error("nothing changed in 5 seconds")
    }

    private companion object {
        val TAB =
            arrayOf(
                "§b§lPlayers §f(19)",
                "§b§lInfo",
                "Area: §bCrystal Hollows",
                " Server: §8m123AB",
                "",
                "§9§lCommissions:",
                " §fRuby Collector: §e64%",
                " §fGoblin Slayer: §c25%",
                " §fHard Stone: §aDONE",
                "",
            )
        val SIDEBAR =
            listOf(
                "§712/26/26 §8m123AB",
                " ",
                " §fLate Winter 16th",
                " §710:50am §e☀",
                " §7\uE067 §6Goblin Queen's Den",
                "  ",
                "§fPurse: §6336,742",
                "§fBits: §b26,923",
                "   ",
                "§2᠅ §fGemstone: §d158,790",
                "§2᠅ §fMithril: §24,012,554",
                "    ",
                "Brand new event 12",
                "§ewww.hypixel.net",
            )
    }
}
