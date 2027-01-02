package dev.omega24.geode.test

import com.mojang.authlib.GameProfile
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.game.Countdowns
import dev.omega24.geode.game.Due
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.StorageContents
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.mixin.ChatAccessor
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.player.RemotePlayer
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.protocol.game.ClientboundTabListPacket
import net.minecraft.world.entity.projectile.FishingHook
import java.util.UUID

/** Coordinates in chat stand in the world, a click on a button sends one command, and old lines show while you hold a key. */
class PartyTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        val sent = ArrayList<String>()
        ClientSendMessageEvents.COMMAND.register { sent += it }
        context.input.resizeWindow(2576, 1415)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(4) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bJungle Temple", "§2᠅ §fMithril: §24,012,554", PURSE)
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows")
            // SkyBlock has nothing below 0, where the ground of this world is.
            world.server.runCommand("execute at @a run fill ~-3 69 ~-3 ~3 69 ~3 stone")
            world.server.runCommand("execute as @a at @s run tp @s ~ 70 ~ 0 0")
            context.waitTicks(10)
            context.runOnClient<RuntimeException> {
                Commands.run("party buttons on")
                Commands.run("rule add slain by > hide")
                Commands.run("rule add /^(\\w+) wants to trade/ > note &e$1 wants to trade")
                val at = it.player!!.blockPosition()
                fakeAt = "x: ${at.x + 3}, y: ${at.y + 2}, z: ${at.z + 14}" to
                    "x: ${at.x - 90}, y: ${at.y + 20}, z: ${at.z + 400}"
            }
            repeat(12) { fake.chat("§7An older line, number $it") }
            fake.chat("${" ".repeat(13)}§a§lNICE! §fPlayers pooled a total of §6871 §ftickets!")
            fake.chat("§7Stranger was slain by a Goblin")
            fake.chat("§eStranger wants to trade")
            fake.chat("§8[§b201§8] §b[MVP§c+§b] Digger§f: ${fakeAt.first} | Mines of Divan")
            fake.chat("§9Party §8> §a[VIP] Friend§f: ${fakeAt.second}")
            fake.chat("§9Party §8> §a[VIP] Friend§f: see https://i.imgur.com/abc.png")
            fake.chat("§9Party §8> §a[VIP] Friend§f: !coords")
            context.waitTicks(5)
            context.takeScreenshot("party-waypoints")
            val lines =
                context.computeOnClient<List<String>, RuntimeException> { List(6) { ChatBox.line(it).orEmpty() } }
            check(lines.none { "slain" in it }) { "the rule hid nothing: $lines" }
            check(BUTTON in lines[0]) { "no button in ${lines[0]}" }

            context.input.holdKey(InputConstants.KEY_Z)
            context.waitTicks(3)
            context.takeScreenshot("party-peek")
            context.input.releaseKey(InputConstants.KEY_Z)

            button(context, sent)
            hidden(context, fake)
            pings(context, fake, sent)
            timers(context, fake)
            streams(context, fake)
            context.runOnClient<RuntimeException> {
                Commands.run("party buttons reset")
                Commands.run("rule remove 2")
                Commands.run("rule remove 1")
            }
        }
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
        context.input.resizeWindow(1920, 1056)
    }

    /** A narrow chat breaks it, and each of its parts sends the same. */
    private fun button(context: ClientGameTestContext, sent: MutableList<String>) {
        context.on { it.options.chatWidth().set(0.6) }
        for (row in 0..1) {
            sent.clear()
            context.input.pressKey { it.keyChat }
            context.waitTicks(3)
            val (x, y) = context.on { it.partOfButton(row) }
            context.input.setCursorPos(x, y)
            context.waitTicks(2)
            context.takeScreenshot("party-chat-$row")
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            waitFor(context, { "the click on row $row sent $sent" }) { sent.isNotEmpty() }
            check(sent.single().startsWith("pc x: ")) { "the click on row $row sent $sent" }
            context.setScreen { null }
            context.waitTicks(3)
        }
        context.on { it.options.chatWidth().set(1.0) }
    }

    /** The middle of what can be clicked in this [row] of its message, counted from the lowest, in pixels of the window. */
    private fun Minecraft.partOfButton(row: Int): Pair<Double, Double> {
        val before = Component.empty()
        val button = Component.empty()
        val lines = (gui.hud.chat as ChatAccessor).`geode$lines`()
        // The server of the test answers each click with a line.
        val at = lines.indexOfFirst { BUTTON in it.parent().content().string } + row
        lines[at].content().accept { _, style, letter ->
            val part = if (style.clickEvent == null) before else button
            part.append(Component.literal(Character.toString(letter)).withStyle(style))
            true
        }
        check(button.siblings.isNotEmpty()) { "no part of the button behind '${before.string}'" }
        val x = CHAT_LEFT + font.width(before) + font.width(button) / 2.0
        val y = window.guiScaledHeight - ChatBox.bottom() - at * LINE - LINE / 2.0
        return x * window.guiScale to y * window.guiScale
    }

    /** One press sends the block you look at; a place from a friend has its word and goes away by itself. */
    private fun pings(context: ClientGameTestContext, fake: FakeSkyBlock, sent: MutableList<String>) {
        sent.clear()
        context.runOnClient<RuntimeException> {
            it.player!!.xRot = 40f
            Commands.run("party ping key.keyboard.n")
        }
        // Not faster than a person could send two lines.
        context.waitTicks(10)
        context.input.pressKey(InputConstants.KEY_N)
        context.waitTicks(2)
        check(sent.singleOrNull()?.matches(Regex("pc x: -?\\d+, y: -?\\d+, z: -?\\d+ look here")) == true) {
            "the key sent $sent"
        }
        fake.chat("§9Party §8> §a[VIP] Friend§f: ${fakeAt.first} look here")
        context.waitTicks(2)

        fun goal() = context.computeOnClient<String?, RuntimeException> { Waypoints.goal?.name }
        check(goal() == "Friend: look here") { "the goal is ${goal()}" }
        context.takeScreenshot("party-ping")
        context.runOnClient<RuntimeException> {
            Commands.run("coords clear")
            Commands.run("party ping reset")
        }
    }

    /** Names go from the screen, and only from there. */
    private fun streams(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun run(line: String) = context.computeOnClient<String, RuntimeException> { Commands.run(line) }
        run("privacy on")
        fake.tab(
            "         §aPlayers §f(1)",
            "§8[§b209§8] §bNeighbour §6ᛝ",
            "",
            "               §3Info",
            "§bArea: §7Crystal Hollows",
            " Server: §8m12AB",
        )
        fake.sidebar("§701/02/26 §8m12AB", " §7⏣ §bJungle Temple", PURSE)
        fake.chat("§8[§b201§8] §b[MVP§c+§b] Digger§f: hello Neighbour, are you in m12AB?")
        context.waitTicks(5)
        context.input.holdKey(InputConstants.KEY_TAB)
        context.waitTicks(3)
        context.takeScreenshot("privacy")
        context.input.releaseKey(InputConstants.KEY_TAB)
        val (names, hidden) = context.computeOnClient<Pair<List<Int>, List<Int>>, RuntimeException> { game ->
            listOf("Digger", "Friend", "Neighbour").map(game.font::width) to
                (1..9).map { game.font.width("Player$it") }
        }
        // Friend spoke before it was on, Neighbour only stands in the tab list.
        check(names.all { it in hidden }) { "a name is still drawn: $names, not $hidden" }
        val line = context.computeOnClient<String?, RuntimeException> { ChatBox.line(0) }
        check(line != null && "Digger" in line) { "the text itself changed: $line" }
        run("privacy off")
        check(context.computeOnClient<Int, RuntimeException> { it.font.width("Neighbour") } !in hidden) {
            "it stays on"
        }

        run("clipboard on")
        val copied = run("copy tab")
        check("Copied" in copied) { "copy says $copied" }
        run("clipboard reset")
        val day = Regex("""\d{4}-\d\d-\d\d""").find(run("restore"))?.value ?: error("no copy: ${run("restore")}")
        val back = run("restore $day")
        check("Settings loaded from" in back) { "restore says $back" }
        check("share take" in run("share")) { "share says ${run("share")}" }
        transfer(context, fake)
    }

    /** What you lost after the export is back after the import, at once, and every module runs as before. */
    private fun transfer(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun run(line: String) = context.on { Commands.run(line) }

        fun running() = context.on { Modules.all().map { it.module.id }.filter(Modules::isRunning) }
        fake.chat("§aYou are playing on profile: §eMango")
        waitFor(context, { "no profile" }) { StorageContents.profile.isNotEmpty() }
        run("goals add 80 Flawless Ruby")
        val (goals, modules) = context.on { Goals.all } to running()
        val file = run("export settings").substringAfterLast('/')
        run("goals remove ${goals.single().item}")
        run("goals add 7 Glacite Jewel")
        val answer = run("import $file")
        check("Progress loaded from" in answer) { answer }
        check(context.on { Goals.all } == goals) { "the goals are ${context.on { Goals.all }}" }
        val copy = answer.substringAfter("backups/").substringBefore('\n')
        val before = dataDir
            .resolve("backups/$copy/stock")
            .toFile()
            .walk()
            .filter { it.name == "goals.json" }
        check(before.any { "Glacite Jewel" in it.readText() }) { "the copy $copy is not what was there: $answer" }
        check(running() == modules) { "not all modules run again: ${modules - running().toSet()}" }
        check("No file" in run("import ../$file")) { "it takes a file from elsewhere" }
        run("goals remove ${goals.single().item}")
    }

    /** Two sources in one list, each told once, and the list is still there after the module comes back. */
    private fun timers(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun run(line: String) = context.computeOnClient<String, RuntimeException> { Commands.run(line) }
        fake.tab(
            "§b§lInfo",
            "Area: §bCrystal Hollows",
            "",
            "§9§lForges:",
            " 1) §9Refined Mithril§7: §e3h",
            " 2) §9Refined Mithril§7: §e3h",
        )
        fake.send(
            ClientboundTabListPacket(
                Component.empty(),
                Component
                    .literal("\nYou have a God Potion active! 5 minutes\n\nCookie Buff\nNot active! Obtain booster"),
            ),
        )
        due(context, fake)
        fake.tab(
            "§b§lInfo",
            "Area: §bCrystal Hollows",
            "",
            "§9§lForges:",
            " 1) §9Refined Mithril§7: §aReady!",
            " 2) §9Refined Mithril§7: §aReady!",
            " 3) §9Refined Diamond§7: §aReady!",
            " 4) §9Refined Titanium§7: §e2h",
        )
        context.waitTicks(25)
        context.takeScreenshot("timers")
        val line = context.computeOnClient<String?, RuntimeException> { ChatBox.line(0) }
        check(line != null && "Forge ready 3/4: Refined Mithril x2, Refined Diamond" in line) { "the chat says $line" }
        run("timers off")
        run("timers on")
        context.waitTicks(22)
        check("Bread" in run("timer")) { "the list is gone: ${run("timer")}" }
        check(context.computeOnClient<String?, RuntimeException> { ChatBox.line(0) } == line) { "told twice" }
        run("timer stop Bread")
        run("timers next reset")
        minions(context)
    }

    /** From the chat, the tab list, the calendar and yourself, all in one list. */
    private fun due(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun run(line: String) = context.computeOnClient<String, RuntimeException> { Commands.run(line) }
        fake.chat("§r§b⚑ The Mithril Gourmand event is active for 10 minutes!")
        fake.chat("§r§a§lBUFF! §fYou splashed yourself with §r§bWisp's Ice-Flavored Water I§r§f!")
        fake.chat("§r§cYou may only buy up to 640 of this item each day!§r")
        run("timers next 6")
        run("timer 1s Tea")
        run("timer 2h Bread")
        context.waitTicks(45)
        val list = run("timer")
        val words =
            listOf(
                "Refined Mithril x2",
                "Mithril Gourmand",
                "God Potion",
                "Bread",
                "Cult of the Fallen Star",
                "Wisp",
                "Shop limit",
            )
        for (word in words) {
            check(word in list) { "$word is not in $list" }
        }
        check(context.computeOnClient<Boolean, RuntimeException> { Countdowns.find("potion")!!.isTold }) { "no alert" }
        check("Tea" !in list) { "Tea is over, but still in $list" }
    }

    /** Two that fill up, one after the other: one message with both, and the first one is gone. */
    private fun minions(context: ClientGameTestContext) {
        fun fill(at: String, name: String) = context.runOnClient<RuntimeException> {
            Countdowns.put(Due("full.$at", name, Dates.now(), "/warp home"))
        }
        fill("1,2,3", "Cow Minion X")
        context.waitTicks(25)
        fill("1,2,4", "Cow Minion X")
        fill("1,2,5", "Cod Minion IX")
        context.waitTicks(25)
        context.takeScreenshot("timers-minions")
        val told = context
            .computeOnClient<List<Component>, RuntimeException> { ChatBox.all }
            .map { it.string }
            .filter { "inion" in it }
        check(told == listOf("Minion: Cow X x2\nMinion: Cod IX")) { "the chat says $told" }
        context.runOnClient<RuntimeException> { listOf("3", "4", "5").forEach { Countdowns.remove("full.1,2,$it") } }
    }

    /** At an NPC, right in front of you and with a rod: strangers go, and your people stay when you want that. */
    private fun hidden(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun shown() = context.on { game ->
            val me = game.player!!
            PEOPLE.filter { name ->
                val player = RemotePlayer(game.level!!, GameProfile(UUID.randomUUID(), name))
                player.setId(-100)
                player.setPos(me.x + 1, me.y, me.z)
                val hook = FishingHook(player, game.level!!, 0, 0)
                hook.setId(-101)
                check(WorldRenderTweaks.hides(player) == WorldRenderTweaks.hides(hook)) {
                    "the bobber of $name is not as its owner"
                }
                !WorldRenderTweaks.hides(player)
            }
        }
        listOf("mobs on", "mobs near 2").forEach(context::command)
        // A test before this one in the same game may have left somebody in it.
        fake.chat("§eYou left the party.")
        val partners = Component.literal("Co-op partners:\n- [MVP+] ${PEOPLE[1]}")
        fake.chat("§b[MVP§c+§b] ${PEOPLE[0]} §ejoined the party.")
        fake.chat(
            Component
                .literal("§aYou are playing on profile: §eCoconut§b (Co-op)")
                .withStyle { it.withHoverEvent(HoverEvent.ShowText(partners)) },
        )
        context.settle()
        check(shown().isEmpty()) { "without the switch these stay: ${shown()}" }
        context.command("mobs keeps on")
        check(shown() == PEOPLE.take(2)) { "with the switch these stay: ${shown()}" }
        // The list is read from the file when the module starts anew.
        listOf("mobs off", "mobs on").forEach(context::command)
        check(shown() == PEOPLE.take(2)) { "after a new start these stay: ${shown()}" }
        fake.chat("§eYou left the party.")
        listOf("mobs keeps reset", "mobs near reset", "mobs off").forEach(context::command)
    }

    private var fakeAt = "" to ""

    private companion object {
        const val BUTTON = "[send coordinates]"
        const val CHAT_LEFT = 4
        const val LINE = 9

        /** In the party, in the co-op, and nobody that you know. */
        val PEOPLE = listOf("Party_Friend", "Coop_Friend", "Stranger")
    }
}
