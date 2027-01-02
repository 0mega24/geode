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
            levels()
            gains()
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

    /** It is there once, the last, whatever came between, and as large as the rest. */
    private fun cooldown() {
        for (seconds in 9 downTo 7) {
            fake.chat("§cYour Pickaxe ability is on cooldown for ${seconds}s.")
            fake.chat("§8[§b201§8] §b[MVP§c+§b] Stranger§f: $seconds more")
        }
        waitFor(context, { "${messages().take(6)}" }) { "7 more" in messages().first() }
        val told = context.on { ChatBox.all.filter { "on cooldown" in it.string } }
        check(told.size == 1 && "7s" in told[0].string) { "not one line: $told" }
        check(!told[0].isSmall()) { "it is small" }
    }

    /** Each step of a crop is one line with its click and all of its block; whole, no line of it counts as a repeat. */
    private fun levels() {
        fun blocks(end: String) {
            for ((crop, lines) in CROPS) {
                fake.chat(LINE)
                fake.chat(clickable("  §b§lGARDEN MILESTONE §3$crop", MILESTONES))
                lines.forEach(fake::chat)
                fake.chat(LINE)
            }
            fake.chat("§8[§b201§8] §b[MVP§c+§b] Stranger§f: $end")
            waitFor(context, { "${messages().take(6)}" }) { end in messages().first() }
        }
        blocks("what a harvest")
        context.takeScreenshot("chat-levels")
        val seen = messages().take(3)
        check("Moonflower milestone 22 > 23: +230 Garden XP" in seen[1]) { "not one line each: $seen" }
        check("Sunflower milestone 20 > 21: +210 Garden XP" in seen[2]) { "not one line each: $seen" }
        val style = context.on { ChatBox.all[2].style }
        check(style.clickEvent == ClickEvent.RunCommand(MILESTONES)) { "it clicks ${style.clickEvent}" }
        for (part in listOf("20➜§321", "Milestone 22 in", "while you were offline", "+§b1 SkyBlock XP")) {
            check(part in "${style.hoverEvent}") { "no $part in ${style.hoverEvent}" }
        }
        context.command("chat milestones full")
        blocks("and one more")
        context.takeScreenshot("chat-levels-full")
        val whole = messages().take(13)
        check(whole.count { it.endsWith("+§b1 SkyBlock XP") } == 2) { "counted with another block: $whole" }
        check(whole.none { " §8x" in it || " x2" in it }) { "counted with another block: $whole" }
        context.command("chat milestones reset")
    }

    /** What a level gave stands behind it. All lines have one size, until you want those of Geode small. */
    private fun gains() {
        context.window(2576, 1415, 4)
        LEVEL.forEach(fake::chat)
        fake.chat("§a+5 Kill Combo §3+5☯ Combat Wisdom")
        context.settle()
        context.takeScreenshot("chat-level-gains")
        val said = "Zombie Villager bestiary 4 > 5: +3 Magic Find, +3 Strength, +2% coins, +50% XP Orbs, +1 SkyBlock XP"
        waitFor(context, { "${messages().take(4)}" }) {
            messages().take(2).let { said in it && "Combat Wisdom" in it[0] }
        }
        val (combo, level) = context.on { ChatBox.all.take(2) }
        check(!combo.isSmall() && !level.isSmall()) { "not as large as the rest: $combo, $level" }
        context.command("chatlines small on")
        fake.chat("§a+10 Kill Combo §3+5☯ Combat Wisdom")
        waitFor(context, { "${messages().take(4)}" }) { "+10 Kill" in messages().first() }
        check(context.on { ChatBox.all.first() }.isSmall()) { "small is on and the line is large" }
        context.command("chatlines small reset")
        val high = context.on { game ->
            listOf("☯", "A").map { (game.font.prepareText(it, 0f, 0f, -1, false, 0).bounds() ?: error(it)).height() }
        }
        check(high[0] <= high[1]) { "the sign of Wisdom and a letter are $high high" }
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
        val lines = context.on { (it.gui.hud.chat as ChatAccessor).`geode$lines`().toList() }
        check(lines.any { !it.endOfEntry() }) { "no line wraps" }
    }

    private fun Component.isSmall() = toFlatList().any { it.style.font == ChatBox.SMALL }

    private fun clickable(line: String, command: String) =
        Component.literal(line).withStyle { it.withClickEvent(ClickEvent.RunCommand(command)) }

    private companion object {
        const val SCALE = 3
        const val CHAT_HEIGHT = 90

        /** In units of the GUI. */
        val SIZES = listOf(640 to 360, 480 to 264, 320 to 240)
        const val REWARDS = "/vieweventrewards"
        const val STASH = "/pickupstash"
        const val MILESTONES = "/cropmilestones"
        val LINE = "§3§l" + "▬".repeat(64)
        val CROPS = mapOf(
            "Sunflower §8XX➜§3XXI" to crop("§6Milestone XXII in §a400k Sunflowers", 210),
            "Moonflower §8XXII➜§3XXIII" to crop("§6Milestone XXIV in §a650k Moonflowers", 230),
        )

        private fun crop(next: String, xp: Int) = listOf(
            "  $next",
            "   §b§lCO-OP » §7Unlocked while you were offline",
            "  §a§lREWARDS",
            "    §8+§2$xp §7Garden Experience",
            "    §8+§350,000 §7Farming Experience",
            "    §8+§b1 SkyBlock XP",
        )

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
        val WATCHDOG = listOf(
            "§4[WATCHDOG ANNOUNCEMENT]",
            "§fWatchdog has banned §c§l3,318§f players in the last 7 days.",
            "§fStaff have banned an additional §c§l7,624§f in the last 7 days.",
            "§cBlacklisted modifications are a bannable offense!",
        )
    }
}
