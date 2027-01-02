package dev.omega24.geode.test

import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.Hud
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext

/** A dungeon in a made room: the card, the line with what to do next, and the end of the run in the chat. */
class DungeonsTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            this.context = context
            fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bVillage")
            fake.tab("Area: §bHub")
            build(world)
            context.window(2576, 1415, 4)
            context.whole()
            check(context.on { shown() }.isEmpty()) { "outside a dungeon there is a part" }
            run("Fighting", 12, 80, "3/7")
            context.command("dungeons off")
            context.settle()
            context.takeScreenshot("dungeon-before")
            context.command("dungeons on")
            run("Fighting", 12, 80, "3/7")
            wait("the card and the line") { shown() == PARTS }
            wait("the secrets only once") { ScreenTextReader.left?.string?.contains("Secrets") == false }
            says("3/7 secrets", "4 secrets left in this room")
            context.takeScreenshot("dungeon")
            context.command("dungeons next off")
            fake.actionBar(bar("4/7"))
            wait("only the card") { shown() == setOf("dungeons") }
            context.command("dungeons next on")
            end()
            fake.sidebar(" §7⏣ §bDungeon Hub")
            wait("empty after the dungeon") { shown().isEmpty() }
        }
    }

    private fun shown() = Hud.drawn.keys
        .map { it.name }
        .filterTo(HashSet()) { it in PARTS }

    private fun wait(what: String, done: () -> Boolean) = waitFor(context, { "not $what: ${shown()}" }, done)

    private fun says(vararg words: String) = words.forEach {
        check(Fits.says(context, it)) { "not '$it': ${Fits.all(context)}" }
    }

    private fun bar(secrets: String) = "§c1,900/1,900❤     §a336§a❈ Defense     §b848/848✎ Mana     §7$secrets Secrets"

    private fun run(puzzle: String, rooms: Int, cleared: Int, secrets: String) {
        fake.tab(
            "Dungeon: §bCatacombs",
            " Completed Rooms: §d$rooms",
            " Secrets Found: §b8",
            " Secrets Found: §e38.1%",
            " Crypts: §63",
            " Team Deaths: §c0",
            "§b§lPuzzles: §f(2)",
            " $puzzle: §7[§a§l✔§7]",
            " ???: §7[§6§l✦§7]",
        )
        fake.sidebar(
            "§701/01/27 §8lobby-1 30,-420",
            " §7⏣ §cThe Catacombs §7(E)",
            "Keys: §c■ §c✗ §8■ §a0x",
            "Time Elapsed: §a04m 42s",
            "Cleared: §e$cleared% §8(214)",
        )
        fake.actionBar(bar(secrets))
    }

    private fun end() {
        END.forEach(fake::chat)
        wait("the end in one line") { ChatBox.all.any { "Entrance 206 B in 08m 50s" in it.string } }
        check(context.on { ChatBox.all.none { "Team Score" in it.string } }) { "the lines of Hypixel are there too" }
        context.takeScreenshot("dungeon-end")
    }

    private fun build(world: TestSingleplayerContext) {
        fun at(command: String) = world.server.runCommand("execute at @p run $command")
        at("fill ~-10 ~-1 ~-6 ~10 ~-1 ~14 stone_bricks")
        at("fill ~-10 ~ ~-6 ~10 ~9 ~14 stone_bricks outline")
        at("fill ~-9 ~ ~-5 ~9 ~8 ~13 air")
        for (x in listOf(-6, 6)) for (z in listOf(3, 9)) at("fill ~$x ~ ~$z ~$x ~8 ~$z polished_andesite")
        at("fill ~-9 ~ ~13 ~-3 ~4 ~13 bookshelf")
        at("setblock ~0 ~1 ~7 chest")
        at("setblock ~0 ~ ~7 chiseled_stone_bricks")
        for (x in listOf(-4, 4)) at("setblock ~$x ~ ~6 lantern")
        at("tp @p ~ ~ ~ 0 0")
    }

    private companion object {
        val PARTS = setOf("dungeons", "next")
        val END = listOf(
            "§a§l" + "▬".repeat(64),
            "§f                        §cThe Catacombs §8- §eEntrance",
            "§f                 Team Score: §a206 §f(§eB§f) §d§l(NEW RECORD!)",
            "§f                  §c☠ §eDefeated §cThe Watcher §ein §a08m 50s",
            "§f                             §6> §e§lEXTRA STATS §6<",
            "§f                       §8+§3237 Catacombs Experience",
            "§f                       §8+§3231.4 Berserk Experience",
            "§f                 §8+§357.9 Mage Experience §b(Team Bonus)",
            "§a§l" + "▬".repeat(64),
        )
    }
}
