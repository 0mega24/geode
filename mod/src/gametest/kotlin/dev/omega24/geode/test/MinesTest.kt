package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Perf
import dev.omega24.geode.game.plain
import dev.omega24.geode.mixin.ChatAccessor
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.ChatFormatting
import net.minecraft.core.component.DataComponents
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.ItemLore
import net.minecraft.world.phys.Vec3
import java.awt.Color
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.floor

/** What you see while you mine and chop, at the size of the owner's screen. Look at the pictures. */
class MinesTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var world: TestSingleplayerContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        context.input.resizeWindow(2576, 1440)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(6) }
        context.worldBuilder().create().use { world ->
            this.context = context
            this.world = world
            fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bRoyal Mines", "Purse: §6123,456,789", "Bits: §b123,456")
            fake.tab("Area: §bDwarven Mines")
            for (line in listOf("outline on", "highlights on")) run(line)
            world.server.runCommand("time set noon")
            carpets()
            shapes()
            axes()
            precision()
            speeds()
            for (line in listOf("highlights off", "outline off")) run(line)
        }
    }

    /** Carpets of any colour do not break. Beside mithril they have a mark; one in a house, or behind a wall, has none. */
    private fun carpets() {
        at("fill ~-3 ~-1 ~2 ~3 ~-1 ~6 minecraft:light_blue_wool")
        at("fill ~-3 ~ ~6 ~3 ~2 ~6 minecraft:light_blue_wool")
        fake.give(0, item(Items.PRISMARINE_SHARD, "DIVAN_DRILL", "Drill", "Ability: Pickobulus  RIGHT CLICK"))
        fake.select(0)
        look(0, 32)
        val before = number("reach")
        check(before > 0) { "Pickobulus takes nothing of the mithril" }
        val colors = listOf("light_blue", "gray", "light_gray", "red")
        colors.forEachIndexed { i, color -> at("setblock ~${i - 2} ~ ~3 minecraft:${color}_carpet") }
        at("setblock ~2 ~1 ~8 minecraft:gray_carpet")
        at("setblock ~-6 ~ ~3 minecraft:gray_carpet")
        context.waitTicks(25)
        context.takeScreenshot("carpets")
        val after = number("reach")
        // What lies under a carpet has no air above it any more, and the carpet does not break.
        check(after == before - colors.size) { "$before blocks without carpets, $after with them" }
        val seen = number("finds")
        check(seen == colors.size) { "$seen carpets have a mark and not ${colors.size}" }
        // In the Glacite Tunnels the light gray one is hard stone, and only there.
        fake.sidebar(" §7⏣ §bGlacite Tunnels", "Purse: §6123,456,789", "Bits: §b123,456")
        context.waitTicks(25)
        context.takeScreenshot("carpets-tunnels")
        val there = number("reach")
        check(there == after + 1) { "$after blocks, and $there in the tunnels" }
        val crossed = number("finds")
        check(crossed == colors.size - 1) { "$crossed carpets have a mark in the tunnels" }
        fake.sidebar(" §7⏣ §bRoyal Mines", "Purse: §6123,456,789", "Bits: §b123,456")
        fake.give(0, item(Items.STICK, "", "Stick"))
        context.waitTicks(10)
        context.takeScreenshot("carpets-no-tool")
        at("fill ~-6 ~-1 ~2 ~3 ~-1 ~6 minecraft:grass_block")
        at("fill ~-6 ~ ~3 ~3 ~2 ~8 minecraft:air")
    }

    /** The server draws a small particle before the block that you mine, and a green one while you aim at it. */
    private fun precision() {
        run("outline fill 0")
        fake.give(0, item(Items.IRON_PICKAXE, "", "Pickaxe"))
        at("fill ~-1 ~ ~3 ~1 ~2 ~3 minecraft:obsidian")
        look(0, 0)
        val player = context.computeOnClient<Vec3, RuntimeException> { it.player!!.position() }
        val side = Vec3(floor(player.x) + 0.7, floor(player.y) + 1.75, floor(player.z) + 2.9)
        world.server.runCommand("gamemode survival @p")
        context.waitTicks(3)
        context.input.holdKey { it.keyAttack }
        for ((name, kind) in listOf("aim" to ParticleTypes.CRIT, "hit" to ParticleTypes.HAPPY_VILLAGER)) {
            repeat(6) {
                fake.send(ClientboundLevelParticlesPacket(kind, true, true, side.x, side.y, side.z, 0f, 0f, 0f, 0f, 1))
                context.waitTicks(2)
            }
            val seen = marked(context.takeScreenshot("precision-$name"))
            check(seen == (name == "aim")) { "a mark in aqua at $name: $seen" }
        }
        context.input.releaseKey { it.keyAttack }
        context.waitTicks(15)
        check(!marked(context.takeScreenshot("precision-gone"))) { "the mark stayed" }
        world.server.runCommand("gamemode creative @p")
        at("fill ~-1 ~ ~3 ~1 ~2 ~3 minecraft:air")
    }

    /** Whether there is a square of aqua around the middle of the picture; the particle itself is brown or green. */
    private fun marked(picture: Path): Boolean {
        val image = ImageIO.read(picture.toFile())
        val (x, y) = image.width / 2 to image.height / 2
        return (x - 400..x + 400 step 4).sumOf { left ->
            (y - 400..y + 400 step 4).count { top ->
                val color = Color(image.getRGB(left, top))
                color.blue > color.green && color.green > color.red + 60
            }
        } > 200
    }

    /** All marks of the mines at once, with the HUD: a path, titanium, carpets and the area of Pickobulus. */
    private fun speeds() {
        fake.sidebar(" §7⏣ §bRoyal Mines", "Purse: §6123,456,789", "Bits: §b123,456")
        fake.tab("Area: §bDwarven Mines", "", "§9§lCommissions:", " §fRoyal Mines Titanium: §c0%")
        at("fill ~-6 ~-1 ~2 ~6 ~-1 ~12 minecraft:light_blue_wool")
        at("fill ~-6 ~ ~12 ~6 ~4 ~12 minecraft:polished_diorite")
        for (x in -6..6 step 2) at("setblock ~$x ~ ~6 minecraft:gray_carpet")
        fake.give(0, item(Items.PRISMARINE_SHARD, "DIVAN_DRILL", "Drill", "Ability: Pickobulus  RIGHT CLICK"))
        look(0, 32)
        val goal = context.computeOnClient<String, RuntimeException> {
            it.player!!.blockPosition().let { at -> "${at.x + 40} ${at.y} ${at.z + 40}" }
        }
        for (line in listOf("highlights titanium rainbow", "go $goal")) run(line)
        context.waitTicks(40)
        context.takeScreenshot("marks")
        check(number("finds") > 60 && number("reach") > 0) { "${number("finds")} marks, ${number("reach")} blocks" }
        speed(context, "MARKS", 0.3)
        println("MARKS " + context.computeOnClient<String, RuntimeException> { Perf.report() })
        for (line in listOf("highlights titanium reset", "go stop")) run(line)
    }

    /** The fill ends where the lines are. */
    private fun shapes() {
        for (line in listOf("outline fill 60", "outline color white")) run(line)
        val blocks = listOf(
            "purple_stained_glass_pane[north=true,east=true,south=true,west=true]",
            "stone_brick_stairs[facing=south]",
            "oak_fence[east=true,west=true]",
            "light_blue_carpet",
        )
        for (block in blocks) {
            val isFlat = "carpet" in block
            at("setblock ~ ~${if (isFlat) 0 else 1} ~2 minecraft:$block")
            look(0, if (isFlat) 38 else 15)
            context.takeScreenshot("shape-${block.substringBefore('[')}")
            at("fill ~ ~ ~2 ~ ~1 ~2 minecraft:air")
        }
        for (line in listOf("outline fill reset", "outline color reset")) run(line)
    }

    /**
     * A fig tree with the full tab list of Moonglade Marsh, which ends at `Stats:`. What the axes and the menu say is
     * from the recordings of 28 December. Without a known Sweep nothing is lit, whatever the axe is called.
     */
    private fun axes() {
        fake.sidebar(" §7⏣ §bMoonglade Marsh", "Purse: §6123,456,789", "Bits: §b123,456")
        val cut =
            arrayOf(
                "Info",
                "Area: §bMoonglade Marsh",
                "Moonglade Beacon: 0 Stacks",
                " Cooldown: AVAILABLE",
                "",
                "Stats:",
            )
        fake.tab(*cut)
        at("fill ~-1 ~ ~3 ~1 ~8 ~5 minecraft:stripped_spruce_wood")
        val splitter = item(
            Items.STONE_AXE,
            "FIGSTONE_AXE",
            "§5Moonglade Figstone Splitter",
            "§7Sweep: §2+53.55 §2(+5)",
            "§5§k§la §5§lEPIC AXE §5§k§la",
        )
        val capitator =
            item(Items.GOLDEN_AXE, "TREECAPITATOR_AXE", "§5Moonglade Treecapitator", "§7Sweep: §2+25.5", "§5§lEPIC AXE")
        // No feature knows this one by its name.
        val decent =
            item(Items.IRON_AXE, "DECENT_AXE", "§9Decent Axe", "§7Damage: §c+20", "§7Sweep: §2+24", "§9§lRARE AXE")
        val axes = listOf(splitter, capitator, decent)
        axes.forEachIndexed(fake::give)
        fake.give(3, item(Items.IRON_AXE, "IRON_AXE", "§fIron Axe", "§7Damage: §c+30", "§f§lCOMMON AXE"))
        look(0, 0)

        fun lit(slot: Int): Int {
            fake.select(slot)
            context.waitTicks(4)
            return number("reach")
        }

        fun all() = axes.indices.map(::lit)
        lit(1)
        context.waitTicks(45)
        context.takeScreenshot("axe-unknown-capitator")
        check(all() == listOf(0, 0, 0)) { "lit without a known Sweep: ${all()}" }
        context.takeScreenshot("axe-unknown-splitter")
        lit(0)
        context.waitTicks(45)
        val why = chat().filter { "No logs lit" in it }
        check(why.size == 1) { "it says why $why" }

        // On another island the menu has a line through it: the number does not count there.
        stats(strikethrough = true, sweep = "149.27", slot = 0)
        check(all() == listOf(0, 0, 0)) { "a stat that does nothing here lights ${all()}" }
        // 53.55 of it are from the axe in the hand, so another axe has less.
        stats(strikethrough = false, sweep = "120.55", slot = 0)
        check(all() == listOf(14, 12, 12)) { "with the stats menu ${all()}" }
        fake.select(0)
        context.waitTicks(5)
        context.takeScreenshot("axe-splitter")
        fake.select(1)
        context.waitTicks(5)
        context.takeScreenshot("axe-capitator")
        check(lit(3) == 0) { "an axe without Sweep lights logs" }
        // Other armor gives another Sweep, and nobody told it.
        fake.give(HEAD, item(Items.LEATHER_HELMET, "FIG_HELMET", "Fig Cap", "Sweep: +10", "EPIC HELMET"))
        context.waitTicks(3)
        check(lit(0) == 0) { "the old Sweep counts with other armor" }
        fake.chat("§6Sweep Details: §r§250.4∮ Sweep")
        check(lit(0) == 9) { "after the chat line ${lit(0)}" }
        // The tab list is always the newest.
        fake.tab(*cut, " Sweep: §2\uE02334")
        check(all() == listOf(7, 7, 7)) { "with the tab list ${all()}" }
        fake.give(HEAD, ItemStack.EMPTY)
        fake.give(0, item(Items.STICK, "", "Stick"))
        fake.select(0)
        at("fill ~-1 ~ ~3 ~1 ~8 ~5 minecraft:air")
    }

    /** The menu of your stats, with the axe of [slot] in the hand. */
    private fun stats(strikethrough: Boolean, sweep: String, slot: Int) {
        fake.select(slot)
        val name = if (strikethrough) {
            Component
                .literal("  ")
                .append(Component.literal("\uE023 Sweep $sweep").withStyle(ChatFormatting.STRIKETHROUGH))
        } else {
            Component.literal("  \uE023 Sweep $sweep")
        }
        val stack = item(Items.JUNGLE_SAPLING, "", "§2Foraging Stats").apply {
            set(DataComponents.LORE, ItemLore(listOf(Component.literal("you receive when foraging."), name)))
        }
        fake.menu("Stats & Equipment", mapOf(23 to stack))
        context.waitTicks(10)
        fake.closeMenu()
        context.waitTicks(5)
    }

    /** All lines of the chat, the newest first. */
    private fun chat() = context.computeOnClient<List<String>, RuntimeException> { game ->
        (game.gui.hud.chat as ChatAccessor).`geode$all`().map { it.content().plain }
    }

    private fun look(side: Int, down: Int) {
        world.server.runCommand("execute as @p at @s run tp @s ~ ~ ~ $side $down")
        context.waitTicks(10)
    }

    private fun at(line: String) = world.server.runCommand("execute at @p run $line")

    private fun answer(line: String) = context.computeOnClient<String, RuntimeException> { Commands.run(line) }

    private fun number(line: String) = answer(line).toInt()

    private fun run(line: String) = answer(line).let { check(!it.startsWith("§c")) { it } }

    private companion object {
        /** The slot of the inventory for what you wear on the head. */
        const val HEAD = 39
    }
}
