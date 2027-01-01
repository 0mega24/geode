package dev.omega24.geode.test

import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.Hud
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.world.item.Items

/** A kind that you want as a toast is no line in the chat but a small alert; without alerts it is a small line. */
class ToastTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            context.window(1920, 1056, 3)
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE, BITS)
            waitFor(context, { "not on SkyBlock" }) { context.on { ChatBox.isOurs } }
            toasts(context, fake)
        }
    }

    private fun pickups(context: ClientGameTestContext) = height(context, "pickups")

    private fun height(context: ClientGameTestContext, part: String) =
        context
            .on {
                Hud.drawn.entries
                    .firstOrNull { it.key.name == part }
                    ?.value
                    ?.height() ?: 0
            }.takeIf { it > 0 }

    /** Three cards leave, and those below them go up over many heights and not in three steps. */
    private fun glide(context: ClientGameTestContext) {
        val heights = mutableListOf<Int>()
        waitFor(context, { "the toasts stay: $heights" }) {
            height(context, "notes")?.let(heights::add) == null
        }
        check(heights.toSet().size > CARDS * 2) { "they jump: ${heights.distinct()}" }
        check(heights == heights.sortedDescending()) { "they go down again: ${heights.distinct()}" }
    }

    private fun toasts(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun lines() = context.on { ChatBox.all.indices.mapNotNull(ChatBox::line) }
        for (kind in listOf("rewards", "stash", "safari")) context.command("chat $kind toast")
        val claim = listOf(
            "§f  §r§6§lFARMING CONTEST REWARDS CLAIMED",
            "§f   §r§7» §aSunflower §7Contest on Autumn 31st, Year 472",
            "§f  §r§a§lREWARDS",
            "§f    §r§aJacob's Ticket §8x271",
            "§f    §r§81x §9Turbo-Cacti I Book",
            "§f    §r§8+§68 gold medals",
            "§f    §r§8+§b2,293 Bits",
        )
        val catch = "§a§lCAPTURE! §7You caught a §fShyworm§7 and gained 2x §fShyworm Shard§7!"
        val stash = "§f                 §7You have §31,361 §7materials stashed away!"
        fake.chat(stash)
        fake.chat(catch)
        claim.forEach(fake::chat)
        waitFor(context, { "only ${Fits.all(context)}" }) { Hud.drawn.keys.any { it.name == "notes" } }
        repeat(4) { context.settle() }
        val seen = Fits.all(context)
        for (words in listOf("Contest rewards", "Shyworm Shard", "Stash")) check(words in seen) { "no $words: $seen" }
        check(lines().none { "stashed" in it || "CAPTURE" in it || "Contest" in it }) { "in the chat too: ${lines()}" }
        check(pickups(context) == null) { "the shard is in the toast and in the list" }
        context.takeScreenshot("chat-toasts")
        glide(context)
        var picture = 0
        context.film("toasts", 9.0) {
            fake.give(9, FakeSkyBlock.item(Items.BEDROCK, "BEDROCK", "§fBedrock").copyWithCount(1 + picture / 8))
            when (picture++) {
                0 -> fake.chat(stash)
                2 -> fake.chat(catch)
                4 -> claim.forEach(fake::chat)
            }
        }
        context.command("alerts off")
        fake.chat(catch)
        waitFor(context, { "without alerts it is lost: ${lines().take(4)}" }) { lines().any { "Shyworm Shard" in it } }
        waitFor(context, { "without a toast the list has no shard" }) { pickups(context) != null }
        context.command("alerts on")
        for (kind in listOf("rewards", "stash", "safari")) context.command("chat $kind reset")
    }

    private companion object {
        const val CARDS = 3
    }
}
