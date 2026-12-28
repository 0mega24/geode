package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.configDir
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.game.Stats
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Theme
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** The HUD in the scene of the look board, and the vanilla HUD again outside SkyBlock. */
class HudTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        // The size of the look board, so the two can lie on top of each other.
        context.input.resizeWindow(1920, 1056)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            world.server.runCommand("time set noon")
            context.takeScreenshot("hud-vanilla")
            Fits.start()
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
            Fits.check(context)
            // The bright sky is the worst place to read the HUD.
            room(world, "air")
            fake.sidebar(*SIDEBAR.toTypedArray())
            context.takeScreenshot("hud-sky")
            Fits.check(context)

            context.runOnClient<RuntimeException> { game ->
                OUTPUT.forEach { game.player!!.connection.sendCommand(it) }
            }
            context.waitTicks(3)
            context.takeScreenshot("hud-no-strip")
            context.runOnClient<RuntimeException> { Commands.run("strip on") }

            islands(context, fake)
            extras(context, fake)
            events(context, fake)

            // The list of mods and the like have the whole window for themselves.
            context.setScreen { object : Screen(Component.literal("Mods")) {} }
            context.waitTicks(3)
            context.runOnClient<RuntimeException> { check(Hud.drawn.isEmpty()) { "the HUD lies on ${Hud.drawn.keys}" } }
            context.setScreen { null }
            for (style in listOf("line", "blocks", "pips", "frame", "slant", "glass")) {
                for (number in listOf("above", "inside")) {
                    context.runOnClient<RuntimeException> {
                        Commands.run("bars style $style")
                        Commands.run("bars number $number")
                        Commands.run("bars height 5")
                    }
                    context.waitTicks(2)
                    context.takeScreenshot("bars-$style-$number")
                    Fits.check(context)
                }
            }
            context.runOnClient<RuntimeException> {
                listOf("style", "number", "height").forEach { Commands.run("bars $it reset") }
            }

            context.input.resizeWindow(854, 480)
            context.takeScreenshot("hud-small")
            Fits.check(context)
            context.input.resizeWindow(1920, 1056)

            val settings = configDir.resolve("settings.json")
            settings.writeText("""{ "hud.scoreboard.card": false }""")
            // The file watcher goes by the clock, not by ticks.
            Thread.sleep(1000)
            context.waitTicks(3)
            context.takeScreenshot("hud-text-only")
            Fits.check(context)
            settings.writeText("{}")

            theme(context)
            unknown(context)
            println("PERF " + context.computeOnClient<String, RuntimeException> { Commands.run("perf") })
            fake.sidebar("Rank: MVP")
            fake.tab("Someone")
            context.waitTicks(3)
            context.takeScreenshot("hud-outside")
            Fits.stop()
            check(listOf("grid", "bars", "scoreboard", "strip").all(Modules::isRunning)) { "a HUD module stopped" }
        }
    }

    /** An event has one place of its own: no boss bar and no line in the scoreboard says it again. */
    private fun events(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fake.tab(*TAB, "§e§lEvent: §9Year of the Seal", " Ends In: §e2d")
        fake.boss(
            Component.literal("§e§lEVENT §6§LRAFFLE §e§lACTIVE IN §b§lDIVAN'S GATEWAY §e§lfor §a§l02:43"),
        )
        fake.chat("§c⚑ §eThe §cGoblin Raid §eevent starts in §a20 §eseconds!")
        context.waitTicks(6)
        context.takeScreenshot("hud-events")
        Fits.check(context)
        context.runOnClient<RuntimeException> { Commands.run("events off") }
        context.waitTicks(6)
        context.takeScreenshot("hud-events-off")
        context.runOnClient<RuntimeException> { Commands.run("events on") }
        fake.boss(Component.literal("§fObjective: §eTalk to Gulliver"))
        context.waitTicks(6)
        context.takeScreenshot("hud-objective")
        fake.noBoss()
        for (drop in listOf("§9Goblin Omelette", "§9Synthetic Heart", "§5Robotron Reflector", "§9Control Switch")) {
            fake.chat("§6§lRARE DROP! $drop §b(+101% ✯ Magic Find)")
        }
        context.waitTicks(20)
        context.takeScreenshot("hud-drops")
        Fits.check(context)
        fake.tab(*TAB)
    }

    /** What only shows when it matters, and the equipment, which only a menu tells. */
    private fun extras(context: ClientGameTestContext, fake: FakeSkyBlock) {
        context.runOnClient<RuntimeException> { Commands.run("gear on") }
        val items = listOf(Items.GOLD_NUGGET, Items.DYE.red(), Items.LEATHER, Items.STAINED_GLASS_PANE.lightGray())
        fake.menu("(1/3) Loadouts", listOf(10, 19, 28, 37).zip(items.map(::ItemStack)).toMap())
        context.waitTicks(5)
        fake.closeMenu()
        fake
            .actionBar(
                "§61,900/1,700\uE010     §a336\uE008     §b312/848\uE003     §4111/130\uE028     §9Pressure: \uE01B40%",
            )
        context.waitTicks(3)
        context.takeScreenshot("hud-extras")
        Fits.check(context)
        context.runOnClient<RuntimeException> { Commands.run("gear off") }
    }

    /** Real lists of Hypixel, with other names, in the places that the first versions got wrong. */
    private fun islands(context: ClientGameTestContext, fake: FakeSkyBlock) {
        // Large, as the user plays.
        context.input.resizeWindow(2576, 1415)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(4) }
        fake.level(34, 0.6f)
        fake
            .sidebar(
                *(SIDEBAR - "Brand new event 12")
                    .map { it.replace("Goblin Queen's Den", "Your Island") }
                    .toTypedArray(),
            )
        fake.tab(*lines("private-island"))
        context.waitTicks(20)
        context.takeScreenshot("hud-island")
        Fits.check(context)

        fake.chat("§b[MVP§c+§b] tunnelrat §ejoined the party.")
        fake.tab(*lines("dwarven-mines"))
        fake.actionBar("§61,900/1,700\uE010     §3+79 Mining (125,894,538/0)     §a336\uE008     §b312/848\uE003")
        // A change of slot and a new item, caught in the middle of the movement.
        fake.give(12, ItemStack(Items.EMERALD, 5))
        fake.select(2)
        context.takeScreenshot("hud-mines")
        Fits.check(context)
        context.input.holdKey { it.keyPlayerList }
        context.waitTicks(20)
        context.takeScreenshot("tablist")
        Fits.check(context)
        context.input.releaseKey { it.keyPlayerList }
        context.input.pressKey { it.keyInventory }
        context.waitTicks(5)
        context.takeScreenshot("inventory")
        context.setScreen { null }
        fake.select(1)
        fake.tab(*TAB)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
    }

    private fun lines(name: String) =
        javaClass
            .getResource("/tab/$name.txt")!!
            .readText()
            .trimEnd('\n')
            .lines()
            .toTypedArray()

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
        // A theme that you pick in the game stands below what you wrote yourself.
        val answer = context.computeOnClient<String, RuntimeException> { Commands.run("theme colors light") }
        check(Theme.coins == 0xFF123456.toInt() && !Theme.hasShadow) { "the light theme is not used: $answer" }
        context.waitTicks(5)
        context.takeScreenshot("theme-light")
        Fits.check(context)
        context.runOnClient<RuntimeException> { Commands.run("theme colors reset") }
        file.writeText(before)
        waitFor(context) { Theme.coins == 0xFFFFB84D.toInt() }
        check(Theme.hasShadow) { "the dark theme did not come back" }
    }

    private fun unknown(context: ClientGameTestContext) {
        context.runOnClient<RuntimeException> { Stats.save() }
        val file = dataDir.resolve("unknown.json")
        waitFor(context) { runCatching { "Odd new thing" in file.readText() }.getOrDefault(false) }
        check("Brand new event" in file.readText() && "m123AB" !in file.readText())
    }

    private companion object {
        /** What the chat looks like after these is on the same picture. */
        val OUTPUT = listOf("geode help", "geode grid", "geode scoreboard card", "geode strip off")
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
