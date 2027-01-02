package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.configDir
import dev.omega24.geode.game.Ability
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.Gain
import dev.omega24.geode.game.InventoryChanges
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.Weight
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.EditedHud
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Texts
import dev.omega24.geode.loader.HotReloader
import dev.omega24.geode.ui.HudEditor
import dev.omega24.geode.ui.placedSize
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** An island with a sidebar, a drill and a sword that waits, for the tests that put parts of the HUD to other places. */
abstract class EditorStage : FabricClientGameTest {
    protected lateinit var context: ClientGameTestContext
    protected lateinit var fake: FakeSkyBlock

    protected abstract fun edit(world: TestSingleplayerContext)

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            fake.sidebar(*SIDEBAR)
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows")
            listOf("strip on", "grid on").forEach(context::command)
            fake.give(
                0,
                FakeSkyBlock.item(
                    Items.PRISMARINE_SHARD,
                    "DIVAN_DRILL",
                    "§6Divan's Drill",
                    "§7Fuel: §29,280§8/25k",
                    "§6Ability: Maniac Miner  §e§lRIGHT CLICK",
                    "§8Cooldown: §a115s",
                ) { putInt("drill_fuel", 9280) },
            )
            fake.chat("§aYou used your §r§6Maniac Miner §r§aPickaxe Ability!")
            fake.give(
                1,
                FakeSkyBlock.item(
                    Items.GOLDEN_SWORD,
                    "ROGUE_SWORD",
                    "§aRogue Sword",
                    "§6Ability: Speed Boost §e§lRIGHT CLICK",
                    "§8Cooldown: §a5s",
                ) { put("enchantments", CompoundTag().apply { putInt("ultimate_flowstate", 3) }) },
            )
            fake.select(1)
            fake.actionBar(ACTION_BAR)
            waitFor(context, { "no wait for the sword" }) {
                Ability.seconds(Dates.now(), "Speed Boost") > 0
            }
            edit(world)
            Fits.checkScreens()
        }
    }

    /** All parts of all modules at once, in a window that has room for that, and the editor is open. */
    protected fun fill(scale: Int) {
        context.window(2304, 1296, scale)
        val setup = listOf("gear on", "info on", "music on", "rates shown on", "goals add 80 Flawless Ruby")
        setup.forEach(context::command)
        listOf("glacite on", "timers on", "timers next 1").forEach(context::command)
        listOf("flowstate on", "flowstate idle on", "powder on", "powder keeps on").forEach(context::command)
        listOf("  §6§lCHEST LOCKPICKED ", "    §dGemstone Powder §8x1,056", "§e§l" + "▬".repeat(64)).forEach(fake::chat)
        val equipment = listOf(Items.GOLD_NUGGET, Items.LEATHER, Items.STRING, Items.FEATHER)
        fake.menu("(1/3) Loadouts", listOf(10, 19, 28, 37).zip(equipment.map(::ItemStack)).toMap())
        context.settle()
        fake.closeMenu()
        fake.tab(
            "§b§lInfo",
            "Area: §bCrystal Hollows",
            "",
            "§e§lPet:",
            " §7[Lvl 100] §6Bal",
            " §b§lMAX LEVEL",
            "",
            "§e§lEvent: §9Year of the Seal",
            " Ends In: §e2d",
            "",
            "Pity:",
            " Glacite Mineshafts: §b124§8/§b2,000",
        )
        fake.level(34, 0.6f)
        fake.boss(Component.literal("§fObjective: §eTalk to Gulliver"))
        fake.give(8, FakeSkyBlock.item(Items.ARROW, "ARROW", "§fArrow", "§7Remaining: 120"))
        context.setScreen { HudEditor(null) }
        feed()
    }

    /** What comes and goes is there again. */
    protected fun feed() {
        fake.actionBar(FULL_BAR)
        context.on {
            HotReloader.mixinCalls.spare().drawsRecordingSign(false, 2_282_000)
            // Nothing that comes into the inventory counts while a screen is open.
            InventoryChanges.changed.send(Gain("§fTest Stone", 1, Gain.ChangeSource.INVENTORY))
            // Rates need some time before they say anything.
            if (Session.items.busy < 30_000) {
                Session.items.add("§fTest Stone", 0.0, Dates.now() + 50_000)
                Session.changed.send(Unit)
            }
            // As many as it ever shows: with one more each time its height would hang on the speed of the PC.
            repeat(6) { Alerts.raise("§eA big one, $it", Weight.BIG) }
            Alerts.raise("§eA small one", Weight.SMALL)
        }
        context.settle()
    }

    protected fun clear() {
        fake.noBoss()
        context.on { Session.clear() }
        listOf(
            "gear off",
            "info off",
            "music off",
            "rates shown reset",
            "timers next reset",
            "goals remove Flawless Ruby",
        ).forEach(context::command)
    }

    /** The first room for [name] that is not where it is now, away from all others. */
    protected fun free(game: Minecraft, name: String): ScreenRectangle {
        val area = Hud.area(game.window.guiScaledWidth, game.window.guiScaledHeight)
        val seen = Hud.drawn.getValue(part(name))
        val now = placedSize(part(name), seen)

        // A line that is empty later has a frame of this height.
        fun high(rect: ScreenRectangle) = maxOf(rect.height(), 18)
        val others = Hud.taken.values.map { ScreenRectangle(it.position(), it.width(), high(it)) } + seen
        for (y in area.top()..area.bottom() - high(now) step 4) {
            for (x in area.left()..area.right() - now.width() step 4) {
                val room = ScreenRectangle(x - 5, y - 5, now.width() + 10, high(now) + 10)
                if (others.none(room::overlaps)) return at(now, x, y)
            }
        }
        error("no room for $name")
    }

    /** Stops all modules and starts them again with only what stands in the file. */
    protected fun fromFile() {
        val file = configDir.resolve("settings.json")
        val text = file.readText()

        fun on() = Modules.all().filter { it.isOn }.map { it.module.id }
        val before = context.on { on() }
        context.on { Modules.runOnly("nothing") }
        // It changes which modules are on, so that tells when the file has been read.
        file.writeText("{}")
        waitFor(context, { "an empty file changes nothing" }) { on() != before }
        file.writeText(text)
        waitFor(context, { "on are ${on()} and not $before" }) { on() == before }
        context.on { Modules.runOnly(null) }
        context.settle()
    }

    protected fun place(name: String) =
        checkNotNull(context.on { Hud.drawn[part(name)] }) {
            "$name cannot be seen"
        }

    protected fun at(rect: ScreenRectangle, x: Int, y: Int) = ScreenRectangle(x, y, rect.width(), rect.height())

    protected fun <T> same(now: T, wanted: T, what: () -> String) =
        check(now == wanted) { "${what()}: $now and not $wanted" }

    /** No part is on another one, outside of the screen or under the strip. */
    protected fun apart(name: String) = context.on {
        val limit = Hud.limit(it.window.guiScaledWidth, it.window.guiScaledHeight)
        val all = Hud.taken.map { (part, rect) -> part.name to rect }
        check(all.isNotEmpty()) { "$name: nothing is there" }
        val lines = it.gui.hud.chat.linesPerPage
        val top = it.window.guiScaledHeight - ChatBox.bottom() - lines * 9
        val chat = ScreenRectangle(0, top, ChatBox.right, lines * 9)
        val under = Hud.taken.filter { (part, rect) -> part.layout.free != null && rect.overlaps(chat) }
        check(lines == 0 || under.isEmpty()) { "$name: the chat at $chat lies on ${under.keys.map(HudPart::name)}" }
        all.forEachIndexed { i, (part, rect) ->
            check(limit.encompasses(rect)) { "$name: $part is outside: $rect of $limit" }
            all.drop(i + 1).forEach { (other, at) -> check(!at.overlaps(rect)) { "$name: $part lies on $other" } }
        }
    }

    /** Clicks the text that was drawn last, so not one that lies under the panel. */
    protected fun press(words: String, scale: Int) {
        var at: ScreenRectangle? = null
        Texts.seen = { text, state -> if ("$text" == words) at = state.bounds() ?: at }
        context.settle()
        Texts.seen = null
        val (x, y) = checkNotNull(at) { "no button $words" }.let {
            it.left() + it.width() / 2 to it.top() + it.height() / 2
        }
        context.input.setCursorPos((x + 0.5) * scale, (y + 0.5) * scale)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
    }

    /** Chooses it in the list of all parts, as the panel can lie on it. */
    protected fun choose(name: String, scale: Int) {
        if (context.on { EditedHud.panel?.second != null }) {
            press(
                "Back",
                scale,
            )
        }
        press(context.on { part(name).title }, scale)
    }

    protected fun part(name: String) = Hud.movable.first { it.name == name }

    protected fun grip(name: String): Pair<Int, Int> {
        val rect = place(name)
        val panel = context.on { EditedHud.panel?.first }
        return checkNotNull(
            (rect.left() + 1 until rect.right() - 1)
                .flatMap { x -> (rect.top() + 1 until rect.bottom() - 1).map { x to it } }
                .firstOrNull { (x, y) -> panel?.containsPoint(x, y) != true },
        ) { "the panel hides all of $name" }
    }

    /** Takes the part [name] where the panel leaves it free, moves its corner to [toX], [toY] and lets go after [seen]. */
    protected fun drag(
        name: String,
        scale: Int,
        toX: Int,
        toY: Int,
        seen: () -> Unit = {},
    ) {
        val rect = place(name)
        val (gripX, gripY) = grip(name)
        val x = (gripX + 0.5) * scale
        val y = (gripY + 0.5) * scale
        context.input.setCursorPos(x, y)
        context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
        for (step in 1..10) {
            context.input.setCursorPos(
                x + step * (toX - rect.left()) * scale / 10.0,
                y + step * (toY - rect.top()) * scale / 10.0,
            )
            context.waitTick()
        }
        seen()
        context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
    }

    protected companion object {
        val SIDEBAR = arrayOf(" §7⏣ §bJungle Temple", "§2᠅ §fMithril: §24,012,554", PURSE)
        const val ACTION_BAR = "§c500/500❤     §b-49 Mana (§6Speed Boost§b)     §b100/149✎ Mana"
        const val FULL_BAR = "§61,900/1,700\uE010     §3+79 Mining (125,894,538/0)     §a336\uE008     " +
            "§b312/848\uE003     §4111/130\uE028     §9Pressure: \uE01B40%"
    }
}
