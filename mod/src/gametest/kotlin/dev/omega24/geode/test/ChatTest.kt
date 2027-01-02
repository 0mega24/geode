package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Modules
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.ChatInput
import dev.omega24.geode.hud.ChatMotion
import dev.omega24.geode.hud.ChatRoom
import dev.omega24.geode.hud.ChatTab
import dev.omega24.geode.hud.OpenTabs
import dev.omega24.geode.mixin.ChatAccessor
import dev.omega24.geode.ui.TabWriter
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.contents.ObjectContents

/** Recorded chat: it stays under a long scoreboard card, spam is small, nothing is lost and a right click copies. */
class ChatTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock
    private val sent = ArrayList<String>()

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        ClientSendMessageEvents.COMMAND.register { sent += it }
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            // The events of SkyBlock go by the real clock, and one that is near is a line in the chat.
            context.command("timers off")
            // As the user plays: large text and a long card, which is where the chat went over the card.
            context.window(2576, 1415, 4)
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE, BITS, "§2᠅ §fMithril: §24,012,554")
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
            nucleus()
            spam()
            copy()
            sources()
            boxes()
            hidden()
            channels()
            writing()
            moving()
            reading()
            people()
            levels()
            fights()
            chests()
            context.command("timers on")
        }
    }

    private fun lines() = context.on { (0 until 90).mapNotNull(ChatBox::line) }

    /** A crystal and the bundle of the Nucleus, one line each. */
    private fun nucleus() {
        val divider = "§5§l" + "▬".repeat(64)
        val crystal = listOf(
            "§f                       §r§5§l✦ CRYSTAL FOUND §r§7(1§r§7/5§r§7)",
            "§f                              §r§5Amethyst Crystal",
        )
        val bundle = listOf(
            "  §r§5§lCRYSTAL NUCLEUS LOOT BUNDLE",
            "  §r§a§lREWARDS",
            "    §r§5Jungle Key",
            "    §r§dGemstone Powder §8x4,000",
        )
        for (block in listOf(crystal, bundle)) (listOf(divider) + block + divider).forEach(fake::chat)
        hovers()
        val seen = lines()
        for (start in listOf("Crystal found: Amethyst Crystal", "Nucleus bundle: Jungle Key")) {
            check(seen.count { it.startsWith(start) } == 1) { "not one line of $start: $seen" }
        }
        context.takeScreenshot("chat-nucleus")
    }

    private fun spam() {
        SPAM.forEach(fake::chat)
        repeat(3) { fake.chat("§cThere is no space for that here") }
        fake.chat("§8[§b201§8] §b[MVP§c+§b] Stranger§f: anyone for a mineshaft?")
        waitFor(context, { "the chat has ${ChatBox.line(0)}" }) { "mineshaft" in "${ChatBox.line(0)}" }
        val seen = lines()
        check(seen.count { "no space" in it } == 1 && seen.any { it.endsWith("x3") }) { "not counted: $seen" }
        check(seen.none { "CLICK HERE" in it || "HOLIDAYS" in it }) { "still there: $seen" }
        check(seen.any { it.startsWith("Stash: materials x31,361") }) { "no stash: $seen" }
        context.on { game ->
            val top = game.window.guiScaledHeight - ChatBox.bottom() - ChatBox.height(180)
            check(top >= ChatRoom.leftBottom) { "the chat starts at $top, the card ends at ${ChatRoom.leftBottom}" }
        }
    }

    /** Two messages of the sacks with the same words and other things in them are two, and the same again is one. */
    private fun hovers() {
        for (thing in listOf("Coal", "Ice", "Ice")) {
            val hover = HoverEvent.ShowText(Component.literal(thing))
            fake.chat(Component.literal("§6[Sacks] §r§a+7 §r§eitems").withStyle { it.withHoverEvent(hover) })
        }
        waitFor(context, { "sacks: ${lines()}" }) {
            lines().filter { "+7" in it }.map { it.substringAfter("items") } == listOf(" x2", "")
        }
    }

    private fun open() {
        context.input.pressKey { it.keyChat }
        context.settle()
    }

    /** A right click on the last line, then the first entry of the small menu. */
    private fun copy() {
        open()
        val y = context.on { (it.window.guiScaledHeight - ChatBox.bottom() - 4.0) * it.window.guiScale }
        context.input.setCursorPos(60.0, y)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT)
        context.settle()
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
        // A hidden display may have no clipboard at all.
        val copied = context.on { it.keyboardHandler.clipboard }
        check(copied.isEmpty() || "anyone for a mineshaft" in copied) { "copied: $copied" }
    }

    /** The buttons for players, server and mods show only theirs, and closing the chat shows all again. */
    private fun sources() {
        context.on { Chats.tell("§7Only for you") }
        val (players, server, mods) = ChatTab.PLAIN.map { source ->
            context.on { OpenTabs.only = source }
            // A line that wraps is there once for each part.
            lines().distinct()
        }
        check(players.size == 1 && "mineshaft" in players[0]) { "of players: $players" }
        check("Only for you" in mods && mods.none { "Stash" in it }) { "of mods: $mods" }
        check(server.any { "Stash" in it } && server.none { "mineshaft" in it || "Only" in it }) {
            "of Hypixel: $server"
        }
        context.setScreen { null }
        context.settle()
        check(context.on { OpenTabs.only } == null && lines().size > 3) { "after closing: ${lines()}" }
    }

    /** What you hide by its source is gone, the rest stays, and lines of mods come back. */
    private fun hidden() {
        context.command("rules hide * party, only mods")
        fake.chat("§9Party §8> §b[MVP§c+§b] Stranger§f: a wave for the party")
        fake.chat("§2Guild §8> §b[MVP§c+§b] Stranger§f: a wave for the guild")
        waitFor(context, { "${lines().take(4)}" }) { lines().any { "for the guild" in it } }
        check(lines().none { "for the party" in it || "Only for you" in it }) { "still there: ${lines()}" }
        context.command("rules hide reset")
        check(lines().any { "Only for you" in it }) { "the line of a mod did not come back" }
    }

    private fun unseen() = context.on { OpenTabs.heard.unseen.toMap() }

    /** Each channel has a tab, also when its name does not stand in the line any more, and a tab says what is new. */
    private fun channels() {
        context.command("chat channels short")
        open()
        context.setScreen { null }
        context.settle()
        fake.chat("§9Party §8> §b[MVP§c+§b] Stranger§f: a wave for the party")
        fake.chat("§2Guild §8> §b[MVP§c+§b] Stranger §ejoined.")
        fake.chat("§aYou are now in the §r§6PARTY§r§a channel")
        waitFor(context, { "${lines().take(4)}" }) { lines().any { "are now in" in it } }

        check(unseen() == mapOf(ChatTab.PARTY to 1, ChatTab.GUILD to 1)) { "new: ${unseen()}" }
        open()
        check(context.on { ChatBox.channel() } == "Party") { "you write to ${context.on { ChatBox.channel() }}" }
        context.takeScreenshot("chat-tabs")
        for ((tab, words) in mapOf(ChatTab.PARTY to "wave for the party", ChatTab.GUILD to "joined.")) {
            context.on { OpenTabs.only = tab }
            check(lines().isNotEmpty() && lines().all { words in it || "for the guild" in it }) { "$tab: ${lines()}" }
        }
        check(unseen().isEmpty()) { "still new: ${unseen()}" }
        context.on { OpenTabs.only = ChatTab.PARTY }
        context.takeScreenshot("chat-tabs-party")
        context.window(SMALL, SMALL * 3 / 4, 3)
        context.takeScreenshot("chat-tabs-small")
        context.setScreen { null }
        context.window(2576, 1415, 4)
        context.command("chat channels reset")
    }

    /** A tab stays after closing, gets what you write, and shows another one beside it after a right click. */
    private fun writing() {
        for (switch in SWITCHES) context.command("tabs $switch on")
        alone()
        open()
        context.on { OpenTabs.only = ChatTab.PARTY }
        context.setScreen { null }
        context.settle()
        fake.chat("§9Party §8> §b[MVP§c+§b] Stranger§f: seen without the chat")
        fake.chat("§2Guild §8> §b[MVP§c+§b] Stranger§f: not seen at all")
        fake.chat("§dFrom §b[MVP§c+§b] Stranger§7: a word for you")
        waitFor(context, { "new: ${unseen()}" }) { unseen() == mapOf(ChatTab.GUILD to 1, ChatTab.PRIVATE to 1) }
        check(lines().first().endsWith("seen without the chat")) { "after closing: ${lines()}" }

        open()
        context.input.typeChars("a wave ".repeat(LONG))
        context.settle()
        context.takeScreenshot("chat-tabs-write")
        context.input.pressKey(InputConstants.KEY_RETURN)
        waitFor(context, { "sent: $sent" }) { sent.lastOrNull() == "pc " + "a wave ".repeat(LONG).trim() }

        open()
        press(context.on { it.font.width("AllPl") + 19.0 }, null, InputConstants.MOUSE_BUTTON_RIGHT, TABS)
        check(context.on { OpenTabs.beside } == setOf(ChatTab.PLAYERS)) { "beside: ${OpenTabs.beside}" }
        check(lines().any { "not seen at all" in it } && lines().none { "Stash" in it }) { "both: ${lines()}" }
        context.takeScreenshot("chat-tabs-both")
        context.on { OpenTabs.only = ChatTab.PRIVATE }
        context.input.typeChars("for the first")
        context.settle()
        fake.chat("§dFrom §b[MVP§c+§b] Somebody§7: me too")
        waitFor(context, { "${lines().take(2)}" }) { lines().any { "me too" in it } }
        context.input.pressKey(InputConstants.KEY_RETURN)
        waitFor(context, { "sent: $sent" }) { sent.lastOrNull() == "msg Stranger for the first" }
        for (switch in SWITCHES) context.command("tabs $switch reset")
        check(context.on { OpenTabs.only } == null && OpenTabs.beside.isEmpty()) { "a tab is still open" }
    }

    /** As long as nobody wrote to you, words in the private tab stay in the line, and no other way sends them either. */
    private fun alone() {
        open()
        context.on { OpenTabs.only = ChatTab.PRIVATE }
        context.input.typeChars("not for strangers")
        context.settle()
        context.takeScreenshot("chat-tabs-alone")
        val before = sent.toList()
        context.input.pressKey(InputConstants.KEY_RETURN)
        context.settle()
        val (words, target) = context.on { game -> input(game)?.value to TabWriter.target }
        check(words == "not for strangers" && target == "no messages yet") { "$words, $target" }
        context.on { game -> game.player?.connection?.sendChat("by another way") }
        waitFor(context, { "not told: ${context.on { ChatBox.all.take(3) }}" }) {
            context.on { ChatBox.all.any { "Not sent" in it.string } }
        }
        val said = context.on { game -> ChatBox.all.filter { "<${game.user.name}>" in it.string } }
        check(sent == before && said.isEmpty()) { "sent: $sent, $said" }
        context.on { game -> input(game)?.value = "" }
        context.on { OpenTabs.only = null }
        context.setScreen { null }
    }

    private fun input(game: Minecraft) = game.gui
        .screen()
        ?.children()
        ?.firstNotNullOf { it as? EditBox }

    /** A line slides in and is then in its place, dividers and centered text fit, and a click takes your profile ID. */
    private fun moving() {
        check(context.on { Modules.isRunning("chatlines") }) { "the chat lines are off" }
        context.command("chatlines motion slow")
        context.command("chatlines id on")
        for (topic in listOf("profile", "lines")) context.command("chat $topic full")
        listOf("§b${"▬".repeat(64)}", "§f${" ".repeat(20)}§6§lA title in the middle", "§b${"-".repeat(53)}")
            .forEach(fake::chat)
        fake.chat("§8Profile ID: 01234567-89ab-cdef-0123-456789abcdef")
        waitFor(context, { "${lines().take(2)}" }) { "Profile ID" in lines().first() }

        fun away() = context.on { game ->
            (game.gui.hud.chat as ChatAccessor).`geode$lines`().take(4).map(ChatMotion::slide)
        }
        waitFor(context, { "still away: ${away()}" }) { away().all { it == 0f } }
        fake.wait = 0
        fake.chat("§eA line that comes in from the left")
        waitFor(context, { "nothing moves: ${away()}" }) { away().first() in -HALF..-1f }
        fake.wait = 3
        context.takeScreenshot("chat-slide")
        waitFor(context, { "still away: ${away()}" }) { away().all { it == 0f } }

        open()
        waitFor(context, { "the line you write is still low" }) { context.on { ChatMotion.input() } == 0f }
        press(FIRST, 1, InputConstants.MOUSE_BUTTON_LEFT)
        val written = context.on { game -> input(game)?.value }
        check(written == "01234567-89ab-cdef-0123-456789abcdef") { "the click wrote $written" }
        context.takeScreenshot("chat-fit")
        val rows = lines().take(8)
        check(rows.count { "▬" in it } == 1 && rows.count { "---" in it } == 1) { "a divider wraps: $rows" }
        // What is left in the line would come back as a draft.
        context.on { game -> input(game)?.value = "" }
        context.setScreen { null }
        for (name in listOf("chatlines motion", "chatlines id", "chat profile", "chat lines")) {
            context
                .command("$name reset")
        }
    }

    /** All words of a search count, Enter sends nothing, and a line that is counted again does not take you away. */
    private fun reading() {
        context.command("tabs times 14:05")
        val line = "§cYou can only read this once more"
        fake.chat(line)
        repeat(MANY) { fake.chat("§7Old line number ${it + 1}") }
        waitFor(context, { "${lines().take(2)}" }) { lines().any { "number $MANY" in it } }
        open()
        context.input.typeChars("a draft")
        context.input.holdControl()
        context.input.pressKey(InputConstants.KEY_F)
        context.input.releaseControl()
        context.input.typeChars("number OLD 1")
        context.settle()
        context.takeScreenshot("chat-search")
        check(context.on { ChatBox.hits } == HITS && lines().all { "Old line" in it }) { "found: ${lines()}" }
        context.input.pressKey(InputConstants.KEY_RETURN)
        context.input.pressKey(InputConstants.KEY_ESCAPE)
        val draft = context.on { game -> input(game)?.value }
        check(draft == "a draft" && lines().size > HITS) { "after the search: $draft, ${lines().size} lines" }

        context.on {
            it.gui.hud.chat
                .scrollChat(READ)
        }

        fun lowest() = context.on { ChatBox.at(it.window.guiScaledHeight - ChatBox.bottom() - 4.0)?.string }
        val read = lowest()
        repeat(2) { fake.chat(line) }
        waitFor(context, { "${lines().take(2)}" }) { lines().first().endsWith("x3") }
        check(read != null && lowest() == read) { "you read $read and stand at ${lowest()}" }
        context.takeScreenshot("chat-times")
        context.setScreen { null }
        context.command("tabs times reset")
    }

    /** Pointing at a name shows its command, your own line has your head, and each press sends one thing. */
    private fun people() {
        context.command("tabs yes on")
        val stranger = Component.literal("§b[MVP§c+§b] Stranger§f: who comes along?")
        fake.chat(stranger.withStyle { it.withClickEvent(ClickEvent.RunCommand(PROFILE)) })
        fake.chat("§b[MVP§c+§b] ${context.on { it.user.name }}§f: I do")
        waitFor(context, { "${lines().take(2)}" }) { lines().any { "I do" in it } }
        val (asked, own) = listOf("who comes", "I do").map { words ->
            context.on { ChatBox.all.first { words in it.string } }
        }
        check(PROFILE in "${asked.style.hoverEvent}") { "you see ${asked.style.hoverEvent}" }
        check(own.siblings.first().contents is ObjectContents) { "no head: $own" }

        var tips = 0
        context.on { TallTooltip.seen = { tips++ } }
        open()
        press(FIRST, 1, InputConstants.MOUSE_BUTTON_MIDDLE)
        check(context.on { tips } > 0) { "no hover on the line" }
        press(FIRST, 1, InputConstants.MOUSE_BUTTON_RIGHT)
        context.on { tips = 0 }
        context.settle()
        check(context.on { tips } == 0) { "a hover behind the menu" }
        context.on { TallTooltip.seen = null }
        context.takeScreenshot("chat-player")
        val menu = context.on { FIRST + it.font.width("Copy with formatting") + 22.0 }
        // Of seven choices that end where the line stands that you write the third from below.
        press(menu, null, InputConstants.MOUSE_BUTTON_LEFT, 4 + 13 * 2.5)
        waitFor(context, { "${lines().take(3)}" }) { lines().any { "ah Stranger" in it } }

        val yes =
            Component.literal("§a§l[YES]").withStyle { it.withClickEvent(ClickEvent.RunCommand("/chatprompt a yes")) }
        val no =
            Component.literal(" §c§l[NO]").withStyle { it.withClickEvent(ClickEvent.RunCommand("/chatprompt a no")) }
        fake.chat(Component.literal("§eAnother race? ").append(yes).append(no))
        waitFor(context, { "${lines().take(3)}" }) { lines().any { "Another race" in it } }
        context.takeScreenshot("chat-yes")
        repeat(2) { press(FAR, null, InputConstants.MOUSE_BUTTON_LEFT, FAR) }
        waitFor(context, { "${lines().take(3)}" }) { lines().any { "chatprompt a yes" in it } }
        check(lines().none { "prompt a yes" in it && "x2" in it }) { "sent twice: ${lines().take(4)}" }
        context.setScreen { null }
        context.command("tabs yes reset")
    }

    /** [up] is from what the line that you write stands on; without it, it is the middle of a [line], counted from the lowest. */
    private fun press(x: Double, line: Int?, button: Int, up: Double = 0.0) {
        val (left, top) = context.on { game ->
            val above = line?.let { ChatBox.bottom() + it * 9 + 4.0 } ?: (ChatInput.floor + up)
            listOf(x, game.window.guiScaledHeight - above).map { it * game.window.guiScale }
        }
        context.input.setCursorPos(left, top)
        context.input.pressMouse(button)
        context.settle()
    }

    /** What a level gave stands behind it, and each sign of a stat is as small as its name. */
    private fun levels() {
        LEVEL.forEach(fake::chat)
        fake.chat("§a+5 Kill Combo §3+5☯ Combat Wisdom")
        val said = "Zombie Villager bestiary 4 > 5: +3 Magic Find, +3 Strength, +2% coins, +50% XP Orbs, +1 SkyBlock XP"
        waitFor(context, { "${lines().take(4)}" }) { said in lines() && lines().any { "Combat Wisdom" in it } }
        val high = context.on { game ->
            listOf("☯", "A").map { (game.font.prepareText(it, 0f, 0f, -1, false, 0).bounds() ?: error(it)).height() }
        }
        check(high[0] <= high[1]) { "the sign of Wisdom and a letter are $high high" }
        context.takeScreenshot("chat-levels")
    }

    /** Potions, abilities and an event level are one short line, and nobody near you has died. */
    private fun fights() {
        context.command("chat deaths near")
        FIGHTS.forEach(fake::chat)
        waitFor(context, { "${lines().take(6)}" }) { lines().any { "You were killed" in it } }
        val seen = lines()
        check(seen.none { "Stranger was killed" in it || "LEVEL UP" in it }) { "still there: $seen" }
        listOf("Effect: Strength VIII - by Stranger", "Implosion x3 - 1,234,567.8", "Anita's Talisman: +25").forEach {
            check(seen.any { line -> it in line }) { "no $it: $seen" }
        }
        context.takeScreenshot("chat-fights")
        context.command("chat deaths reset")
    }

    /** With two boxes, people are in the lower one. */
    private fun boxes() {
        context.command("chat split boxes")
        open()
        val (person, server) = context.on { game ->
            fun lowest() = "${ChatBox.at(game.window.guiScaledHeight - ChatBox.bottom() - 4.0)?.string}"
            var above = ""
            ChatBox.upper { above = lowest() }
            lowest() to above
        }
        check("mineshaft" in person && "mineshaft" !in server && server != "null") { "$person / $server" }
        fake.wait = 0
        repeat(MANY) { fake.chat("§8[§b201§8] §b[MVP§c+§b] Stranger§f: line ${it + 1} of a long talk") }
        fake.wait = 3
        waitFor(context, { "${lines().take(2)}" }) { lines().any { "line $MANY" in it } }

        fun read() = context.on { ChatBox.at(it.window.guiScaledHeight - ChatBox.bottom() - 4.0)?.string }
        context.on {
            it.gui.hud.chat
                .scrollChat(READ)
        }
        val before = read()
        fake.chat("§eA line of the server for the other box")
        waitFor(context, { "${lines().take(2)}" }) { lines().first().endsWith("other box") }
        check("of a long talk" in "$before" && read() == before) { "you read $before and stand at ${read()}" }
        context.setScreen { null }
        context.command("chat split reset")
    }

    /** A line for each chest with its rare things first, one sum when you want it, and none is lost. */
    private fun chests() {
        fun told() = lines().filter { "hest" in it }.distinct()
        context.command("chat adds off")
        dig()
        waitFor(context, { "${told().size} of ${CHESTS.size} chests: ${told()}" }) { told().size == CHESTS.size }
        check(told().any { "Sludge Juice x25" in it && "Rough Amethyst x16" in it }) { "${told()}" }
        context.command("chat adds on")
        dig()
        // The first of them follows at once, so it adds to the last one.
        waitFor(context, { "no sum: ${told()}" }) { told().count { "Chests x11" in it } == 1 }
        check(told().none { "Chests x10" in it }) { "a sum stands twice: ${told()}" }
        context.command("chat adds reset")

        // No divider: a second later, before another line, and when the chat window goes off.
        fun isTold(thing: String) {
            val cut = Dates.now()
            waitFor(context, { "$thing x7 vanished: ${told()}" }) { told().any { "$thing x7" in it } }
            check(Dates.now() - cut < SOON_MS) { "$thing came ${Dates.now() - cut} ms late" }
        }
        cut("Superlite Motor")
        isTold("Superlite Motor")
        cut("Robotron Reflector")
        fake.chat("§cThere are blocks in the way!")
        isTold("Robotron Reflector")
        cut("Control Switch")
        context.command("chat off")
        isTold("Control Switch")
        context.command("chat on")
    }

    private fun cut(thing: String) = atOnce("  §6§lCHEST LOCKPICKED ", "  §a§lREWARDS", "    §a$thing §8x7")

    private fun dig() {
        val line = "§e§l" + "▬".repeat(64)
        for (chest in CHESTS) {
            val head = listOf("§aYou uncovered a treasure chest!", line, "  §6§lCHEST LOCKPICKED ", "  §a§lREWARDS")
            atOnce(*(head + chest + line).toTypedArray())
        }
    }

    /** As Hypixel sends a chest: all of it together. A line that comes a second later is no longer a part of it. */
    private fun atOnce(vararg lines: String) {
        fake.wait = 0
        lines.forEach(fake::chat)
        fake.wait = 3
        context.settle()
    }

    private companion object {
        const val PROFILE = "/viewprofile 01234567-89ab-cdef-0123-456789abcdef"
        const val FIRST = 60.0

        /** Less than half of the way that a line slides. */
        const val HALF = 120f
        const val FAR = 200.0

        /** At a GUI scale of 3 the least that the game allows. */
        const val SMALL = 960
        const val MANY = 40

        /** Words for more than the width of the window. */
        const val LONG = 24
        val SWITCHES = listOf("keep", "send", "combine")

        /** The middle of the upper row of tabs: two rows, 20 lines and what you write are below its top. */
        const val TABS = 217.0

        /** 1, 10 to 19, 21 and 31. */
        const val HITS = 13
        const val READ = 9

        val LEVEL = listOf(
            "§f                                  §6§lBESTIARY",
            "§f                         §b§lZombie Villager §7§8IV §8➡§b §bV",
            "§f                                  §6§lREWARDS",
            "§f                      §8+§a3 Zombie Villager §b\uE01A Magic Find",
            "§f                       §8+§a3 Zombie Villager §c\uE00D Strength",
            "§f                          §8+§62% §aZombie Villager §7coins",
            "§f                    §a+50% §7chance for extra §aXP Orbs",
            "§f                               §8+§b1 SkyBlock XP",
            "§3§l" + "▬".repeat(64),
        )
        val FIGHTS = listOf(
            "§a§lBUFF! §fYou were splashed by §b[MVP§c+§b] Stranger §fwith §r§cStrength VIII§r§f! " +
                "Press TAB or type /effects to view your active effects!",
            "§7Your Implosion hit §r§c3 §r§7enemies for §r§c1,234,567.8 §r§7damage.",
            "§e[NPC] Jacob§f: §rYour §9Anita's Talisman §fis giving you §6+25☘ Carrot Fortune §fduring the contest!",
            "§f                       §r§6§k#§r§6 LEVEL UP! §r§6§k#",
            "§f                    §r§7You are now §r§aEvent Level 5§r§7!",
            "§c ☠ §r§7§bStranger§r§7 was killed by Zealot§r§7.",
            "§c ☠ §r§7You were killed by Zealot§r§7.",
        )

        /** A cut chest is told after one second. */
        const val SOON_MS = 2000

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
        )
    }
}
