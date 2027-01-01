package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Dates
import dev.omega24.geode.game.plainName
import dev.omega24.geode.mixin.MenuSizeAccessor
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen

/**
 * What each page can do stands in `pages/<page>.tsv`, and whoever draws a page anew has to keep all of it. The lists of
 * recorded menus are run here, with each value of the setting that changes the page.
 */
class PagesTest : FabricClientGameTest {
    private class Can(line: String) {
        private val parts = line.split('\t')
        val kind = parts[0]
        val what = parts[1]
        val leads = parts[2]
        val looks = parts[3].split(' ')
        val back = parts[4].toInt()
    }

    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock
    private lateinit var replay: Replay
    private var clear = {}
    private val sent = mutableListOf<String>()
    private var sentAt = 0L

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        TestClock.readsNumbers = true
        this.context = context
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            clear = { world.server.runCommand("clear @p") }
            replay = Replay(context, world, fake, recorded("menus.jsonl"))
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            fake.tab("Area: §bHub", "Profile: §aApple", " ", "§6§lPet:", " §7[Lvl 100] §6Bal", " §b§lMAX LEVEL")
            val server = context.on { it.singleplayerServer }
            ClientSendMessageEvents.ALLOW_COMMAND.register { line ->
                if (Minecraft.getInstance().singleplayerServer !== server) return@register true
                sent += line
                sentAt = Dates.now()
                false
            }
            context.window(1920, 1056, 3)
            val wrong = PAGES.flatMap(::misses)
            check(wrong.isEmpty()) { wrong.joinToString("\n", "These pages cannot do this:\n") }
        }
    }

    private fun misses(page: String): List<String> {
        val lines = recorded("pages/$page.tsv")
        val (_, menu, setting) = lines.first { it.startsWith("# run\t") }.split('\t')
        val rows = lines.filter { !it.startsWith("#") }.map(::Can)
        val looks = rows.flatMap { it.looks }.distinct() - NOT_RUN
        return looks
            .flatMap { look ->
                context.command("menu $setting $look")
                rows.filter { look in it.looks }.mapNotNull { row ->
                    open(menu, row.back)
                    val found = runCatching { reach(row) }.getOrElse { "${it.message}" }
                    close()
                    "$page, $setting $look: ${row.kind} ${row.what} (${row.leads}): $found".takeIf {
                        found != row.leads
                    }
                }
            }.also { context.command("menu $setting reset") }
    }

    private fun open(menu: String, back: Int) {
        if (menu == "inventory") {
            context.on { it.gui.setScreen(InventoryScreen(it.player!!)) }
        } else {
            check(replay.show("menu", menu, back)) { "$menu is not recorded" }
        }
        context.input.setCursorPos(1.0, 1.0)
        context.settle()
    }

    /** What was on the mouse went into the inventory. */
    private fun close() {
        fake.closeMenu()
        context.setScreen { null }
        clear()
        context.settle()
    }

    /** Where the row leads: what a click took or sent, or the row itself when what it names can be read. */
    private fun reach(row: Can): String = when (row.kind) {
        "slot", "right" -> {
            hover(row.what.toInt())
            press(if (row.kind == "right") InputConstants.MOUSE_BUTTON_RIGHT else InputConstants.MOUSE_BUTTON_LEFT)
            carried()
        }

        "key" -> {
            context.input.pressKey(InputConstants.getKey("key.keyboard.${row.what}").value)
            context.settle()
            carried()
        }

        "hover" -> {
            hover(row.what.toInt())
            Fits.all(context).let { all -> if (row.leads in all) row.leads else "only '${all.takeLast(SOME)}'" }
        }

        "command" -> {
            waitFor(context) { Dates.now() - sentAt > CALM_MS }
            sent.clear()
            press(row.what)
            sent.joinToString()
        }

        "turn" -> {
            press(row.what)
            Fits.find(context, row.leads)
            row.leads
        }

        "text" -> {
            Fits.find(context, row.what)
            row.leads
        }

        "gone" -> {
            if (row.what in Fits.all(context)) "it is there" else row.leads
        }

        else -> {
            "no such kind"
        }
    }

    private fun hover(slot: Int) {
        check(slots()[slot].x >= OUT) { "out of sight" }
        context.hover(slot)
        val at = context.on { (it.gui.screen() as MenuSizeAccessor).`geode$pointed`()?.index }
        check(at == slot) { "the mouse is on $at" }
    }

    private fun press(words: String) {
        Fits.find(context, words).let { (x, y) -> context.input.setCursorPos(x, y) }
        context.settle()
        press(InputConstants.MOUSE_BUTTON_LEFT)
    }

    private fun press(button: Int) {
        context.input.pressMouse(button)
        context.settle()
    }

    private fun slots() = (context.on { it.gui.screen() } as AbstractContainerScreen<*>).menu.slots

    private fun carried() = context.on { game ->
        game.player!!
            .containerMenu.carried
            .let { if (it.isEmpty) "nothing" else it.plainName }
    }

    private companion object {
        /** Those with a recorded menu; the other lists are only written down. */
        val PAGES = listOf("pets", "sets", "loadouts", "inventory", "commissions", "tree", "minion", "stash")
        const val NOT_RUN = "-"

        /** Slots that you cannot see are far away from the menu. */
        const val OUT = -500
        const val SOME = 200

        /** A bit more than `Chats` waits between two lines. */
        const val CALM_MS = 260
    }
}
