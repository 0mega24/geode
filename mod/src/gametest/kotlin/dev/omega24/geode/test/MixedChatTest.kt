package dev.omega24.geode.test

import dev.omega24.geode.hud.ChatBox
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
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

    private fun clickable(line: String, command: String) =
        Component.literal(line).withStyle { it.withClickEvent(ClickEvent.RunCommand(command)) }

    private companion object {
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
