package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Session
import dev.omega24.geode.hud.Hud
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.world.item.Items
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText

/** Pickups, rates, goal, alerts, gear and the info line, all on one picture. */
class GainsTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.input.resizeWindow(1920, 1056)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }

        fun run(line: String) = context.computeOnClient<String, RuntimeException> { Commands.run(line) }
        listOf("strip on", "grid on", "gear on", "info on", "goals add 80 Flawless Ruby").forEach {
            check(!run(it).startsWith("§c")) { it }
        }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)

            fun gem(count: Int) = FakeSkyBlock
                .item(Items.PLAYER_HEAD, "FLAWLESS_RUBY_GEM", "§5Flawless Ruby", "§5§lEPIC")
                .copyWithCount(count)
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE, "§2᠅ §fGemstone: §d158,790")
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows", "", "§e§lPet:", " §7[Lvl 100] §6Bal", " §b§lMAX LEVEL", "")
            fake.give(8, FakeSkyBlock.item(Items.ARROW, "ARROW", "§fArrow", "§7Remaining: 120"))
            fake.give(9, gem(29))
            // The first look after a change of world does not count.
            context.waitTicks(110)
            // Another test in the same game has coins of its own.
            context.runOnClient<RuntimeException> { Session.clear() }
            fake.give(9, gem(31))
            fake.sidebar(" §7⏣ §bJungle Temple", "Purse: §6123,486,789", "§2᠅ §fGemstone: §d160,790")
            fake.chat("§a§lTREASURE HOARDER PUNCHER §eCommission Complete! Visit the King to claim your rewards!")
            fake.chat("§6§lRARE DROP! §9Goblin Omelette §b(+212% ✯ Magic Find)")
            fake.chat("§6Pickobulus §ais now available!")
            repeat(3) { fake.chat("§b§lCOMPACT! §fYou found an §aEnchanted Hard Stone§f!") }
            fake.chat("§d§lPRISTINE! §fYou found §a\uE010 Flawed Ruby Gemstone §8x11§f!")
            context.waitTicks(10)
            context.takeScreenshot("gains")
            // The big texts of a raffle, as Hypixel sends them.
            world.server.runCommand("title @a subtitle {\"text\":\"WINNER #1\",\"color\":\"yellow\"}")
            world.server.runCommand("title @a title {\"text\":\"Stranger\",\"color\":\"aqua\"}")
            // Rates need some time before they say anything.
            context.runOnClient<RuntimeException> {
                listOf(Session.items, Session.coins, Session.points, Session.procs).forEach { tally ->
                    tally.names().first().let { tally.add(it, 0.0, Dates.now() + 50_000) }
                }
            }
            run("rates shown on")
            run("rates view both")
            context.waitTicks(25)
            context.takeScreenshot("rates")
            run("rates view reset")
            context.runOnClient<RuntimeException> {
                check(Session.items.total("§5Flawless Ruby") == 2.0) { Session.items.names() }
                check(Session.coins.total("Coins") == 30_000.0) { Session.coins.total("Coins") }
                check(Session.points.total("Gemstone powder") == 2_000.0) { Session.points.names() }
                check(Session.procs.total("Compact procs") == 3.0) { "repeats are joined in chat, not here" }
            }
            check("compare" !in run("session name Rubies")) { "no name" }
            run("session pause")
            fake.give(9, gem(41))
            context.waitTicks(5)
            check(run("session pause") == "§7The session goes on") { "it did not pause" }
            context.runOnClient<RuntimeException> {
                check(Session.items.total("§5Flawless Ruby") == 2.0) { "it counts while it is paused" }
            }
            fake.give(9, gem(31))
            val compared = run("session compare 0 0")
            check("Rubies" in compared && "§a+0%" in compared) { compared }

            dropsOneLine(context)

            fun ghost() = listOf(
                "summon zombie ~2 ~ ~4 {NoAI:1b,Silent:1b}",
                "summon armor_stand ~2 ~1 ~4 {Invisible:1b,NoGravity:1b,Marker:1b,CustomNameVisible:1b," +
                    "CustomName:\"[Lv250] Ghost 12k/1M❤\"}",
            ).forEach { world.server.runCommand("execute at @p run $it") }
            ghost()
            context.waitTicks(10)
            world.server.runCommand("kill @e[type=zombie]")
            fake.actionBar("§c500/500❤     §3+44.6 Combat (52.76%)     §b100/100✎ Mana")
            context.waitTicks(5)
            ghost()
            context.waitTicks(30)
            // Somebody else's: no hit of yours, and no line about combat.
            world.server.runCommand("kill @e[type=zombie]")
            context.waitTicks(40)
            check(run("kills") == "§fGhost §71") { run("kills") }
            run("rates off")
            run("rates on")
            val written = dataDir
                .resolve("events")
                .listDirectoryEntries()
                .single()
                .readText()
            check(""""kind":"kill","name":"Ghost kills","count":1.0}""" in written) { "not in the log: $written" }
            pickups(context, fake)
            shards(context, fake)
            var picture = 0
            context.film("pickups-and-hotbar", 4.0) {
                if (picture % 8 == 0) fake.give(9, gem(31 + picture / 8))
                if (picture++ % 5 == 0) fake.select(picture / 5 % 9)
            }
        }
        listOf("strip off", "grid off", "gear off", "info off", "goals remove Flawless Ruby").forEach(::run)
    }

    private fun dropsOneLine(context: ClientGameTestContext) {
        fun drop(
            name: String,
        ) = context.computeOnClient<String, RuntimeException> { Commands.run("session drop $name") }
        check("Nothing" in drop("Coal")) { "it dropped what is not there" }
        drop("flawless ruby")
        context.runOnClient<RuntimeException> {
            check(Session.items.names().isEmpty()) { "still there: ${Session.items.names()}" }
            check(Session.coins.total("Coins") == 30_000.0) { "the coins went too" }
        }
    }

    /** A shard goes past the inventory, and the same big alert again is one line with a count. */
    private fun shards(context: ClientGameTestContext, fake: FakeSkyBlock) {
        repeat(2) { fake.chat("§6§lRARE DROP! §9Goblin Omelette §b(+212% ✯ Magic Find)") }
        fake.chat("§6§lCHARM! §7You charmed the §fSlug §7and received §b2 §fKeeled Slug Shards§7!")
        waitFor(context, { "no shard" }) { Hud.drawn.keys.any { it.name == "pickups" } }
        context.takeScreenshot("shard-and-alert")
    }

    /** More items than lines: the last line says how many. With more lines the scoreboard goes down for them. */
    private fun pickups(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun place(name: String) = Hud.drawn.entries
            .first { it.key.name == name }
            .value

        fun drawn() = Hud.drawn.map { it.key.name to it.value }

        fun waitForLines(lines: Int) = waitFor(context, { "the HUD has ${drawn()}" }) {
            Hud.drawn.entries.any { it.key.name == "pickups" && it.value.height() == lines * 11 }
        }

        fun waitForNone() = waitFor(context, { "the pickups stay" }) { Hud.drawn.keys.none { it.name == "pickups" } }

        fun picture(name: String) {
            Fits.start()
            context.settle()
            Fits.check(context)
            Fits.stop()
            context.shot(name)
        }
        val few = arrayOf("+15 Enchanted Diamond", "-2,400 Diamond", "+10,753 Hard Stone")
        val many = arrayOf(
            "+2,254 Coal",
            "+440 Emerald",
            "+123,456 Enchanted Hard Stone",
            "+93 Iron Ingot",
            "+33 Sludge Juice",
            "+11 Flawed Amethyst Gemstone",
            "+336 Rough Amethyst Gemstone",
            "+32 Rough Ruby Gemstone",
        )
        for ((name, window) in SIZES) {
            val (width, height, scale) = window
            context.window(width, height, scale)
            waitForNone()
            fake.chat(sacks(*many))
            waitForLines(3)
            picture("pickups-3-$name")
            val top = place("scoreboard").top()
            check(top == 42) { "the scoreboard starts at $top" }
            context.command("pickups lines 8")
            waitForLines(8)
            picture("pickups-8-$name")
            check(place("scoreboard").top() >= place("pickups").bottom()) { "the scoreboard is under the pickups" }
            context.command("pickups lines reset")
            waitForLines(3)
        }
        context.window(1920, 1056, 3)
        context.command("pickups losses on")
        writeItemData()
        listOf("recipes off", "recipes on").forEach(context::command)
        waitFor(context, { "no items were read" }) { SkyItems.catalog != null }
        waitForNone()
        fake.chat(sacks(*few))
        // The diamonds are in the enchanted ones.
        waitForLines(2)
        context.command("pickups losses reset")
    }

    /** As Hypixel sends it: the items stand in the text that shows when you point at it. */
    private fun sacks(vararg lines: String) = Component.literal("[Sacks] ").withStyle(ChatFormatting.GOLD).append(
        Component.literal("§a+13,994§e items").withStyle {
            val all =
                lines.joinToString("\n") { "§a${it.substringBefore(' ')} §e${it.substringAfter(' ')} §8(Mining Sack)" }
            it.withHoverEvent(HoverEvent.ShowText(Component.literal(all)))
        },
    )
}
