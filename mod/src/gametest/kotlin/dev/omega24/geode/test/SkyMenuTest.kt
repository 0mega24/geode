package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Dates
import dev.omega24.geode.game.Due
import dev.omega24.geode.game.Dues
import dev.omega24.geode.game.plainName
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** Each row of `skyblock-menu.tsv` in each look that has it: what the SkyBlock menu can do, it can do however it looks. */
class SkyMenuTest : FabricClientGameTest {
    private class Can(val kind: String, val what: String, val leads: String, val looks: List<String>, val back: Int)

    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock
    private lateinit var replay: Replay
    private lateinit var pointed: Pointed
    private val sent = mutableListOf<String>()
    private var sentAt = 0L

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            replay = Replay(context, world, fake, recorded("menus.jsonl"))
            pointed = Pointed(context)
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            fake.tab("Area: §bHub", "Profile: §aApple")
            fake.give(9, ItemStack(Items.DIAMOND))
            val server = context.on { it.singleplayerServer }
            ClientSendMessageEvents.ALLOW_COMMAND.register { line ->
                if (Minecraft.getInstance().singleplayerServer !== server) return@register true
                sent += line
                sentAt = Dates.now()
                false
            }
            context.on { Dues.put(Due("forge.1", "Diamond Drill", Dates.now() - 1, "/warp forge", isTold = true)) }
            PICTURES.forEach { (width, height, scale) ->
                context.window(width, height, scale)
                LOOKS.forEach { picture(it, "${width / scale}x${height / scale}") }
            }
            // Only the pictures, for who works on the look.
            val sizes = if (System.getProperty("geode.rows") == "pictures") emptyList() else SIZES
            val wrong = sizes.flatMap { (width, height, scale) ->
                context.window(width, height, scale)
                LOOKS.flatMap { look -> misses(look, "${width / scale}x${height / scale}") }
            }
            context.command("menu skyLook reset")
            context.on { Dues.remove("forge.1") }
            check(wrong.isEmpty()) { wrong.joinToString("\n", "The SkyBlock menu cannot do this:\n") }
            Fits.checkScreens()
        }
    }

    private fun picture(look: String, size: String) {
        context.command("menu skyLook $look")
        open(0)
        context.shot("sky-${System.getProperty("geode.setup") ?: "default"}-$look-$size")
        fake.closeMenu()
    }

    private fun misses(look: String, size: String): List<String> {
        context.command("menu skyLook $look")
        return ROWS.filter { look in it.looks }.mapNotNull { row ->
            open(row.back)
            val found = runCatching { reach(row) }.getOrElse { "${it.message}" }
            fake.closeMenu()
            "$look at $size: ${row.kind} ${row.what} (${row.leads}): $found".takeIf { found != row.leads }
        }
    }

    private fun open(back: Int) {
        check(replay.show("menu", MENU, back)) { "not recorded" }
        context.input.setCursorPos(1.0, 1.0)
        context.settle()
    }

    /** Where the row leads: what a click took or sent. */
    private fun reach(row: Can): String = when (row.kind) {
        "slot", "right" -> {
            val slot = row.what.toInt()
            scrolled { slots()[slot].x > OUT }
            pointed.at(slot, "the text") { row.leads in it.first() }
            press(if (row.kind == "right") InputConstants.MOUSE_BUTTON_RIGHT else InputConstants.MOUSE_BUTTON_LEFT)
            carried()
        }

        "yours" -> {
            scrolled { slots()[CHEST].x > OUT }
            context.hover(CHEST)
            press(InputConstants.MOUSE_BUTTON_LEFT)
            if (carried() == "Diamond") row.leads else "took '${carried()}'"
        }

        "command" -> {
            waitFor(context) { Dates.now() - sentAt > CALM_MS }
            sent.clear()
            var at: Pair<Double, Double>? = null
            scrolled { runCatching { at = Fits.find(context, row.what) }.isSuccess }
            at?.let { (x, y) -> context.input.setCursorPos(x, y) }
            context.settle()
            press(InputConstants.MOUSE_BUTTON_LEFT)
            sent.joinToString()
        }

        else -> {
            scrolled { runCatching { Fits.find(context, row.what) }.isSuccess }
            row.leads
        }
    }

    /** What has no room in the window is there after some turns of the wheel. */
    private fun scrolled(isThere: () -> Boolean) {
        repeat(TURNS) {
            if (isThere()) return
            context.input.scroll(-1.0)
            context.settle()
        }
        error("not there")
    }

    private fun press(button: Int) {
        context.input.pressMouse(button)
        context.settle()
    }

    private fun slots() = (context.on { it.gui.screen() } as AbstractContainerScreen<*>).menu.slots

    private fun carried() = context.on { game ->
        game.player!!
            .containerMenu.carried
            .let { if (it.isEmpty) "" else it.plainName }
    }

    private companion object {
        const val MENU = "SkyBlock Menu"
        val LOOKS = listOf("you", "map", "list", "chest")
        val SIZES = listOf(Triple(1920, 1056, 3))
        val PICTURES = SIZES + listOf(Triple(1920, 1056, 4), Triple(2576, 1440, 3), Triple(2576, 1440, 6))
        val ROWS = recorded("skyblock-menu.tsv").filter { !it.startsWith("#") }.map { line ->
            val (kind, what, leads, looks, back) = line.split('\t')
            Can(kind, what, leads, looks.split(' '), back.toInt())
        }

        /** The first of your own slots. */
        const val CHEST = 54

        /** Slots that you cannot see are far away from the menu. */
        const val OUT = -500
        const val TURNS = 30

        /** A bit more than `Chats` waits between two lines. */
        const val CALM_MS = 260
    }
}
