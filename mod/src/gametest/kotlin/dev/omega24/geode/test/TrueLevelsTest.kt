package dev.omega24.geode.test

import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.LevelWay
import dev.omega24.geode.game.TrueLevels
import dev.omega24.geode.hud.Texts
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** What the game caps and we count on, in each way and wherever it stands. The amounts are made up. */
class TrueLevelsTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private val ways = LevelWay.KIND.choices

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        writeItemData()
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            context.window(2576, 1415, SCALE)
            listOf("recipes off", "recipes on", "tooltips on", "slots on").forEach(context::command)
            waitFor(context, { "no item data" }) { SkyItems.catalog != null }
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            fake.chat("${PLAYING}Mango")
            check(!Goals.canReach(Goal("Garden Level", 20))) { "a garden of level 20 before its experience is known" }
            menus(fake)
            tab(fake)
            bar(fake)
            apart(fake)
            check(Goals.canReach(Goal("Garden Level", 20))) { "no goal for a garden of level 20" }
            profiles(fake)
            listOf("menu petLevel", "menu gardenLevel").forEach { context.command("$it reset") }
        }
    }

    private fun menus(fake: FakeSkyBlock) {
        val dungeons = listOf("Catacombs 53", "Catacombs 50+3", "Catacombs 50 (53)", "Catacombs 50")
        val gardens = listOf("Garden Level 21", "Garden Level 15+6", "Garden Level 15 (21)", "Garden Level 15")
        val crops = listOf("Nether Wart 49", "Nether Wart 46+3", "Nether Wart 46 (49)", "Nether Wart 46")
        for ((i, way) in ways.withIndex()) {
            context.command("menu petLevel $way")
            menu(fake, "Dungeoneering", dungeoneering(), "The ${dungeons[i]}", "Healer 12")
            menu(fake, "Desk", mapOf(FIRST to entry("Garden Level XV", "Max level reached!", "125,396")), gardens[i])
            val crop = item(Items.NETHER_WART, "", "§aNether Wart XLVI", "§8Max tier reached!", "", TOTAL)
            menu(fake, "Crop Milestones", mapOf(FIRST to crop), crops[i])
        }
    }

    private fun menu(fake: FakeSkyBlock, title: String, items: Map<Int, ItemStack>, vararg names: String) {
        fake.menu(title, items)
        context.hover(FIRST)
        val all = texts("$title ${names[0]}")
        val lost = names.filter { name -> name !in all }
        check(lost.isEmpty()) { "$title has no $lost but $all" }
        fake.closeMenu()
    }

    /** The menus were seen before, so each line has a true level, but no collection with the name of a crop. */
    private fun tab(fake: FakeSkyBlock) {
        fake.tab(
            *arrayOf("§b§lInfo", "Area: §bGarden", " Garden Level: §aXV", "", "§e§lSkills:", " Mining 60: §c§lMAX", ""),
            *arrayOf("§e§lDungeons:", " Catacombs 50: §c§lMAX", " Healer 12: §a40%", ""),
            *arrayOf("§e§lCrop Milestones:", " Nether Wart 46: §c§lMAX", ""),
            *arrayOf("§e§lCollection:", " Nether Wart 9: §c§lMAX", ""),
        )
        fake.actionBar(MINING)
        val wanted = listOf(
            listOf("Mining 71", "Catacombs 53", "Nether Wart 49", "21"),
            listOf("Mining 60+11", "Catacombs 50+3", "Nether Wart 46+3", "15+6"),
            listOf("Mining 60 (71)", "Catacombs 50 (53)", "Nether Wart 46 (49)", "15 (21)"),
            listOf("Mining 60", "Catacombs 50", "Nether Wart 46", "15"),
        )
        for ((way, lines) in ways.zip(wanted)) {
            context.command("menu petLevel $way")
            context.input.holdKey { it.keyPlayerList }
            val said = texts("tab $way")
            context.input.releaseKey { it.keyPlayerList }
            val lost = (lines + "Healer 12" + "Nether Wart 9").filter { line -> said.none { line in it } }
            check(lost.isEmpty()) { "$way: the tab list has no $lost but $said" }
            check(said.none { "XV" in it }) { "$way: the garden still has a numeral: $said" }
        }
    }

    /** The skill over the bars, and the garden on the card of the sidebar. */
    private fun bar(fake: FakeSkyBlock) {
        val gardens = listOf("21 53%", "15+6 53%", "15 (21) 53%", "15")
        for ((i, way) in ways.withIndex()) {
            val shown = listOf("Mining 71", "Mining 60+11", "Mining 60 (71)", "Mining 60")[i]
            context.command("menu petLevel $way")
            fake.actionBar(MINING)
            val said = texts("bar $way")
            val lost = listOf(shown, gardens[i]) - said.toSet()
            check(lost.isEmpty()) { "$way: no $lost on the HUD but $said" }
        }
    }

    /** One kind with a choice of its own, while the others follow that of all. */
    private fun apart(fake: FakeSkyBlock) {
        listOf("menu petLevel ${LevelWay.TRUE}", "menu gardenLevel ${LevelWay.WRITTEN}").forEach(context::command)
        menu(fake, "Dungeoneering", dungeoneering(), "The Catacombs 53")
        menu(fake, "Desk", mapOf(FIRST to entry("Garden Level XV", "Max level reached!", "125,396")), "Garden Level 15")
        context.command("menu petLevel ${LevelWay.WRITTEN}")
        context.command("menu gardenLevel ${LevelWay.BOTH}")
        menu(fake, "Dungeoneering", dungeoneering(), "The Catacombs 50")
        menu(
            fake,
            "Desk",
            mapOf(FIRST to entry("Garden Level XV", "Max level reached!", "125,396")),
            "Garden Level 15 (21)",
        )
    }

    /** Another profile has nothing of this one, and back on it all is read from its file again. */
    private fun profiles(fake: FakeSkyBlock) {
        for ((profile, level) in listOf("Coconut" to null, "Mango" to 53)) {
            fake.chat("$PLAYING$profile")
            waitFor(context, { "$profile has Catacombs ${TrueLevels.of("Catacombs")?.level}" }) {
                TrueLevels.of("Catacombs")?.level == level
            }
        }
    }

    private fun dungeoneering() = mapOf(
        FIRST to entry("The Catacombs 50", "Max level reached!", "1,234,567,890.1"),
        FIRST + 1 to entry("Healer 12", "Progress to Level 13: 40%", "1,504/3.76k"),
        FIRST + 2 to entry("Mage 50", "Max level reached!", "777,777,777"),
    )

    private fun entry(name: String, way: String, xp: String) =
        item(Items.BOOK, "", "§a$name", "", "§7$way", "                 §6$xp", "", "§eClick to view!")

    private fun texts(picture: String): List<String> {
        context.settle()
        val all = mutableListOf<String>()
        Texts.seen = { text, _ -> all += Fits.words(text) }
        context.settle()
        Texts.seen = null
        context.takeScreenshot("levels $picture")
        return all.map(String::trim)
    }

    private companion object {
        const val SCALE = 4
        const val PLAYING = "§aYou are playing on profile: §e"
        const val FIRST = 13
        const val TOTAL = "§7Total: §a70,000,000"
        const val MINING = "§c500/500❤     §3+12 Mining (239,732,210/0)     §b100/100✎ Mana"
    }
}
