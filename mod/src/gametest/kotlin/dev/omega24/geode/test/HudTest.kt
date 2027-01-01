package dev.omega24.geode.test

import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.configDir
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.Weight
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.loader.HotReloader
import dev.omega24.geode.mixin.MenuSizeAccessor
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** Recorded sidebars, tab lists and boss bars: no text of the HUD is cut or lies on another one, and it goes when it should. */
class HudTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock
    private lateinit var world: TestSingleplayerContext

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            this.world = world
            fake = FakeSkyBlock(context, world)
            Fits.start()
            atHotbar()
            context.window(1920, 1056, 3)
            hollows()
            shows("in the Crystal Hollows")
            islands()
            recording()
            notices()
            extras()
            events()
            bars()
            moreOnTheBars()
            barLooks()
            context.window(854, 480, 2)
            shows("in a small window")
            context.window(1920, 1056, 3)
            theme()
            unknown()
            leaves()
            Fits.stop()
            check(listOf("grid", "bars", "barlook", "scoreboard", "strip").all(Modules::isRunning)) {
                "a HUD module stopped"
            }
        }
    }

    /** What a new player has: the hotbar of the game with our bars, also while Hypixel says no mana. */
    private fun atHotbar() {
        fake.tab(*TAB)
        fake.sidebar(*SIDEBAR)

        fun bars() = Hud.drawn.entries
            .single { it.key.name == "bars" }
            .value
        for ((name, window) in SIZES) {
            val (width, height, scale) = window
            context.window(width, height, scale)
            fake.actionBar("§61,900/1,700\uE010     §a336\uE008     §b312/848\uE003")
            shows("at the hotbar, $name")
            val whole = bars()
            fake.actionBar("§61,900/1,700\uE010     §a336\uE008     §223,837/25k Drill Fuel")
            context.settle()
            shows("without mana, $name")
            check(bars() == whole) { "without mana the bars go from $whole to ${bars()}" }
        }
        listOf("strip on", "grid on").forEach(context::command)
    }

    private fun shows(where: String) {
        check(context.on { Hud.drawn.values.any { it.width() > 0 } }) { "$where: nothing is drawn" }
        Fits.check(context)
    }

    private fun hollows() {
        fake.give(0, ItemStack(Items.ENDER_PEARL, 14))
        fake.tab(*TAB)
        fake.sidebar(*SIDEBAR)
        // Hypixel sends it again and again; something new stands in it.
        repeat(2) {
            fake.actionBar(
                "§c1,992/2,400\uE010     §b+274.4 Mining (62.1%)     §a318\uE008     §b844/1,170\uE003     §6Odd new thing",
            )
        }
        check(ScreenTextReader.sidebar.none { "Odd" in it.text }) { "the action bar is in the sidebar" }
    }

    /** Real tab lists of Hypixel with other names, in the places that the first versions got wrong. */
    private fun islands() {
        context.window(2576, 1415, 4)
        fake.level(34, 0.6f)
        for (island in listOf("private-island", "dwarven-mines")) {
            fake.tab(*recorded("tab/$island.txt").toTypedArray())
            fake.actionBar("§61,900/1,700\uE010     §3+79 Mining (125,894,538/0)     §a336\uE008     §b312/848\uE003")
            // A new item is written above the bars.
            fake.give(12, ItemStack(Items.EMERALD, 5))
            fake.select(2)
            shows(island)
        }
        context.input.holdKey { it.keyPlayerList }
        context.settle()
        shows("the tab list")
        context.input.releaseKey { it.keyPlayerList }
        fake.tab(*TAB)
        context.window(1920, 1056, 3)
    }

    /** The sign of ReplayMod as it calls us, with three pickups; the real one is in [RecordTest]. */
    private fun recording() {
        fun say(
            isPaused: Boolean,
        ) = context.on { HotReloader.mixinCalls.spare().drawsRecordingSign(isPaused, 2_282_000) }

        fun now() = Hud.drawn.entries
            .firstOrNull { it.key.name == "replay" }
            ?.value
            ?.width()

        fun sign() = context.on { _ -> now() }

        // It goes a second after the last word of ReplayMod, and a slow machine may take longer than that for a picture.
        fun waits(isPaused: Boolean, isWanted: Boolean) =
            waitFor(context, { "paused $isPaused: the sign is ${now()} wide" }) {
                HotReloader.mixinCalls.spare().drawsRecordingSign(isPaused, 2_282_000)
                (now() != null) == isWanted
            }
        for ((name, window) in SIZES) {
            val (width, height, scale) = window
            context.window(width, height, scale)
            for (style in listOf("dot", "dot and time", "only when paused")) {
                context.command("replay style $style")
                val widths = listOf(false, true).map { isPaused ->
                    for ((i, gem) in listOf("Ruby", "Sapphire", "Aquamarine").withIndex()) {
                        val item =
                            FakeSkyBlock
                                .item(Items.EMERALD, "PERFECT_${gem.uppercase()}_GEM", "§6Perfect $gem Gemstone")
                        fake.give(20 + i, item.copyWithCount(if (isPaused) 40 else 20))
                    }
                    check(!say(isPaused)) { "ReplayMod draws its own sign too" }
                    context.settle()
                    waits(isPaused, isPaused || style != "only when paused")
                    shows("recording, $style, paused $isPaused, $name")
                    context.shot("recording-$name-$style-$isPaused".replace(' ', '-'))
                    waits(isPaused, isPaused || style != "only when paused")
                    sign()
                }
                check((widths[0] == null) == (style == "only when paused") && widths[1] != null) { "$style: $widths" }
            }
        }
        waitFor(context, { "the sign stays when nothing records" }) { sign() == null }
        context.command("replay off")
        check(say(false)) { "ReplayMod has no sign while ours is off" }
        context.command("replay on")
        context.command("replay style reset")
        context.window(1920, 1056, 3)
    }

    /** A notice stands beside an open menu or waits until it is closed; what calls you now is one line in its headline. */
    private fun notices() {
        val slots = (0 until 54).associateWith { ItemStack(Items.EMERALD, 64) }
        val sizes = SIZES + ("4" to Triple(2576, 1415, 4)) + ("narrow" to Triple(1280, 1056, 4))
        for ((name, window) in sizes) {
            val (width, height, scale) = window
            context.window(width, height, scale)
            fake.menu("Your Bags", slots)
            context.on {
                Alerts.raise("§eA goblin raid starts in 20 seconds, $name", Weight.SMALL)
                Alerts.raise("§cYour pickaxe ability is ready, $name", Weight.BIG)
            }
            context.settle()
            val (menu, drawn) = context.on { game ->
                val screen = game.gui.screen() as MenuSizeAccessor
                val menu = with(screen) {
                    ScreenRectangle(`geode$left`(), `geode$top`(), `geode$width`(), `geode$height`())
                }
                menu to Hud.drawn.mapKeys { it.key.name }
            }
            context.shot("notices-$name")
            val note = drawn["notes"]
            check(note == null || !note.overlaps(menu)) { "$name: the notice $note lies on the menu $menu" }
            val call = checkNotNull(drawn["alerts"]) { "$name: the alert is not there" }
            val isLine = call.height() <= LINE && call.bottom() <= menu.top() + HEADLINE
            check(!call.overlaps(menu) || isLine) { "$name: the alert $call lies on the menu $menu" }
            val level = drawn["experience"]
            check(level == null || !level.overlaps(menu)) { "$name: the level $level lies on the menu $menu" }
            fake.closeMenu()
            shows("the strip, $name")
            waitFor(context, { "$name: the notice is lost" }) { Hud.drawn.keys.any { it.name == "notes" } }
            waitFor(context, { "$name: the notice stays" }) { Hud.drawn.keys.none { it.name == "notes" } }
        }
        context.window(1920, 1056, 3)
    }

    /** What only shows when it matters, and the equipment, which only a menu tells. */
    private fun extras() {
        context.command("gear on")
        val items = listOf(Items.GOLD_NUGGET, Items.DYE.red(), Items.LEATHER, Items.STAINED_GLASS_PANE.lightGray())
        fake.menu("(1/3) Loadouts", listOf(10, 19, 28, 37).zip(items.map(::ItemStack)).toMap())
        fake.closeMenu()
        fake.actionBar(
            "§61,900/1,700\uE010     §a336\uE008     §b312/848\uE003     §4111/130\uE028     §9Pressure: \uE01B40%",
        )
        shows("with gear and pressure")
        for (card in listOf("reset", "on", "off")) {
            context.command("theme card $card")
            context.settle()
            shows("with gear and pressure, card $card")
            context.shot("hud-card-$card")
            val hasArmor = context.on { Hud.drawn.keys.any { it.name == "armor" } }
            check(hasArmor == (card != "on")) { "card $card: the armor that you do not wear is drawn: $hasArmor" }
        }
        context.command("theme card reset")
        context.command("gear off")
    }

    /** An event, a warning and several drops at once. */
    private fun events() {
        fake.tab(*TAB, "§e§lEvent: §9Year of the Seal", " Ends In: §e2d")
        fake.boss(Component.literal("§e§lEVENT §6§LRAFFLE §e§lACTIVE IN §b§lDIVAN'S GATEWAY §e§lfor §a§l02:43"))
        fake.chat("§c⚑ §eThe §cGoblin Raid §eevent starts in §a20 §eseconds!")
        for (drop in listOf("§9Goblin Omelette", "§9Synthetic Heart", "§5Robotron Reflector", "§9Control Switch")) {
            fake.chat("§6§lRARE DROP! $drop §b(+101% ✯ Magic Find)")
        }
        shows("with an event and drops")
        fake.noBoss()
        fake.tab(*TAB)
    }

    private fun bars() {
        context.command("bars height 5")
        for (style in listOf("line", "blocks", "pips", "frame", "slant", "glass", "vanilla")) {
            for (number in listOf("above", "inside")) {
                context.command("bars style $style")
                context.command("bars number $number")
                context.settle()
                shows("bars $style, number $number")
            }
        }
        listOf("style", "number", "height").forEach { context.command("bars $it reset") }
    }

    /** Where they fill, and how their numbers are written; the helmet has its bones, and each letter a colour. */
    private fun barLooks() {
        val line = "§c1,234/1,705\uE010     §a270\uE008     §b312/848\uE003     §21,250/3k Drill Fuel"
        context.command("bars height 5")
        context.command("barlook maximum on")
        context.command("barlook between spaced /")
        for ((fill, style) in listOf("from the right" to "vanilla", "from the middle" to "glass")) {
            context.command("barlook fill $fill")
            context.command("bars style $style")
            fake.actionBar(line)
            context.settle()
            shows("bars $fill, $style")
            context.shot("bars-$style")
        }
        context.command("barlook health pink")
        context.command("barlook rainbow on")
        context.command("bars more skeleton helmet bones")
        world.server.runCommand("item replace entity @p armor.head with bone[custom_data={id:\"SKELETON_HELMET\"}]")
        for (place in listOf("~3 ~ ~", "~ ~ ~3")) {
            world.server.runCommand(
                "execute at @p run summon armor_stand $place {Invisible:1b,NoGravity:1b," +
                    "Passengers:[{id:\"minecraft:item\",PickupDelay:32767,Item:{id:\"minecraft:bone\",count:1}}]}",
            )
        }
        fake.actionBar(line)
        waitFor(context, { "the bones do not show" }) {
            context.on { _ -> Hud.drawn.keys.any { it.name == "extras" } }
        }
        val colors =
            context.on {
                ScreenTextReader.paint
                    ?.invoke(Component.literal("Fuel"))
                    ?.siblings
                    ?.map { it.style.color }
            }
        check(colors?.distinct()?.size == 4) { "not a rainbow: $colors" }
        shows("with bones and a rainbow")
        context.shot("bars-bones")
        world.server.runCommand("kill @e[type=armor_stand]")
        world.server.runCommand("kill @e[type=item]")
        world.server.runCommand("item replace entity @p armor.head with air")
        listOf("style", "height", "more").forEach { context.command("bars $it reset") }
        listOf("fill", "maximum", "between", "health", "rainbow").forEach { context.command("barlook $it reset") }
    }

    /** Overflow mana, what a wand heals and the time in the Rift, with the lines that Skyblocker is tested with. */
    private fun moreOnTheBars() {
        fake.actionBar("§61,605/1,305❤+§c120▄     §a270§a❈ Defense     §b548/548✎ §3200ʬ")
        context.settle()
        shows("with overflow mana and healing")
        context.shot("bars-overflow")
        context.command("bars more effective health, damage reduction, true defense, health change")
        fake.actionBar("§c1,605/1,705\uE010     §a270\uE008     §f25\uE027     §b548/548\uE003")
        context.settle()

        fun width() = context.on { _ ->
            Hud.drawn.entries
                .firstOrNull { it.key.name == "extras" }
                ?.value
                ?.width() ?: 0
        }
        val before = width()
        fake.actionBar("§c1,234/1,705\uE010     §a270\uE008     §f25\uE027     §b548/548\uE003")
        waitFor(context, { "no change of the health beside $before" }) { width() > before }
        shows("with all numbers")
        context.shot("bars-numbers")
        check(context.on { "\uE027" !in "${ScreenTextReader.left?.string}" }) { "true defense stands there twice" }
        context.command("bars more reset")
        fake.tab("§b§lInfo", "Area: §bThe Rift")
        fake.actionBar("§771m31sф Left     §7⏣ §dWizard Tower     §b209/209✎ Mana")
        context.settle()
        shows("in the Rift")
        context.shot("bars-rift")
        fake.tab(*TAB)
    }

    /** Saving the theme in an editor changes the running game; what you wrote yourself wins over a theme of the game. */
    private fun theme() {
        val file = configDir.resolve("theme.json")
        val before = file.readText()
        file.writeText("""{ "coins": "#123456" }""")
        waitFor(context, { "the colour of the file is not used" }) { Theme.coins == 0xFF123456.toInt() }
        context.command("theme colors light")
        check(Theme.coins == 0xFF123456.toInt() && !Theme.hasShadow) { "the light theme is not used" }
        context.settle()
        shows("in the light theme")
        context.command("theme colors reset")
        file.writeText(before)
        waitFor(context, { "the dark theme did not come back" }) {
            Theme.coins == 0xFFFFB84D.toInt() && Theme.hasShadow
        }
    }

    /** What nobody reads is kept for us, without the name of the lobby. */
    private fun unknown() {
        context.on { ScreenTextReader.save() }
        val file = dataDir.resolve("unknown.json")

        fun text() = runCatching { file.readText() }.getOrDefault("")
        waitFor(context, { "unknown.json has ${text()}" }) { "Odd new thing" in text() && "Brand new event" in text() }
        check("m123AB" !in text()) { "the lobby is in unknown.json" }
    }

    /** The list of mods and the like have the whole window for themselves, and another game has the HUD of Minecraft. */
    private fun leaves() {
        context.setScreen { object : Screen(Component.literal("Mods")) {} }
        waitFor(context, { "the HUD lies on ${Hud.drawn.keys.map { it.name }}" }) { Hud.drawn.isEmpty() }
        context.setScreen { null }
        waitFor(context, { "the HUD did not come back" }) { Hud.drawn.isNotEmpty() }
        fake.sidebar("Rank: MVP")
        fake.tab("Someone")
        waitFor(context, { "outside of SkyBlock are ${Hud.drawn.keys.map { it.name }}" }) { Hud.drawn.isEmpty() }
    }

    private companion object {
        /** One line of text with its edge, and how far down the headline of a menu goes. */
        const val LINE = 12
        const val HEADLINE = 20
        val TAB = arrayOf(
            "§b§lPlayers §f(19)",
            "§b§lInfo",
            "Area: §bCrystal Hollows",
            " Server: §8m123AB",
            "",
            "§9§lCommissions:",
            " §fRuby Collector: §e64%",
            " §fGoblin Slayer: §c25%",
            " §fHard Stone: §aDONE",
            "",
        )
        val SIDEBAR = arrayOf(
            "§712/26/26 §8m123AB",
            " ",
            " §fLate Winter 16th",
            " §710:50am §e☀",
            " §7\uE067 §6Goblin Queen's Den",
            "  ",
            "§f$PURSE",
            "§f$BITS",
            "   ",
            "§2᠅ §fGemstone: §d158,790",
            "§2᠅ §fMithril: §24,012,554",
            "    ",
            "Brand new event 12",
            "§ewww.hypixel.net",
        )
    }
}
