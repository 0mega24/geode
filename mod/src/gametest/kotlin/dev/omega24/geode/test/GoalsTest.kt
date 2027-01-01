package dev.omega24.geode.test

import dev.omega24.geode.core.dataDir
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.Goals
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.world.item.Items
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

/** Goals of every kind count what the server says, and those of an older version and another profile stay. */
class GoalsTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        writeItemData()
        dataDir
            .resolve("stock/Mango")
            .createDirectories()
            .resolve("goals.json")
            .writeText(OLD)
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            context.window(2576, 1415, 4)
            listOf("recipes off", "recipes on", "goal on").forEach(context::command)
            waitFor(context, { "no item data" }) { SkyItems.catalog != null }
            fake.sidebar(" §7⏣ §bDwarven Village", PURSE, BITS)
            play("Mango")
            old()
            kinds()
            profiles()
            Fits.checkScreens()
        }
    }

    private fun play(profile: String) {
        fake.tab(
            *arrayOf("§b§lInfo", "Area: §bDwarven Mines", ""),
            *arrayOf("§e§lProfile: §a$profile", " Bank: §663M§7 / §620M", ""),
            *arrayOf("§9§lPowders:", " §fMithril: §299,918", ""),
            *arrayOf("§9§lCommissions:", " §fMithril Miner: §c86.9%"),
        )
        fake.chat("§aYou are playing on profile: §e$profile")
    }

    /** What the player wrote in small letters is the item now, and nothing of the list is gone. */
    private fun old() {
        val wanted = listOf(Goal("Enchanted Diamond", 3), Goal("Talk to Jax", 0))
        waitFor(context, { "the goals are ${Goals.all}" }) { Goals.all == wanted }
        line("Enchanted Diamond")
        context.takeScreenshot("goal-old")
        fake.give(9, item(Items.DIAMOND, "ENCHANTED_DIAMOND", "§aEnchanted Diamond").copyWithCount(3))
        // It is reached once, and the line goes on to the next one.
        waitFor(context, { "the goals are ${Goals.all}" }) { Goals.all.first().isReached }
        line("Talk to Jax")
        context.takeScreenshot("goal-reached")
    }

    private fun line(goal: String) {
        context.settle()
        check(goal in Fits.all(context)) { "the line has no $goal: ${Fits.all(context)}" }
    }

    private fun kinds() {
        listOf("5m coins", "100k mithril powder", "20 commissions").forEach { context.command("goals add $it") }
        // The purse, and both banks.
        have("Coins", 123_456_789 + 663_000_000L + 620_000_000)
        have("Mithril Powder", 99_918)
        have("Commissions", 0)
        fake.chat("§a§lMITHRIL MINER §eCommission Complete! Visit the King to claim your rewards!")
        have("Commissions", 1)
        // On an island without powder it is what you had.
        fake.tab("§b§lInfo", "Area: §bHub", "", "§e§lProfile: §aMango")
        have("Mithril Powder", 99_918)
    }

    private fun have(name: String, count: Long) {
        fun now() = Goals.all.firstOrNull { it.item == name }?.let(Goals::have)
        waitFor(context, { "$name: ${now()} in place of $count" }) { now() == count }
    }

    private fun profiles() {
        val before = context.on { Goals.all }
        play("Apple")
        waitFor(context, { "another profile has ${Goals.all}" }) { Goals.all.isEmpty() }
        play("Mango")
        waitFor(context, { "${Goals.all} in place of $before" }) { Goals.all == before }
    }

    private companion object {
        /** As version 0.1 wrote it. */
        const val OLD = """{"goals":[{"item":"enchanted diamond","amount":3},{"item":"Talk to Jax","amount":0}]}"""
    }
}
