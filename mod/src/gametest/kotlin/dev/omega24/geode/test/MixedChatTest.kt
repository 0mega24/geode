package dev.omega24.geode.test

import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.GameHud
import dev.omega24.geode.mixin.ChatAccessor
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component

/** Recorded lines as they come one after the other: what Hypixel says again stands once, and its click is never lost. */
class MixedChatTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            // The events of SkyBlock go by the real clock, and one that is near is a line in the chat.
            context.command("timers off")
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE, BITS)
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows")
            claims()
            cooldown()
            for ((width, height) in SIZES) {
                context.window(width * SCALE, height * SCALE, SCALE)
                hearts()
                starts()
            }
            context.command("timers on")
        }
    }

    /** All messages, the newest first. */
    private fun messages() = context.on { ChatBox.all.map(Component::getString) }

    private fun claims() {
        WATCHDOG.forEach(fake::chat)
        repeat(2) {
            fake.chat(clickable("§f                  §7You have §a1 §7unclaimed event reward!", REWARDS))
            fake.chat(clickable("§f                     §6§l>>> §6§lCLICK HERE§e to claim! §6§l<<<", REWARDS))
            fake.chat("§f       §cEvent rewards are deleted after 10 SkyBlock years!")
            fake
                .chat(
                    clickable(
                        "§eOne or more items didn't fit in your inventory and were added to your item stash!",
                        STASH,
                    ),
                )
        }
        fake.chat("§8[§b201§8] §b[MVP§c+§b] Stranger§f: [WATCHDOG ANNOUNCEMENT]")
        waitFor(context, { "${messages().take(4)}" }) { "WATCHDOG" in messages().first() }
        val seen = messages()
        check(seen.none { "Blacklisted" in it || "have banned" in it }) { "an announcement: $seen" }
        check(seen.count { "WATCHDOG" in it } == 1) { "not only the player: $seen" }
        for ((line, click) in mapOf("Unclaimed event reward" to REWARDS, "Inventory full" to STASH)) {
            check(seen.count { line in it } == 1) { "not one line of $line: $seen" }
            val style = context.on { ChatBox.all.first { line in it.string }.style }
            check(style.clickEvent == ClickEvent.RunCommand(click)) { "$line clicks ${style.clickEvent}" }
            if (click == REWARDS) check("10 SkyBlock years" in "${style.hoverEvent}") { "you see ${style.hoverEvent}" }
        }
        check(seen.none { "10 SkyBlock years" in it || "CLICK HERE" in it }) { "still there: $seen" }
    }

    /** It is small and only the last, whatever came between. */
    private fun cooldown() {
        for (seconds in 9 downTo 7) {
            fake.chat("§cYour Pickaxe ability is on cooldown for ${seconds}s.")
            fake.chat("§8[§b201§8] §b[MVP§c+§b] Stranger§f: $seconds more")
        }
        waitFor(context, { "${messages().take(6)}" }) { "7 more" in messages().first() }
        val told = context.on { ChatBox.all.filter { "on cooldown" in it.string } }
        check(told.size == 1 && "7s" in told[0].string) { "not one line: $told" }
        check(told[0].style.font == ChatBox.SMALL) { "it is large" }
    }

    /** The ground of the chat ends before the hearts of the game, or above them. */
    private fun hearts() = context.on { game ->
        val (width, height) = game.window.guiScaledWidth to game.window.guiScaledHeight
        val hearts = ScreenRectangle(width / 2 - 91, height - 39, 81, 9)
        val high = ChatBox.height(CHAT_HEIGHT)
        val chat = ScreenRectangle(0, height - ChatBox.bottom() - high, ChatBox.right, high)
        check(GameHud.hasHearts && high > 0) { "nothing to see in $width x $height" }
        check(!chat.overlaps(hearts)) { "$chat is on $hearts in $width x $height" }
    }

    /** However many lines come after it, the highest in view is never the rest of a message. */
    private fun starts() {
        repeat(6) {
            fake.chat("§8[§b201§8] §b[MVP§c+§b] Stranger§f: number $it of a talk with more words than one line has")
        }
        repeat(8) { count ->
            fake.chat("§7Short $count")
            waitFor(context, { "${messages().take(2)}" }) { "Short $count" in messages().first() }
            context.on { game ->
                val chat = game.gui.hud.chat
                val lines = (chat as ChatAccessor).`geode$lines`()
                check(lines.size > chat.linesPerPage && chat.linesPerPage > 0) { "only ${lines.size} lines" }
                check(lines[chat.linesPerPage].endOfEntry()) {
                    "the view starts inside ${ChatBox.line(chat.linesPerPage)}"
                }
            }
        }
        check(context.on { ChatBox.width(CHAT_WIDTH) < CHAT_WIDTH }) { "no line wraps" }
    }

    private fun clickable(line: String, command: String) =
        Component.literal(line).withStyle { it.withClickEvent(ClickEvent.RunCommand(command)) }

    private companion object {
        const val SCALE = 3
        const val CHAT_HEIGHT = 90
        const val CHAT_WIDTH = 320

        /** In units of the GUI. */
        val SIZES = listOf(640 to 360, 480 to 264, 320 to 240)
        const val REWARDS = "/vieweventrewards"
        const val STASH = "/pickupstash"
        val WATCHDOG = listOf(
            "§4[WATCHDOG ANNOUNCEMENT]",
            "§fWatchdog has banned §c§l3,318§f players in the last 7 days.",
            "§fStaff have banned an additional §c§l7,624§f in the last 7 days.",
            "§cBlacklisted modifications are a bannable offense!",
        )
    }
}
