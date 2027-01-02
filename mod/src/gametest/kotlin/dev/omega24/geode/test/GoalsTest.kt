package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.SeenCounts
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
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
            slayers()
            families()
            others()
            steps()
            profiles()
            screen()
            sizes()
            pointed()
            context.on { Goals.change { emptyList() } }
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
        have("Coins", 123_456_789 + 63_000_000L + 20_000_000)
        have("Mithril Powder", 99_918)
        have("Commissions", 0)
        fake.chat("§a§lMITHRIL MINER §eCommission Complete! Visit the King to claim your rewards!")
        have("Commissions", 1)
        // On an island without powder it is what you had.
        fake.tab("§b§lInfo", "Area: §bHub", "", "§e§lProfile: §aMango")
        have("Mithril Powder", 99_918)
    }

    /** Runs and bosses from now on, and a level that nobody knows until the menu or a line says it. */
    private fun slayers() {
        listOf("25 nucleus runs", "100 sven packmaster", "wolf slayer 8").forEach { context.command("goals add $it") }
        have("Nucleus runs", 0)
        have("Sven Packmaster", 0)
        have("Wolf Slayer", null)
        open()
        click("Wolf Slayer")
        Fits.find(context, "Open the Slayer menu once to count")
        picture("goals-unknown")
        context.setScreen { null }
        val wolf =
            item(
                Items.PLAYER_HEAD,
                "",
                "§c☠ §eSven Packmaster",
                "",
                "§7Wolf Slayer: §eLVL 6",
                "",
                "§eClick to view boss!",
            )
        fake.menu("Slayer", mapOf(12 to wolf))
        have("Wolf Slayer", 6)
        press(12)
        check(first("Wolf Slayer") == Goal("Wolf Slayer", 7)) { "the key made ${Goals.all}" }
        fake.closeMenu()
        context.command("goals add wolf slayer 8")
        fake.chat("  §r§6§lCRYSTAL NUCLEUS LOOT BUNDLE")
        fake.chat("  §6§lNICE! SLAYER BOSS SLAIN!")
        fake.chat("  §a§lSLAYER QUEST COMPLETE!")
        fake.chat("   §eWolf Slayer LVL 7 §5- §7Next LVL in §d123,456 XP§7!")
        have("Nucleus runs", 1)
        have("Sven Packmaster", 1)
        have("Wolf Slayer", 7)
        open()
        click("Wolf Slayer")
        picture("goals-families")
        context.input.setCursorPos(1.0, 1.0)
        open()
        context.input.typeChars("wolf")
        context.settle()
        picture("goals-search-wolf")
        Fits.find(context, "Slayer boss")
        context.setScreen { null }
    }

    /** What changes just after a menu was open is not gathered, and only what is gathered comes on top of the menu. */
    private fun afterMenu() {
        fun now() = Minecraft.getInstance().level?.gameTime ?: 0
        val quiet = context.on { now() } + 30
        waitFor(context, { "the time stands still" }) { now() > quiet }
    }

    /** One goal of each family beside the others, with what the menus and lines of Hypixel say. */
    private fun families() {
        val goals =
            listOf("mining 60", "catacombs 30", "diamond collection 200k", "5 infernal kuudra", "10 catacombs floor 7")
        goals.forEach { context.command("goals add $it") }
        have("Diamond Collection", null)
        val mining =
            item(
                Items.STONE_PICKAXE,
                "",
                "§aMining LVIII",
                "§7Dive into deep caves",
                "",
                "§7Progress to Level LIX: §e12%",
            )
        fake.menu("Your Skills", mapOf(22 to mining))
        have("Mining", 58)
        fake
            .menu(
                "Dungeoneering",
                mapOf(12 to item(Items.PLAYER_HEAD, "", "§cThe Catacombs 20", "§7Complete this dungeon")),
            )
        have("Catacombs", 20)
        val lore =
            arrayOf(
                "§7View all your Diamond Collection",
                "§7progress and rewards!",
                "",
                "§7Progress to Diamond X: §e61%",
            )
        val diamond = item(Items.DIAMOND, "", "§eDiamond IX", *lore, "§2§l§m                 §f §e123,456§6/§e200k")
        fake.menu("Mining Collections", mapOf(13 to diamond))
        have("Diamond Collection", 123_456)
        fake.closeMenu()
        afterMenu()
        fake.give(10, item(Items.DIAMOND, "DIAMOND", "§fDiamond").copyWithCount(40))
        have("Diamond Collection", 123_496)
        fake.chat("  §b§lSKILL LEVEL UP §3Mining §8LVIII➜§359")
        have("Mining", 59)
        fake.chat("               §c§lMaster Mode The Catacombs§r §8- §eFloor V")
        fake.chat("               §c☠ §eDefeated §cLivid §8in §a01m 23s")
        have("Catacombs Floor 7", 0)
        open()
        click("Diamond Collection")
        picture("goals-all")
        open()
        context.input.typeChars("diamond")
        context.settle()
        picture("goals-search-diamond")
        context.setScreen { null }
    }

    /** Levels that are no skill, the bestiary, essence and the museum: from a menu, a line and the tab list. */
    private fun others() {
        val before = context.on { Goals.all }
        context.on { Goals.change { emptyList() } }
        val goals = listOf("heart of the mountain 8", "zealot bestiary 10", "200k gold essence", "200 museum items")
        goals.forEach { context.command("goals add $it") }
        have("Zealot Bestiary", null)
        val tiers = listOf(7 to "§eTier 7", 6 to "§aTier 6", 5 to "§aTier 5").map { (tier, name) ->
            val end = if (tier == 7) "§2§l§m         §f §e12,345§6/§e150k" else "§a§lUNLOCKED"
            item(Items.PLAYER_HEAD, "", name, "§7Rewards", "", end)
        }
        fake.menu("Heart of the Mountain", mapOf(0 to tiers[0], 9 to tiers[1], 18 to tiers[2]))
        have("Heart of the Mountain", 6)
        val gold = item(Items.GOLD_INGOT, "", "§dGold Essence Shop", "§7Your Gold Essence: §d123,456")
        fake.menu("Gold Essence Shop", mapOf(4 to gold))
        have("Gold Essence", 123_456)
        val museum = item(Items.PLAYER_HEAD, "", "§9Museum", "§7Items Donated: §e18.9%", "§2§l§m      §f §e123§6/§e647")
        fake.menu("Your Museum", mapOf(4 to museum))
        have("Museum Items", 123)
        val zealot =
            item(Items.ENDER_PEARL, "", "§aZealot VII", "§7Kills: §a1,234", "", "§7Progress to Tier VIII: §b9%")
        fake.menu("Bestiary ➜ The End", mapOf(10 to zealot))
        have("Zealot Bestiary", 7)
        press(10)
        check(first("Zealot Bestiary") == Goal("Zealot Bestiary", 8)) { "the key made ${Goals.all}" }
        fake.closeMenu()
        fake.chat("                           §3§lBESTIARY")
        fake.chat("                           §3Zealot §b§bVII §8➡§b §bVIII")
        have("Zealot Bestiary", 8)
        open()
        click("Heart of the Mountain")
        picture("goals-others")
        context.setScreen { null }
        context.on { Goals.change { before } }
    }

    /** Each step by the mouse and by Enter, with Back at each. Without a goal the first one is there by itself. */
    private fun steps() {
        val before = context.on { Goals.all }
        context.on { Goals.change { emptyList() } }
        open()
        says("Slayer levels")
        click("Back")
        check(context.on { it.gui.screen() } == null) { "without a goal there is nothing else to go back to" }
        open()
        picture("goals-step-kind")
        click("Slayer levels")
        says("Wolf Slayer 7/8")
        picture("goals-step-name")
        enter()
        says("7 of 8")
        picture("goals-step-level")
        click("+")
        enter()
        check(context.on { "${Goals.all}" } == "[Wolf Slayer 9]") { "added ${Goals.all}" }
        outOfReach()
        back()
        ownName()
        context.setScreen { null }
        context.on { Goals.change { before } }
    }

    /** A level that there is not is no goal, and the line says which there are. */
    private fun outOfReach() {
        click("Add")
        click("Slayer levels")
        context.input.typeChars("zombie")
        context.settle()
        enter()
        context.input.typeChars("99")
        says("A level from 1 to 9")
        enter()
        check(first("Zombie Slayer") == null) { "added ${Goals.all}" }
        click("-")
        click("Add goal")
        check(first("Zombie Slayer")?.amount == 8L) { "added ${Goals.all}" }
    }

    /** Coins have one name, so they go from the kind to the number and back. What was counted so far stays. */
    private fun back() {
        click("Add")
        click("Coins")
        says("Amount")
        click("Back")
        says("Slayer levels")
        click("Slayer levels")
        click("Spider Slayer")
        says("Level")
        click("Back")
        says("Spider Slayer")
        click("Back")
        click("Back")
        says("Track")
        context.on { Goals.change { listOf(Goal("Nucleus runs", 20, 7.0)) } }
        click("Add")
        click("Dungeon and other runs")
        context.input.typeChars("nucleus")
        context.settle()
        enter()
        says("7 of 20")
        click("+")
        click("Add goal")
        check(first("Nucleus runs") == Goal("Nucleus runs", 30, 7.0)) { "added ${Goals.all}" }
    }

    /** What you carry stands first, any other item is looked for, and a note is what you write. */
    private fun ownName() {
        click("Add")
        click("Items")
        says("Diamond 40/64")
        picture("goals-step-gathered")
        context.input.typeChars("aspect of the end")
        says("Aspect of the End")
        picture("goals-step-item")
        enter()
        context.input.typeChars("3")
        enter()
        check(first("Aspect of the End") == Goal("Aspect of the End", 3)) { "added ${Goals.all}" }
        click("Add")
        kind("Notes")
        context.input.typeChars("ask Jax about bows")
        click("Add goal")
        check(first("ask Jax about bows")?.amount == 0L) { "added ${Goals.all}" }
    }

    /** One that is further down comes with the wheel. */
    private fun kind(name: String) {
        val (x, y) = Fits.find(context, "Items")
        context.input.setCursorPos(x, y)
        repeat(KINDS) { if (name !in Fits.all(context)) context.input.scroll(-1.0) }
        context.input.scroll(-1.0)
        context.settle()
        click(name)
    }

    private fun says(words: String, wanted: Boolean = true) =
        check(Fits.says(context, words, wanted)) { "$words, wanted $wanted: ${Fits.all(context)}" }

    private fun enter() {
        context.input.pressKey(InputConstants.KEY_RETURN)
        context.settle()
    }

    private fun picture(name: String) {
        context.on { it.gui.toastManager().clear() }
        context.takeScreenshot(name)
    }

    private fun have(name: String, count: Long?) {
        fun now() = Goals.all.firstOrNull { it.item == name }?.let(Goals::have)
        waitFor(context, { "$name: ${now()} in place of $count" }) { now() == count }
    }

    private fun profiles() {
        val before = context.on { Goals.all }
        play("Apple")
        waitFor(context, { "another profile has ${Goals.all}" }) { Goals.all.isEmpty() }
        check(context.on { SeenCounts.of("Wolf Slayer") } == null) { "another profile has the same level" }
        play("Mango")
        waitFor(context, { "${Goals.all} in place of $before" }) { Goals.all == before }
        have("Wolf Slayer", 7)
    }

    /** Every way to add, change and take away a goal, as you would do it with the mouse. */
    private fun screen() {
        open()
        Fits.find(context, "Enchanted Diamond")
        context.takeScreenshot("goals")
        context.input.typeChars("2 aspect of the end")
        context.settle()
        context.takeScreenshot("goals-search")
        click("2 Aspect of the End")
        check(first("Aspect of the End") == Goal("Aspect of the End", 2)) { "added: ${Goals.all}" }
        // The number has the focus now, and what you write counts at once.
        context.input.typeChars("0")
        context.settle()
        check(first("Aspect of the End")?.amount == 20L) { "the number is ${first("Aspect of the End")}" }
        context.takeScreenshot("goals-item")
        click("Count from now on")
        check(first("Aspect of the End")?.got == 0.0) { "it still counts all: ${Goals.all}" }
        click("Track")
        check(context.on { Goals.now }?.item == "Aspect of the End") { "not on top: ${Goals.all}" }
        val before = context.on { Goals.all }
        click("Remove")
        check(first("Aspect of the End") == null) { "it is still there" }
        click("Undo")
        check(context.on { Goals.all } == before) { "${Goals.all} in place of $before" }
        // You have three diamonds, so a goal for them without a number wants more than that.
        open()
        context.on { Goals.change { all -> all.filter { it.item != "Enchanted Diamond" } } }
        context.input.typeChars("enchanted diamond")
        context.settle()
        click("64 Enchanted Diamond")
        check(first("Enchanted Diamond") == Goal("Enchanted Diamond", 64)) { "begins as ${Goals.all}" }
        // Words that fit nothing are a note.
        open()
        context.input.typeChars("ask Jax about arrows")
        context.settle()
        click("ask Jax about arrows")
        check(first("ask Jax about arrows")?.amount == 0L) { "no note: ${Goals.all}" }
        context.takeScreenshot("goals-note")
    }

    private fun first(name: String) = context.on { Goals.all.firstOrNull { it.item == name } }

    /** With none, with a few and with forty, in each window without a fault. */
    private fun sizes() {
        val few = context.on { Goals.all }
        val many = List(40) { Goal("Diamond $it with the longest name that anybody wrote", 123_456_789) }
        for ((name, goals) in listOf("none" to emptyList(), "few" to few, "many" to many)) {
            context.on { Goals.change { goals } }
            for ((width, height, scale) in listOf(Triple(2576, 1415, 4), Triple(2576, 1415, 5), Triple(960, 720, 3))) {
                context.window(width, height, scale)
                open()
                context.input.setCursorPos(1.0, 1.0)
                context.settle()
                context.takeScreenshot("goals-$name-${width / scale}")
                fits("$name goals in $width x $height at $scale")
                if (name == "few") steps("$width x $height at $scale")
            }
        }
        context.on { Goals.change { few } }
        context.setScreen { null }
    }

    /** Each step has room in this [window], and its first line is in sight also where it stands below the goals. */
    private fun steps(window: String) {
        click("Add")
        fits("the kinds in $window")
        kind("Skills")
        fits("the names in $window")
        picture("goals-step-${window.filter(Char::isDigit)}")
        click("Mining")
        fits("the level in $window")
    }

    /** A goal that you have may stand in its list and among what you can add. */
    private fun fits(what: String) {
        val own = context.on { Goals.all.map { "'${it.item}'" } }
        val faults =
            Fits.measure(context).faults().filterNot { it.what.startsWith("the same text") && it.where in own }
        check(faults.isEmpty()) { "$what: $faults" }
    }

    /** The key over an item, over a perk of the tree and over a thing that is no goal. */
    private fun pointed() {
        context.on { Goals.change { emptyList() } }
        val perk = item(Items.DIAMOND, "", "§aMole", "§7Level 21§8/200", "", "§7Cost", "§2123,456 Mithril Powder")
        val shown = mapOf(
            10 to item(Items.DIAMOND_SWORD, "ASPECT_OF_THE_END", "§9Aspect of the End"),
            11 to perk,
            12 to item(Items.BARRIER, "", "§cClose"),
        )
        fake.menu("Heart of the Mountain", shown)
        val wanted = listOf(Goal("Aspect of the End", 1), Goal("Mithril Powder", 123_456))
        listOf(10, 11, 12).forEach(::press)
        check(context.on { Goals.all } == wanted) { "the key made ${Goals.all}" }
        context.takeScreenshot("goals-key")
        press(10)
        check(context.on { Goals.all } == wanted.drop(1)) { "the key took away: ${Goals.all}" }
        fake.closeMenu()
    }

    private fun press(slot: Int) {
        context.hover(slot)
        context.input.pressKey(InputConstants.KEY_B)
        context.settle()
    }

    private fun open() {
        context.setScreen { null }
        context.command("goals")
        context.settle()
        Fits.screen(context, "goals")
    }

    private fun click(words: String) {
        val (x, y) = Fits.find(context, words)
        context.input.setCursorPos(x, y)
        context.settle()
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
    }

    private companion object {
        /** More turns of the wheel than it takes to the last kind in the smallest window. */
        const val KINDS = 30

        /** As version 0.1 wrote it. */
        const val OLD = """{"goals":[{"item":"enchanted diamond","amount":3},{"item":"Talk to Jax","amount":0}]}"""
    }
}
