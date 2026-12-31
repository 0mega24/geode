package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.mixin.ChatAccessor
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.ItemLore
import net.minecraft.world.level.block.Blocks

/** What is marked while you mine and chop: stuck carpets and logs, and the arm goes with the blocks. */
class MinesTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var world: TestSingleplayerContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            this.context = context
            this.world = world
            fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bRoyal Mines", PURSE, BITS)
            fake.tab("Area: §bDwarven Mines")
            listOf("outline on", "highlights on").forEach(context::command)
            carpets()
            axes()
            dig()
            flowstate()
            powder()
            cold()
            mineshaft()
            nucleus()
            listOf("highlights off", "outline off").forEach(context::command)
        }
    }

    /** Carpets of any colour do not break. Beside mithril they have a mark; one in a house, or behind a wall, has none. */
    private fun carpets() {
        at("fill ~-3 ~-1 ~2 ~3 ~-1 ~6 minecraft:light_blue_wool")
        at("fill ~-3 ~ ~6 ~3 ~2 ~6 minecraft:light_blue_wool")
        fake.give(0, item(Items.PRISMARINE_SHARD, "DIVAN_DRILL", "Drill", "Ability: Pickobulus  RIGHT CLICK"))
        fake.select(0)
        look(32)
        waitFor(context, { "Pickobulus takes nothing of the mithril" }) { number("reach") > 0 }
        val before = context.on { number("reach") }
        val colors = listOf("light_blue", "gray", "light_gray", "red")
        colors.forEachIndexed { i, color -> at("setblock ~${i - 2} ~ ~3 minecraft:${color}_carpet") }
        at("setblock ~2 ~1 ~8 minecraft:gray_carpet")
        at("setblock ~-6 ~ ~3 minecraft:gray_carpet")
        // What lies under a carpet has no air above it any more, and the carpet does not break.
        marks("among carpets", before - colors.size, colors.size)
        // In the Glacite Tunnels the light gray one is hard stone, and only there.
        fake.sidebar(" §7⏣ §bGlacite Tunnels", PURSE, BITS)
        marks("in the tunnels", before - colors.size + 1, colors.size - 1)
        fake.sidebar(" §7⏣ §bRoyal Mines", PURSE, BITS)
        at("fill ~-6 ~-1 ~2 ~3 ~-1 ~6 minecraft:grass_block")
        at("fill ~-6 ~ ~3 ~3 ~2 ~8 minecraft:air")
    }

    private fun marks(name: String, blocks: Int, finds: Int) =
        waitFor(context, { "$name ${number("reach")} blocks and not $blocks, ${number("finds")} marks, not $finds" }) {
            number("reach") == blocks && number("finds") == finds
        }

    /**
     * A fig tree with the full tab list of Moonglade Marsh, which ends at `Stats:`. What the axes and the menu say is
     * from the recordings of 28 December. Without a known Sweep nothing is lit, whatever the axe is called.
     */
    private fun axes() {
        fake.sidebar(" §7⏣ §bMoonglade Marsh", PURSE, BITS)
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
        look(0)

        fun lit(slot: Int): Int {
            fake.select(slot)
            context.settle()
            return context.on { number("reach") }
        }

        fun lights(name: String, vararg wanted: Int) =
            axes.indices.map(::lit).let { check(it == wanted.toList()) { "$name $it logs, not ${wanted.toList()}" } }

        fun why() = context.on { game ->
            (game.gui.hud.chat as ChatAccessor).`geode$all`().count { "No logs lit" in it.content().plain }
        }
        lit(0)
        waitFor(context, { "it does not say why nothing is lit" }) { why() > 0 }
        lights("without a known Sweep", 0, 0, 0)
        // On another island the menu has a line through it: the number does not count there.
        stats(strikethrough = true, sweep = "149.27")
        lights("with a stat that does nothing here", 0, 0, 0)
        // 53.55 of it are from the axe in the hand, so another axe has less.
        stats(strikethrough = false, sweep = "120.55")
        lights("with the stats menu", 14, 12, 12)
        check(why() == 1) { "it says ${why()} times why nothing is lit" }
        check(lit(3) == 0) { "an axe without Sweep lights logs" }
        // Other armor gives another Sweep, and nobody told it.
        fake.give(HEAD, item(Items.LEATHER_HELMET, "FIG_HELMET", "Fig Cap", "Sweep: +10", "EPIC HELMET"))
        check(lit(0) == 0) { "the old Sweep counts with other armor" }
        fake.chat("§6Sweep Details: §r§250.4∮ Sweep")
        check(lit(0) == 9) { "after the chat line ${lit(0)}" }
        // The tab list is always the newest.
        fake.tab(*cut, " Sweep: §2\uE02334")
        lights("with the tab list", 7, 7, 7)
        fake.give(HEAD, ItemStack.EMPTY)
        fake.give(0, item(Items.STICK, "", "Stick"))
        fake.select(0)
        at("fill ~-1 ~ ~3 ~1 ~8 ~5 minecraft:air")
    }

    /** The menu of your stats, with the first axe in the hand. */
    private fun stats(strikethrough: Boolean, sweep: String) {
        fake.select(0)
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
        waitFor(context, { "no menu" }) { Minecraft.getInstance().gui.screen() is AbstractContainerScreen<*> }
        context.settle()
        fake.closeMenu()
        context.settle()
    }

    /** The arm keeps the time of the blocks while you dig, and is that of the game again after it. */
    private fun dig() {
        fun swing() = context.on { WorldRenderTweaks.swing(0.5f) }
        at("fill ~-1 ~1 ~2 ~1 ~2 ~3 dirt")
        look(5)
        check(swing() == null) { "the arm swings with nothing to do" }
        context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
        waitFor(context, { "the arm does not go with the blocks" }) { WorldRenderTweaks.swing(0.5f) != null }
        val seen = List(4) { swing().also { context.waitTick() } }
        context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
        check(seen.all { it != null } && seen.toSet().size == 4) { "the arm stands still: $seen" }
        waitFor(context, { "the arm did not come to rest" }) { WorldRenderTweaks.swing(0.5f) == null }
        at("fill ~-1 ~1 ~2 ~1 ~2 ~3 air")
    }

    /**
     * The server says each break with a sound and then the block, in turns. What others break has the same sound at
     * a place that you did not hit. After ten quiet seconds the streak is over and the best one is kept.
     */
    private fun flowstate() {
        fake.sidebar(" §7⏣ §bRoyal Mines", PURSE, BITS)
        fake.tab("Area: §bDwarven Mines", "Profile: §aApple")
        context.command("flowstate on")
        world.server.runCommand("gamemode survival @p")
        at("fill ~-1 ~1 ~2 ~1 ~1 ~2 obsidian")
        fake.give(0, item(Items.PRISMARINE_SHARD, "DIVAN_DRILL", "Drill") { put("enchantments", FLOWSTATE) })
        fake.select(0)
        look(5)
        check(!isStreakShown()) { "a streak without a block" }
        repeat(3) { mine() }
        waitFor(context, { "no card after a break" }) { "flowstate" in Hud.drawn.keys.map { it.name } }
        fake.chat("You used your Pickobulus Pickaxe Ability!")
        fake.chat("Your Pickobulus destroyed 140 blocks!")
        context.settle()
        context.takeScreenshot("flowstate")
        waitFor(context, { "it kept ${best()} blocks as the best" }) { best() == 3 * 2 + 140 }
        waitFor(context, { "the card stays" }) { "flowstate" !in Hud.drawn.keys.map { it.name } }
        at("fill ~-1 ~1 ~2 ~1 ~1 ~2 air")
        world.server.runCommand("gamemode creative @p")
        context.command("flowstate off")
    }

    private fun isStreakShown() = context.on { "flowstate" in Hud.drawn.keys.map { it.name } }

    private fun best() = ProfileFile("flowstate.json").json["best"]?.asInt

    /** The block that you hit and the one beside it go, and somebody else breaks a third. */
    private fun mine() {
        context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
        world.server.runOnServer<RuntimeException> { server ->
            val player = server.playerList.players.first()
            val hit = player.blockPosition().offset(0, 1, 2)

            fun sound(at: BlockPos) = player.connection.send(
                ClientboundSoundPacket(
                    BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.STONE_BREAK),
                    SoundSource.BLOCKS,
                    at.x + 0.5,
                    at.y + 0.5,
                    at.z + 0.5,
                    1f,
                    BREAKS,
                    0,
                ),
            )

            fun gone(at: BlockPos) =
                player.connection.send(ClientboundBlockUpdatePacket(at, Blocks.AIR.defaultBlockState()))
            sound(hit.west())
            gone(hit.west())
            sound(hit)
            gone(hit.east())
            sound(hit.east())
            gone(hit)
        }
        context.settle()
        context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
        at("fill ~-1 ~1 ~2 ~1 ~1 ~2 air")
        at("fill ~-1 ~1 ~2 ~1 ~1 ~2 obsidian")
        context.settle()
    }

    /** What you had before does not count; what a chest says of powder is not counted a second time. */
    private fun powder() {
        fun gemstone(count: String) = fake.sidebar(" §7⏣ §bJungle", PURSE, BITS, "§2᠅ §fGemstone: §d$count")
        fake.tab("Area: §bCrystal Hollows")
        context.command("powder on")
        gemstone("158,790")
        chest()
        gemstone("160,902")
        val all = "§fGemstone powder §72,112\n§fChests §71\n§aSludge Juice §7x25\n§fRough Ruby §7x123,456,789"
        waitFor(context, { Commands.run("loot") }) { Commands.run("loot") == all }
        waitFor(context, { "no card" }) { "powder" in Hud.drawn.keys.map { it.name } }
        context.takeScreenshot("powder")
        context.command("session pause")
        chest()
        gemstone("170,902")
        check(context.command("loot") == all) { "it counts in a pause: ${context.command("loot")}" }
        context.command("session pause")
        chest()
        gemstone("171,902")
        powderOnce()
        context.command("loot new")
        check(context.command("loot") == "§7No powder and no chest yet") { "the old count stays" }
        context.command("powder off")
    }

    private fun chest() {
        fake.chat("  §6§lCHEST LOCKPICKED ")
        fake.chat("    §dGemstone Powder §8x1,056")
        fake.chat("    §aSludge Juice §8x25")
        fake.chat("    §f\uE010 Rough Ruby Gemstone §8x123,456,789")
        fake.chat("§e§l" + "▬".repeat(64))
    }

    /** The rates have the powder too, but not while its own card says it. */
    private fun powderOnce() {
        listOf("rates view total", "rates shown on").forEach(context::command)
        waitFor(context, { "no rates" }) { "rates" in Hud.drawn.keys.map { it.name } }
        check(says("Gemstone powd", false)) { "powder stands on two cards" }
        context.command("powder powder off")
        check(says("Gemstone powd")) { "the card leaves the powder out, and so do the rates" }
        listOf("powder powder reset", "powder off").forEach(context::command)
        waitFor(context, { "the rates lost the powder" }) { "powder" !in Hud.drawn.keys.map { it.name } }
        check(says("Gemstone powd")) { "no card has the powder: ${Fits.all(context)}" }
        listOf("rates shown off", "rates view reset", "powder on").forEach(context::command)
    }

    /** Cards are read once a second. */
    private fun says(text: String, wanted: Boolean = true) = (1..20).any { (text in Fits.all(context)) == wanted }

    /** Ice from 25 on, an alert at 50, and a campfire takes all of it away. */
    private fun cold() {
        fun ice() = context.on { WorldRenderTweaks.ice() }

        fun sidebar(cold: Int) = fake.sidebar(" §7⏣ §bGlacite Tunnels", PURSE, BITS, "Cold: §b-$cold❄")
        fake.tab("Area: §bDwarven Mines")
        listOf("glacite on", "alerts on").forEach(context::command)
        sidebar(20)
        context.settle()
        check(ice() == 0f) { "ice at 20: ${ice()}" }
        sidebar(85)
        waitFor(context, { "no ice at 85: ${ice()}" }) { WorldRenderTweaks.ice() > 0.75f }
        waitFor(context, { "no alert" }) { "alerts" in Hud.drawn.keys.map { it.name } }
        context.takeScreenshot("cold")
        fake.chat("§6The warmth of the campfire reduced your §r§b❄ Cold §r§6to §r§a0§r§6!")
        waitFor(context, { "the ice stays: ${ice()}" }) { WorldRenderTweaks.ice() == 0f }
    }

    /** Pity in the tunnels; inside the corpses, and a sign at the one in sight until you open it. */
    private fun mineshaft() {
        fun card() = context.on { "glacite" in Hud.drawn.keys.map { it.name } }

        fake.tab("Area: §bDwarven Mines", "Pity:", " Glacite Mineshafts: §b124§8/§b2,000")
        check(says("124")) { "no pity: ${Fits.all(context)}" }
        context.takeScreenshot("pity")
        fake.sidebar(" §712/31/26 §8m12AB RUBY_C", " §7⏣ §bGlacite Mineshafts", PURSE, BITS, "Cold: §b-3❄")
        val corpses = arrayOf(" Lapis: §cNOT LOOTED", " Lapis: §cNOT LOOTED", " Umber: §cNOT LOOTED")
        fake.tab("Area: §bMineshaft", "Frozen Corpses:", *corpses)
        look(0)
        at("summon armor_stand ~ ~ ~8 $LAPIS")
        waitFor(context, { "no sign at the corpse: ${Waypoints.names}" }) { Waypoints.names == listOf("Lapis corpse") }
        check(card()) { "no card in the mineshaft" }
        context.takeScreenshot("corpse")
        fake.chat("  §b§l§9§lLAPIS §b§lCORPSE LOOT! ")
        fake.chat("    §9☠ Fine Onyx Gemstone §8x2")
        fake.chat("§a§l" + "▬".repeat(64))
        corpses[0] = " Lapis: §aLOOTED"
        fake.tab("Area: §bMineshaft", "Frozen Corpses:", *corpses)
        waitFor(context, { "a sign at an open corpse" }) { Waypoints.names.isEmpty() }
        check(says("1/2")) { "no open corpse: ${Fits.all(context)}" }
        context.takeScreenshot("mineshaft")
        val all = "§eMineshafts: §fRuby Crystal §71\n§eCorpses: §fLapis §71\n§eLoot: §fFine Onyx §72"
        check(context.command("mineshafts") == all) { context.command("mineshafts") }
        at("kill @e[type=armor_stand]")
        context.command("glacite off")
    }

    /** What a run gave, and what to do with a compass in the hand before it is used up. */
    private fun nucleus() {
        fun alert(text: String) = check(says(text)) { "not '$text': ${Fits.all(context)}" }
        context.command("nucleus on")
        fake.tab("Area: §bCrystal Hollows")
        world.server.runCommand("tp @p 513 100 513")
        fake.give(0, item(Items.COMPASS, "WISHING_COMPASS", "Wishing Compass"))
        fake.select(0)
        alert("outside of the nucleus")
        fake.chat("  §5§lCRYSTAL NUCLEUS LOOT BUNDLE ")
        fake.chat("    §9☠ Fine Onyx Gemstone §8x2")
        fake.chat("    §dGemstone Powder §8x1,056")
        fake.chat("§3§l" + "▬".repeat(64))
        val all = "§eRuns: §71\n§eLoot: §fFine Onyx §72"
        waitFor(context, { Commands.run("runs") }) { Commands.run("runs") == all }
        context.takeScreenshot("nucleus")
        context.command("nucleus off")
    }

    private fun look(down: Int) {
        world.server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 $down")
        context.settle()
    }

    private fun at(line: String) = world.server.runCommand("execute at @p run $line")

    /** On the thread of the game. */
    private fun number(line: String) = Commands.run(line).toInt()

    private companion object {
        /** The slot of the inventory for what you wear on the head. */
        const val HEAD = 39

        const val BREAKS = 0.7936508f
        const val LAPIS = "{equipment:{head:{id:leather_helmet,components:{custom_data:{id:LAPIS_ARMOR_HELMET}}}}}"
        val FLOWSTATE = CompoundTag().apply { putInt("ultimate_flowstate", 3) }
    }
}
