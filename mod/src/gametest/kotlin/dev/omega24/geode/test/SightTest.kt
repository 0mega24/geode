package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.game.BlockGroupOutline
import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.VisibleBlocks
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.sounds.SoundEventListener
import net.minecraft.world.item.Items
import net.minecraft.world.phys.HitResult
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** What gets a mark: only what you see, never what is behind a wall. And bites, hotspots, chests and larger menus. */
class SightTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var world: TestSingleplayerContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.window(1920, 1056, 3)
        context.worldBuilder().create().use { world ->
            this.world = world
            fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bRoyal Mines", PURSE)
            fake.tab("Area: §bDwarven Mines")
            world.server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 0")
            listOf("highlights on", "highlights titanium pink").forEach(context::command)
            ground()
            mobs()
            tasks()
            beside()
            listOf("highlights titanium reset", "highlights off").forEach(context::command)
            hotspot()
            chests()
            lock()
            corpse()
            menu()
        }
    }

    /** What Hypixel sends: the mob, and a stand with its text right after it. The last one is behind a wall. */
    private fun mobs() {
        at("fill ~4 ~ ~7 ~6 ~3 ~7 stone")
        val texts = listOf(
            "enderman ~-2 ~ ~6" to "§8[§7Lv55§8] §cZealot §a13k§f/§a13k§c❤",
            "husk ~1 ~ ~6" to "§6✯ §cCrypt Lurker §a5M§c❤",
            "husk ~5 ~ ~8" to "§cZealot §a1§c❤",
        )
        for ((mob, text) in texts) {
            at("summon $mob {NoAI:1b,Silent:1b}")
            stand(mob.substringAfter(' ').replaceFirst(" ~ ", " ~2 "), text)
        }
        context.command("highlights names zealot aqua")
        waitFor(context, { "mobs ${Mobs.all.map { it.name }}, lit ${lit()}" }) {
            Mobs.all.map { it.name }.sorted() == listOf("Crypt Lurker", "Zealot", "Zealot") &&
                lit() == listOf("Crypt Lurker", "Zealot")
        }
        // The wall away: now the last one has its line too.
        at("fill ~4 ~ ~7 ~6 ~3 ~7 air")
        waitFor(context, { "without the wall only ${lit()}" }) { lit().size == texts.size }
        context.command("highlights names reset")
        at("kill @e[type=!player]")
    }

    /** The mob of a commission is lit until the chat says that it is done; the tab list is late. One is behind a wall. */
    private fun tasks() {
        fun work(state: String) =
            fake.tab("Area: §bDwarven Mines", "", "§9§lCommissions:", " §fGlacite Walker Slayer: $state")
        at("fill ~4 ~ ~7 ~6 ~3 ~7 stone")
        for ((x, name) in listOf("~-2" to "Glacite Walker", "~1" to "Goblin", "~5" to "Glacite Walker")) {
            val z = if (x == "~5") "~8" else "~6"
            at("summon husk $x ~ $z {NoAI:1b,Silent:1b}")
            stand("$x ~2 $z", "§8[§7Lv24§8] §f\ue07a\ue07b §c$name §a888§f/§a888§c❤")
        }
        work("§c40%")
        waitFor(context, { "mobs ${Mobs.all.map { it.name }}, lit ${lit()}" }) {
            Mobs.all.size == 3 && lit() == listOf("Glacite Walker")
        }
        fake.chat("§a§lGLACITE WALKER SLAYER §eCommission Complete! Visit the King to claim your rewards!")
        waitFor(context, { "still lit: ${lit()}" }) { lit().isEmpty() }
        work("§aDONE")
        context.settle()
        work("§c0%")
        waitFor(context, { "the same one again: ${lit()}" }) { lit() == listOf("Glacite Walker") }
        context.command("highlights tasks off")
        waitFor(context, { "off, but lit: ${lit()}" }) { lit().isEmpty() }
        context.command("highlights tasks reset")
        fake.tab("Area: §bDwarven Mines")
        at("fill ~4 ~ ~7 ~6 ~3 ~7 air")
        at("kill @e[type=!player]")
    }

    private fun lit() = Mobs.all
        .filter { WorldRenderTweaks.glows(it.entity) != 0 }
        .map { it.name }
        .sorted()

    /** In a wall, each with only its front open, and there stands something that is no full block. */
    private fun beside() {
        at("fill ~-7 ~ ~4 ~7 ~3 ~6 minecraft:stone")
        // How high it is, what stands in front of it, and whether you see it from here.
        val front = listOf(
            Triple(0, "light_blue_carpet", true),
            Triple(0, "snow[layers=1]", true),
            Triple(0, "snow[layers=5]", true),
            Triple(0, "snow[layers=7]", true),
            Triple(0, "smooth_stone_slab[type=bottom]", true),
            Triple(2, "smooth_stone_slab[type=top]", true),
            Triple(0, "stone_stairs[facing=east]", true),
            Triple(0, "glass", true),
            Triple(0, "oak_fence", true),
            // Its high side covers the block, and the others are full.
            Triple(0, "stone_stairs[facing=south]", false),
            Triple(0, "snow[layers=8]", false),
            Triple(0, "smooth_stone_slab[type=double]", false),
            Triple(0, "stone", false),
        )
        front.forEachIndexed { i, (up, block, _) ->
            at("setblock ~${i - 6} ~$up ~4 minecraft:polished_diorite")
            at("setblock ~${i - 6} ~$up ~3 minecraft:$block")
        }
        // Behind the wall, with a carpet beside it.
        at("fill ~-1 ~ ~7 ~1 ~1 ~7 minecraft:polished_diorite")
        at("fill ~-1 ~ ~8 ~1 ~ ~8 minecraft:light_blue_carpet")
        waitFor(context, { "${Commands.run("finds")} titanium blocks have a line" }) {
            Commands.run("finds").toInt() == front.count { it.third }
        }
        val wrong = context.on { game ->
            val level = game.level!!
            val player = game.player!!
            front.mapIndexedNotNull { i, (up, block, isOpen) ->
                val pos = player.blockPosition().offset(i - 6, up, 4)
                val seen = VisibleBlocks.isSeen(level, player, pos)
                val sides = BlockGroupOutline.of(level, listOf(pos)).size.first
                "$block: seen $seen, $sides sides".takeIf { seen != isOpen || (sides == 1) != isOpen }
            } +
                listOfNotNull(
                    "behind the wall".takeIf {
                        VisibleBlocks.isSeen(level, player, player.blockPosition().offset(0, 0, 7))
                    },
                )
        }
        check(wrong.isEmpty()) { wrong.joinToString("; ") }
        at("fill ~-7 ~ ~3 ~7 ~3 ~8 minecraft:air")
    }

    /** Boxes and names of what lies there: the rarer of two names that touch stays, and there is none behind the wall. */
    private fun ground() {
        at("fill ~3 ~ ~5 ~5 ~2 ~5 stone")
        val items = listOf(
            "~-3 ~ ~5" to Triple("§6Divan's Drill", "LEGENDARY DRILL", 1),
            "~-1 ~ ~4" to Triple("§fCoal", "COMMON", 12),
            "~-0.7 ~ ~5" to Triple("§aEnchanted Coal", "UNCOMMON", 3),
            "~1.5 ~ ~5" to Triple("§5Flawless Ruby", "EPIC", 1),
            "~4 ~ ~6" to Triple("§dBehind the wall", "MYTHIC", 1),
        )
        val pile =
            List(40) {
                "~${-2 - it % 5 * 0.03} ~ ~${4 + it / 5 * 0.02}" to if (it == 20) items[3].second else items[1].second
            }

        fun names(wanted: Set<String>) = WorldTexts.now(context).let { check(it == wanted) { "the names are $it" } }

        fun lay(place: String, item: Triple<String, String, Int>) {
            val (name, rarity, count) = item
            at(
                "summon item $place {PickupDelay:32767,Item:{id:\"minecraft:emerald\",count:$count,components:" +
                    "{custom_name:\"$name\",lore:[\"$rarity\"]}}}",
            )
        }
        for ((place, item) in items) lay(place, item)
        for (shown in listOf("both", "name", "box")) {
            context.command("beams labels $shown")
            repeat(3) { context.settle() }
            names(if (shown == "box") emptySet() else setOf("Divan's Drill", "Enchanted Coal §7x3", "Flawless Ruby"))
            context.shot("ground-$shown")
        }
        context.command("beams labels both")
        context.command("beams labelLeast epic")
        context.command("beams labelSize 150")
        repeat(3) { context.settle() }
        names(setOf("Divan's Drill", "Flawless Ruby"))
        context.setScreen(::SettingsScreen)
        names(emptySet())
        context.setScreen { null }
        context.shot("ground-epic")
        listOf("beams labelLeast reset", "beams labelSize reset").forEach(context::command)
        at("kill @e[type=item]")
        for ((place, item) in pile) lay(place, item)
        repeat(3) { context.settle() }
        names(setOf("Flawless Ruby"))
        context.shot("ground-pile")
        context.command("beams labels reset")
        at("kill @e[type=item]")
        at("fill ~3 ~ ~5 ~5 ~2 ~5 air")
    }

    /** You can tell others where it is, and a rod in it has its bites. */
    private fun hotspot() {
        at("fill ~-6 ~-1 ~1 ~6 ~-1 ~13 minecraft:water")
        stand("~ ~2 ~7", "HOTSPOT")
        stand("~ ~1.7 ~7", "+2 Double Hook Chance")
        context.settle()
        for (i in 0 until 40) {
            val turn = 2 * PI * i / 40
            val place = "~%.3f ~ ~%.3f".format(Locale.ROOT, 3.5 * cos(turn), 7 + 3.5 * sin(turn))
            at("particle minecraft:end_rod $place 0 0 0 0 1 force")
        }
        waitFor(context, { Commands.run("hotspot") }) { "Enter" in Commands.run("hotspot") }
        context.waitForScreen(ChatScreen::class.java)
        context.setScreen { null }
        fake.give(0, item(Items.FISHING_ROD, "ROD_OF_THE_SEA", "Rod"))
        fake.select(0)
        context.settle()
        context.input.pressKey { it.keyUse }
        waitFor(context, { "no bobber in the water" }) {
            Minecraft
                .getInstance()
                .player
                ?.fishing
                ?.isInWater == true
        }
        bite()
        at("kill @e[type=!player]")
        at("fill ~-6 ~-1 ~1 ~6 ~-1 ~13 minecraft:grass_block")
        fake.give(0, item(Items.STICK, "", "Stick"))
    }

    /** A bite makes one sound, ours, whichever of the two of Hypixel comes first. Other plings are still there. */
    private fun bite() {
        val pling = "playsound minecraft:block.note_block.pling master @p ~ ~ ~ 1"
        val sign = "execute as @e[type=fishing_bobber] at @s run summon armor_stand ~ ~0.5 ~ " +
            "{Tags:[bite],Invisible:1b,NoGravity:1b,Marker:1b,CustomName:\"!!!\"}"
        val heard = mutableListOf<Float>()
        val ear = SoundEventListener { sound, _, _ ->
            if (sound.identifier.path == "block.note_block.pling") heard += sound.pitch
        }

        fun hears(name: String, wanted: Float, vararg lines: String) {
            context.on { heard.clear() }
            for (line in lines) {
                at(line)
                context.settle()
            }
            waitFor(context, { "$name: no sound" }) { heard.isNotEmpty() }
            // A second one would come a little later.
            repeat(4) { context.settle() }
            check(context.on { heard.toList() } == listOf(wanted)) { "$name: heard $heard and not $wanted" }
            at("kill @e[tag=bite]")
            context.settle()
        }
        context.on { it.soundManager.addListener(ear) }
        hears("bite sound off", 1f, pling, sign)
        context.command("alerts bite on")
        hears("pling first", 1.6f, pling, sign)
        hears("sign first", 1.6f, sign, pling)
        hears("no bite", 1f, pling)
        hears("other pitch", 0.5f, "$pling 0.5")
        context.command("alerts bite reset")
        context.on { it.soundManager.removeListener(ear) }
    }

    /** It leads to one chest, then to the next, then to none. */
    private fun chests() {
        fake.tab("Area: §bCrystal Hollows")
        listOf("chests on", "chests lead on").forEach(context::command)

        fun leads(up: Int?) = waitFor(context, { "it leads to ${Waypoints.goal?.name} ${Waypoints.goal?.at}" }) {
            val goal = Waypoints.goal
            val feet = Minecraft
                .getInstance()
                .player!!
                .blockPosition()
                .y
            if (up == null) goal == null else goal != null && "Chest" in goal.name && goal.at.y == feet + up
        }
        fake.chat("§aYou uncovered a treasure chest!")
        at("setblock ~1 ~ ~4 minecraft:chest[facing=north]")
        leads(0)
        at("setblock ~-1 ~1 ~4 minecraft:chest[facing=north]")
        fake.chat("§aYou uncovered a treasure chest!")
        context.settle()
        at("setblock ~1 ~ ~4 minecraft:air")
        leads(1)
        at("setblock ~-1 ~1 ~4 minecraft:air")
        leads(null)
        // One of nature: nothing is said about it.
        at("setblock ~3 ~ ~4 minecraft:chest[facing=north]")
        context.settle()
        leads(null)
        at("setblock ~3 ~ ~4 minecraft:air")
        listOf("chests lead reset", "chests off").forEach(context::command)
    }

    /** Sparks at the lock show where to look, and after the first chest it says how many turns are left. */
    private fun lock() {
        context.command("chests on")
        fake.chat("§aYou uncovered a treasure chest!")
        at("setblock ~ ~1 ~3 minecraft:chest[facing=north]")
        waitFor(context, { "it leads to no chest" }) { Minecraft.getInstance().hitResult?.type == HitResult.Type.BLOCK }
        context.settle()

        fun sound(name: String) = at("playsound minecraft:$name master @p ~ ~ ~ 1 1")
        repeat(3) { sound("entity.experience_orb.pickup") }
        sound("block.chest.open")
        sound("entity.experience_orb.pickup")
        // One that goes on by itself: a spark is gone after a moment.
        val spark = "particle minecraft:crit ~0.2 ~3 ~-0.6 0 0 0 0 1 force"
        at("setblock ~ ~-2 ~3 minecraft:repeating_command_block{auto:1b,Command:\"$spark\"}")
        context.settle()
        context.takeScreenshot("lock")
        at("setblock ~ ~-2 ~3 minecraft:stone")
        at("setblock ~ ~1 ~3 minecraft:air")
        context.command("chests off")
    }

    /** Seen once, a corpse keeps its mark behind a wall, until you open it. One that you never saw has none. */
    private fun corpse() {
        fake.tab("Area: §bMineshaft")
        // It would count this corpse for good, also for a test after this one.
        listOf("glacite off", "highlights on").forEach(context::command)

        fun body(at: String, helmet: String) = at(
            "summon armor_stand $at {NoGravity:1b,equipment:{head:{id:\"minecraft:lapis_block\",count:1," +
                "components:{\"minecraft:custom_data\":{id:\"$helmet\"}}}}}",
        )

        fun marks(vararg wanted: String) = waitFor(context, { "marks: ${Waypoints.names}, not ${wanted.toList()}" }) {
            Waypoints.names.filter { "corpse" in it } == wanted.toList()
        }
        body("~-2 ~ ~7", "LAPIS_ARMOR_HELMET")
        marks("Lapis corpse")
        context.takeScreenshot("corpse-seen")
        at("fill ~-4 ~ ~4 ~4 ~3 ~4 minecraft:stone")
        body("~2 ~ ~7", "MINERAL_HELMET")
        context.settle()
        marks("Lapis corpse")
        context.takeScreenshot("corpse-behind")
        fake.chat("  §9§lLAPIS §r§b§lCORPSE LOOT! ")
        marks()
        at("fill ~-4 ~ ~4 ~4 ~3 ~4 minecraft:air")
        marks("Tungsten corpse")
        at("kill @e[type=!player]")
        listOf("highlights off", "glacite on").forEach(context::command)
    }

    private fun menu() {
        fun scale(wanted: Int) = waitFor(context, { "the scale is ${Minecraft.getInstance().window.guiScale}" }) {
            Minecraft.getInstance().window.guiScale == wanted
        }
        context.command("menu size 4")
        fake.menu("Chest", mapOf(10 to item(Items.DIAMOND, "", "Diamond")))
        scale(4)
        fake.closeMenu()
        scale(3)
        context.command("menu size reset")
    }

    private fun stand(at: String, name: String) = at(
        "summon armor_stand $at {Marker:1b,Invisible:1b,NoGravity:1b,CustomNameVisible:1b,CustomName:\"$name\"}",
    )

    private fun at(line: String) = world.server.runCommand("execute at @p run $line")
}
