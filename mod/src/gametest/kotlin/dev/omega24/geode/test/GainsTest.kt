package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Gained
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.Session
import dev.omega24.geode.hud.Hud
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.world.item.ItemStack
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

            fun high() = Hud.drawn.entries
                .single { it.key.name == "rates" }
                .value
                .height()
            val before = high()
            run("rates recent 5")
            waitFor(context, { "no recent drops" }) { high() > before }
            context.takeScreenshot("rates-recent")
            run("rates recent reset")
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
            table(context)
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

    /** The items of the session as a table, which a click on a heading sorts and a word makes shorter. */
    private fun table(context: ClientGameTestContext) {
        context.openTable()
        for ((name, window) in SIZES) {
            val (width, height, scale) = window
            context.window(width, height, scale)
            context.settle()
            context.shot("table-$name")
        }
        context.window(1920, 1056, 3)

        fun sort(heading: String, first: String) {
            val (x, y) = Fits.find(context, heading)
            context.input.setCursorPos(x, y)
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.settle()
            // The rows are drawn from the top, after the recent drops.
            val shown = Fits.all(context).substringAfter("+962 Thing 26 ")
            check(shown.startsWith(first)) { "after a click on $heading the first row is no $first: $shown" }
        }
        sort("Item", "Bejeweled Handle")
        sort("Item ▲", "Thing 9")
        context.input.typeChars("diamond")
        context.settle()
        context.shot("table-search")
        context.setScreen { null }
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
        fake.chat("§b§lFROZEN TREASURE! §fYou found §9Glacite Jewel§f!")
        fake.chat("§d§lPRISTINE! §fYou found §5\uE010 Flawless Jade Gemstone§f!")
        check(Fits.says(context, "PRISTINE! Flawless Jade")) { "no alert for a rare find: ${Fits.all(context)}" }
        check("TREASURE! Glacite Jewel" !in Fits.all(context)) { "an alert for what is not rare enough" }
        context.takeScreenshot("rare-find")
    }

    /**
     * All that came in shows, in each of the three looks. With a limit the last line says how many are left out. The
     * smallest window has room for this card or for that of the session, not for both.
     */
    private fun pickups(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun height() = Hud.drawn.entries
            .firstOrNull { it.key.name == "pickups" }
            ?.value
            ?.height() ?: 0

        fun waitForNone() = waitFor(context, { "the pickups stay" }) { height() == 0 }

        fun waitForLines(lines: Int) = waitFor(context, { "the pickups are ${height()} high" }) {
            height() == lines * 11 + 9
        }

        fun picture(name: String) {
            waitFor(context, { "no pickups for $name" }) { height() > 0 }
            Fits.start()
            context.settle()
            Fits.check(context)
            Fits.stop()
            context.shot(name)
        }
        writeItemData()
        listOf("recipes off", "recipes on", "pickups coins on", "pickups seconds 15").forEach(context::command)
        waitFor(context, { "no items were read" }) { SkyItems.catalog != null }
        val few = arrayOf("+15 Enchanted Diamond", "-2,400 Diamond", "+10,753 Hard Stone")
        val many = arrayOf(
            "+15 Enchanted Diamond",
            "+440 Diamond",
            "+123,456 Enchanted Hard Stone",
            "+93 Bejeweled Handle",
            "+33 Enchanted Leather",
            "+2 Flawless Amber Gemstone",
            "+3 Flawless Jade Gemstone",
        )
        context.command("rates shown off")
        for (style in listOf("card", "text", "tiles")) {
            // Another style is another part, and it has what the one before had.
            context.command("pickups style $style")
            for ((name, window) in SIZES) {
                val (width, height, scale) = window
                context.window(width, height, scale)
                fake.sidebar(" §7⏣ §bJungle Temple", "Purse: §6123,456,779")
                waitFor(context, { "the purse is ${ScreenTextReader.purse}" }) {
                    ScreenTextReader.purse == "123,456,779"
                }
                fake.sidebar(" §7⏣ §bJungle Temple", "Purse: §6123,456,789")
                fake.chat(sacks(*many))
                picture("pickups-$style-$name")
            }
        }
        context.window(1920, 1056, 3)
        context.command("pickups have on")
        for (style in listOf("text", "card")) {
            context.command("pickups style $style")
            fake.chat(sacks(*many))
            picture("pickups-have-$style")
        }
        context.command("pickups have reset")
        listOf("pickups style reset", "pickups seconds reset", "pickups coins reset")
            .forEach(context::command)
        waitForNone()
        fake.chat(sacks(*many))
        waitForLines(many.size)
        context.command("pickups lines 3")
        waitForLines(4)
        context.shot("pickups-limit")
        listOf("pickups lines reset", "pickups losses on").forEach(context::command)
        waitForNone()
        fake.chat(sacks(*few))
        // The diamonds are in the enchanted ones.
        waitForLines(2)
        waitForNone()
        fake.give(10, FakeSkyBlock.item(Items.BOW, "JUJU_SHORTBOW", "§6Rapid Juju Shortbow ✪✪✪", "§6§lLEGENDARY BOW"))
        waitFor(context, { "no picture of its own: ${icon()}" }) { icon()?.item == Items.BOW }
        check(Fits.says(context, "Rapid Juju Shortbow ✪✪✪ +1")) { "a long name does not scroll: ${Fits.all(context)}" }
        context.takeScreenshot("pickups-reforged")
        context.command("theme motion off")
        check(Fits.says(context, "Rapid Juju Shortbow .. +1")) { "it moves with movement off: ${Fits.all(context)}" }
        context.command("theme motion reset")
        listOf("pickups losses reset", "rates shown on").forEach(context::command)
    }

    /** The picture of the last thing that came in; a module has classes that a test cannot name. */
    private fun icon(): ItemStack? {
        fun Any.get(name: String) = javaClass.getMethod(name).invoke(this)
        val part = Hud.drawn.keys.firstOrNull { it.name == "pickups" } ?: return null
        val pickups = part.javaClass
            .getDeclaredField("pickups")
            .apply { isAccessible = true }
            .get(part)
        return (pickups.get("getAll") as List<*>).last()?.get("getIcon") as ItemStack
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

/** The table of a session that has 40 things, and the last of them as recent drops. */
fun ClientGameTestContext.openTable() {
    command("session new")
    on {
        val names = listOf("§aEnchanted Diamond", "§fHard Stone", "§9Bejeweled Handle", "§5Flawless Jade Gemstone")
        for (i in 1..40) {
            val name = names.getOrNull(i - 1) ?: "§fThing $i"
            Session.items.add(name, i * 37.0, Dates.now() + 100_000)
            Session.gained.send(Gained("item", name, i * 37.0))
        }
    }
    command("session table")
    waitFor(this, { "no table" }) {
        Minecraft
            .getInstance()
            .gui
            .screen()
            ?.title
            ?.string == "Session items"
    }
}
