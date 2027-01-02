package dev.omega24.geode.test

import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.GameHud
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.mixin.ChatAccessor
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** The way from the lobby to your island as it was recorded, and then the open chat: it moves nothing and lies on nothing. */
class OpenChatTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            // The events of SkyBlock go by the real clock, and one that is near is a line in the chat.
            context.command("timers off")
            context.window(2576, 1415, 4)
            arrives()
            repeat(3) { fake.give(9 + it, ItemStack(Items.EMERALD, 64)) }
            repeat(30) { fake.chat("§7An older line, number $it") }
            LINES.forEach(::say)
            for (parts in listOf("off", "on")) {
                for (name in listOf("strip", "grid")) context.command("$name $parts")
                fake.actionBar("§c1,992/2,400\uE010     §a318\uE008     §2192/3k Drill Fuel")
                for ((name, window) in WINDOWS) {
                    context.window(window.first, window.second, window.third)
                    opens("$name, bottom bar $parts", "open-chat-$name-$parts")
                }
            }
            for (line in listOf("strip off", "grid off", "timers on")) context.command(line)
        }
    }

    private fun say(line: Pair<String, String?>) = fake.chat(
        Component.literal(line.first).withStyle { style ->
            line.second?.let { style.withClickEvent(ClickEvent.RunCommand(it)) } ?: style
        },
    )

    private fun messages() = context.on { ChatBox.all.map(Component::getString) }

    /** What was said in the lobby and on the way is as short as on SkyBlock, and its click is not lost. */
    private fun arrives() {
        fake.brand()
        fake.noSidebar()
        say(LOBBY.first())
        fake
            .sidebar(
                listOf("§707/01/27  §8L4", "§fRank: §bMVP", "§ewww.hypixel.net").map(Component::literal),
                "§e§lHYPIXEL",
            )
        LOBBY.drop(1).forEach(::say)
        fake.noSidebar()
        BANK.forEach { say(it to null) }
        fake.sidebar(" §7⏣ §aYour Island", PURSE, BITS)
        fake.tab("§b§lInfo", "Area: §bPrivate Island")
        LINES.forEach(::say)
        waitFor(context, { "${messages()}" }) { messages().any { "collect" in it } && context.on { ChatBox.isOurs } }
        context.input.pressKey { it.keyChat }
        context.settle()
        context.takeScreenshot("open-chat-arrived")
        val seen = messages()
        for (gone in listOf("Sending to server", "Click here", "CLICK HERE", "-----")) {
            check(seen.none { gone in it }) { "still there: $gone in $seen" }
        }
        check(seen.count { "slid into the lobby" in it } == 2) { "the lobby: $seen" }
        val marked =
            context.on { game -> (game.gui.hud.chat as ChatAccessor).`geode$all`().filter { it.tag() != null } }
        check(marked.isEmpty()) { "a gray line before $marked" }
        for ((head, click) in CLICKS) {
            val line = context.on { ChatBox.all.single { head in it.string } }
            check(line.style.clickEvent == ClickEvent.RunCommand(click)) { "$head clicks ${line.style.clickEvent}" }
            check(line.style.font != ChatBox.SMALL) { "$head is small" }
        }
    }

    /** Where each part stands that the chat does not need the room of. A notice slides in and out by itself. */
    private fun parts() = context.on {
        Hud.drawn
            .filter { (part, at) -> part.zone !in UNDER_CHAT && part.name != "notes" && at.height() > 0 }
            .entries
            .associate { it.key.name to it.value }
    }

    /** The line above the hotbar has to go where it has no room beside the chat. */
    private fun opens(where: String, picture: String) {
        context.setScreen { null }
        context.settle()
        val before = parts()
        val stays = if ("off" in where) setOf("hotbar", "bars") else setOf("strip", "grid", "bars")
        check(before.keys.containsAll(stays)) { "$where: only ${before.keys}" }
        val closed = context.on { ChatBox.bottom() }
        context.input.pressKey { it.keyChat }
        context.settle()
        context.takeScreenshot(picture)
        val low = context.on { ChatBox.bottom() }
        check(low == closed) { "$where: the messages go from $closed to $low" }
        val isOnBar = context.on { Hud.hasStrip && low == Hud.STRIP_HEIGHT }
        check(isOnBar || "on" !in where || "small" in where) { "$where: the chat ends at $low and not on the bar" }
        val after = parts()
        val under =
            context.on { game -> before.filterValues { isOnBar && it.bottom() > game.window.guiScaledHeight - low } }
        check(after.keys.none { it in under }) { "$where: the line that you write is on $under" }
        val line = before["actionbar"]?.takeIf {
            it.width() > context.on { game -> game.window.guiScaledWidth - ChatBox.right }
        }
        val moved = before.filterValues { it !in under.values && it != line }.keys.filter { before[it] != after[it] }
        check(moved.isEmpty()) { "$where: opening the chat moves $moved: $before to $after" }
        context.on { game ->
            val (width, height) = game.window.guiScaledWidth to game.window.guiScaledHeight
            val screen = checkNotNull(game.gui.screen())
            val input = ScreenRectangle(2, screen.height - 14, screen.width - 4, 12)
            val hotbar = ScreenRectangle(width / 2 - 91, height - 22, 182, 22).takeIf { Hud.hasHotbar && !Hud.hasStrip }
            val hearts = ScreenRectangle(width / 2 - 91, height - 39, 81, 9).takeIf { GameHud.hasHearts }
            val others =
                Hud.drawn.entries.associate { it.key.name to it.value } + ("hotbar" to hotbar) + ("hearts" to hearts)
            val (low, high) = ChatBox.bottom() to ChatBox.height(MOST)
            val chat = mapOf(
                "the line that you write" to input,
                "the tabs" to ScreenRectangle(0, height - low, screen.width, input.top() - height + low),
                "the lines" to ScreenRectangle(0, height - low - high, ChatBox.right, high),
            )
            for ((name, at) in others) {
                for ((what, own) in chat) {
                    check(at == null || !at.overlaps(own)) { "$where: $what at $own on $name at $at" }
                }
            }
            check(input.width() >= LEAST) { "$where: no room to write in $input" }
            check(height - ChatBox.bottom() <= input.top()) { "$where: lines on the line that you write" }
            check(ChatBox.height(MOST) in 1..MOST) { "$where: the chat is ${ChatBox.height(MOST)} high" }
        }
    }

    private companion object {
        val UNDER_CHAT = setOf(Zone.LEFT, Zone.LOW)
        val WINDOWS = mapOf(
            "4" to Triple(2576, 1415, 4),
            "5" to Triple(2576, 1415, 5),
            "small" to Triple(960, 720, 3),
        )

        /** The focused height of the game, as it is at first. */
        const val MOST = 180
        const val LEAST = 100
        val LOBBY = listOf(
            "§b[MVP§6+§b] Somebody§f §6slid into the lobby!" to "/viewprofile 1",
            "§aYou have §b4 §aunclaimed leveling rewards!" to "/rewards",
            "§eClick here to view them!" to "/rewards",
            "§aYou have §61 §aunclaimed achievement reward!" to "/achrewards",
            "§eClick here to view it!" to "/achrewards",
            "§b[MVP§c+§b] Stranger§f §6slid into the lobby!" to "/viewprofile 2",
            "§7Sending to server mini1A..." to null,
        )
        val BANK = listOf(
            "§b-----------------------------------------------------",
            "§aYou have just received §6$COINS coins §aas interest in your co-op bank account!",
            "§b-----------------------------------------------------",
        )
        val LINES = listOf(
            "§6HUNT §e- §a5 §eof your §6Hunting Traps §ecaught something!" to "/cb 1",
            "§7[§eClick here to collect them.§7]" to "/cb 1",
            "§f                  §7You have §a1 §7unclaimed event reward!" to "/vieweventrewards",
            "§f                     §6§l>>> §6§lCLICK HERE§e to claim! §6§l<<<" to "/vieweventrewards",
            "§f       §cEvent rewards are deleted after 10 SkyBlock years!" to null,
        )
        val CLICKS = mapOf(
            "Unclaimed leveling rewards" to "/rewards",
            "Unclaimed achievement reward" to "/achrewards",
            "Unclaimed event reward" to "/vieweventrewards",
            "Hunting Traps" to "/cb 1",
        )
    }
}
