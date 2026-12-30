package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.game.Chats
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.Hud
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext

/** The chat stays under a long scoreboard card, spam is small, repeats are counted and a right click copies. */
class ChatTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        // As the user plays: large text and a long card, which is where the chat went over the card.
        context.input.resizeWindow(2576, 1415)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(4) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake
                .sidebar(
                    " §7⏣ §bJungle Temple",
                    "Purse: §6123,456,789",
                    "Bits: §b123,456",
                    "§2᠅ §fMithril: §24,012,554",
                )
            fake.tab(
                "§b§lInfo",
                "Area: §bCrystal Hollows",
                "",
                "§9§lCommissions:",
                " §fRuby Collector: §e64%",
                " §fGoblin Slayer: §c25%",
                " §fHard Stone: §aDONE",
                "",
            )
            SPAM.forEach(fake::chat)
            repeat(3) { fake.chat("§cThere is no space for that here") }
            fake.chat("§8[§b201§8] §b[MVP§c+§b] Stranger§f: anyone for a mineshaft?")
            context.waitTicks(20)
            context.takeScreenshot("chat")
            context.runOnClient<RuntimeException> { game ->
                val top = game.window.guiScaledHeight - ChatBox.bottom() - ChatBox.height(180)
                check(top >= Hud.leftBottom) { "the chat starts at $top, the card ends at ${Hud.leftBottom}" }
                val lines = texts()
                check(lines.count { "no space" in it } == 1 && lines.any { it.endsWith("x3") }) { lines }
                check(
                    lines.none { "CLICK HERE" in it || "HOLIDAYS" in it } &&
                        lines.any { it.startsWith("Stash: 31,361") },
                ) { lines }
            }

            context.input.pressKey { it.keyChat }
            context.waitTicks(3)
            context.takeScreenshot("chat-open")
            val y = context.computeOnClient<Double, RuntimeException> {
                (it.window.guiScaledHeight - ChatBox.bottom() - 4.0) * it.window.guiScale
            }
            context.input.setCursorPos(60.0, y)
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT)
            context.waitTicks(2)
            context.takeScreenshot("chat-copy")
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.waitTicks(2)
            context.runOnClient<RuntimeException> { game ->
                // A hidden display may have no clipboard at all.
                val copied = game.keyboardHandler.clipboard
                check(copied.isEmpty() || "anyone for a mineshaft" in copied) { "copied: $copied" }
            }
            context.runOnClient<RuntimeException> {
                Chats.tell("§7Only for you")
                val found = ChatBox.Source.entries.associateWith { source ->
                    ChatBox.only = source
                    texts()
                }
                val (players, server, mods) = found.values.toList()
                check(players.size == 1 && "mineshaft" in players[0]) { "of players: $players" }
                check("Only for you" in mods && mods.none { "Stash" in it }) { "of mods: $mods" }
                check(server.any { "Stash" in it } && server.none { "mineshaft" in it || "Only" in it }) { "$server" }
            }
            context.takeScreenshot("chat-mods")
            context.input.typeChars("/ge")
            context.waitTicks(5)
            // The list of commands stands where the buttons were.
            context.takeScreenshot("chat-command")
            context.setScreen { null }
            check(context.computeOnClient<Boolean, RuntimeException> { ChatBox.only == null && texts().size > 3 })
            for (split in listOf("boxes", "lines")) {
                context.runOnClient<RuntimeException> { Commands.run("chat split $split") }
                context.waitTicks(2)
                context.takeScreenshot("chat-$split-closed")
                context.input.pressKey { it.keyChat }
                context.waitTicks(3)
                context.takeScreenshot("chat-$split")
                if (split == "boxes") {
                    val (person, server) = context.computeOnClient<Pair<String, String>, RuntimeException> { game ->
                        val lowest = game.window.guiScaledHeight - ChatBox.bottom() - 4.0
                        var above = 0.0
                        ChatBox.upper { above = game.window.guiScaledHeight - ChatBox.bottom() - 4.0 }
                        "${ChatBox.at(lowest)?.string}" to "${ChatBox.at(above)?.string}"
                    }
                    check("mineshaft" in person && "mineshaft" !in server && server != "null") { "$person / $server" }
                }
                context.setScreen { null }
            }
            context.runOnClient<RuntimeException> { Commands.run("chat split reset") }
            chests(context, fake)
        }
    }

    private fun texts() = (0 until 12).mapNotNull(ChatBox::line)

    private fun dig(fake: FakeSkyBlock) {
        val line = "§e§l" + "▬".repeat(64)
        for (chest in CHESTS) {
            fake.chat("§aYou uncovered a treasure chest!")
            fake.chat(line)
            fake.chat("  §6§lCHEST LOCKPICKED ")
            fake.chat("  §a§lREWARDS")
            chest.forEach(fake::chat)
            fake.chat(line)
        }
    }

    /** Ten chests in a row, as in a recording: a line for each, with its rare things first. */
    private fun chests(context: ClientGameTestContext, fake: FakeSkyBlock) {
        context.input.resizeWindow(2560, 1440)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(6) }
        dig(fake)
        context.waitTicks(5)
        context.takeScreenshot("chat-chests")
        for ((name, width, scale) in listOf(Triple("scale3", 2576, 3), Triple("small", 1280, 3))) {
            // The game breaks the lines anew when the window changes, so the scale comes first.
            context.runOnClient<RuntimeException> { it.options.guiScale().set(scale) }
            context.input.resizeWindow(width, width * 9 / 16)
            context.waitTicks(3)
            context.takeScreenshot("chat-chests-$name")
        }
        context.runOnClient<RuntimeException> { it.options.guiScale().set(6) }
        context.input.resizeWindow(2560, 1440)
        context.waitTicks(3)
        context.runOnClient<RuntimeException> {
            // A long one takes two rows.
            val lines =
                (0 until 90)
                    .mapNotNull(ChatBox::line)
                    .takeWhile { "Only for you" !in it && "mineshaft" !in it }
                    .distinct()
            check(lines.size == CHESTS.size) { "${lines.size} lines for ${CHESTS.size} chests: $lines" }
            check(lines.any { "25 Sludge Juice" in it && "16 Rough Amethyst" in it }) { lines }
            Commands.run("chat adds on")
        }
        // The first of them follows at once, so it adds to the last one.
        dig(fake)
        context.waitTicks(5)
        context.takeScreenshot("chat-chests-sum")
        context.runOnClient<RuntimeException> {
            val lines =
                (0 until 90)
                    .mapNotNull(ChatBox::line)
                    .takeWhile { "Only for you" !in it && "mineshaft" !in it }
                    .distinct()
            check(lines.count { "11 chests" in it } == 1 && lines.none { "10 chests" in it }) { lines }
            Commands.run("chat adds reset")
        }
        // No divider: a second later, before another line, and when the chat window goes off.
        val wait = { ticks: Int, millis: Long ->
            Thread.sleep(millis)
            context.waitTicks(ticks)
        }

        fun told(thing: String) = context.computeOnClient<Boolean, RuntimeException> {
            (0 until 90).mapNotNull(ChatBox::line).any { "Chest" in it && thing in it }
        }

        fun cut(thing: String) = listOf("  §6§lCHEST LOCKPICKED ", "  §a§lREWARDS", "    §a$thing §8x7")
            .forEach(fake::chat)
        cut("Superlite Motor")
        wait(5, 1100)
        check(told("7 Superlite Motor")) { "a chest without a divider vanished" }
        cut("Robotron Reflector")
        fake.chat("§cThere are blocks in the way!")
        wait(5, 0)
        check(told("7 Robotron Reflector")) { "a chest before another line vanished" }
        cut("Control Switch")
        context.waitTicks(3)
        context.runOnClient<RuntimeException> { Commands.run("chat off") }
        context.waitTicks(3)
        check(told("7 Control Switch")) { "a chest vanished with the chat window" }
        context.runOnClient<RuntimeException> { Commands.run("chat on") }
    }

    private companion object {
        val CHESTS = listOf(
            listOf("    §dDiamond Essence §8x4", "    §dGemstone Powder §8x316"),
            listOf(
                "    §aWishing Compass §8x3",
                "    §f\uE010 Rough Ruby Gemstone §8x8",
                "    §f\uE008 Rough Amethyst Gemstone §8x24",
                "    §dGold Essence",
                "    §dGemstone Powder §8x478",
            ),
            listOf(
                "    §f\uE008 Rough Amethyst Gemstone §8x48",
                "    §dDiamond Essence §8x6",
                "    §dGemstone Powder §8x1,056",
                "§a§lSERENDIPITOUS! §2Your Crystal Serendipity attribute doubled your rewards!",
            ),
            listOf(
                "    §a\uE008 Flawed Amethyst Gemstone",
                "    §aSludge Juice §8x25",
                "    §f\uE008 Rough Amethyst Gemstone §8x16",
                "    §dGemstone Powder §8x120",
            ),
            listOf("    §f\uE010 Rough Ruby Gemstone §8x16", "    §aOil Barrel", "    §dGemstone Powder §8x128"),
            listOf("    §f\uE008 Rough Amethyst Gemstone §8x64", "    §dGold Essence §8x3"),
            listOf("    §f\uE010 Rough Ruby Gemstone §8x16", "    §dGemstone Powder §8x317"),
            listOf("    §dGold Essence", "    §dGemstone Powder §8x168"),
            listOf(
                "    §5Treasurite §8x2",
                "    §f\uE053 Rough Jade Gemstone §8x96",
                "    §a\uE053 Flawed Jade Gemstone §8x4",
            ),
            listOf("    §f\uE053 Rough Jade Gemstone §8x104", "    §dGold Essence §8x2"),
        )
        val SPAM = listOf(
            "§f                 §7You have §331,361 §7materials stashed away!",
            "§f               §8(This totals 2 types of materials stashed!)",
            "§f                §3§l>>> §3§lCLICK HERE§b to pick them up! §3§l<<<",
            "§6§lHOLIDAYS! §bTemporarily earn §a30% §bmore skill AND dungeon experience!",
            "§6[Sacks] §a+1,345§e items§e, §c-1,280§e items§e.§8 (Last 11s.)",
            "§bNew day! §eYour §2Lottery §ebuff changed!",
            "§eNew buff§r: §fGain §6+50 Mangrove Fortune§f.",
            "§6§k§lA§r §c§lFIRE SALE §r§6§k§lA\n§c♨ §eSelling multiple items for a limited time!\n" +
                "§c   ♨ §6Tactical Canine Wolf Skin §e(§a1,320 left§e)§c\n" +
                "§c♨ §a§l[WARP] §eTo §dElizabeth §ein the next §c2d 10h 29m §eto grab yours!",
        )
    }
}
