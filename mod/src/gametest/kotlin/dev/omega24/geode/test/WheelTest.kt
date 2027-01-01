package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Modules
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.KeyMapping
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.item.Items

/** The wheel learns pets and loadouts from their menus, marks your pick there, and the keys screen takes new keys. */
class WheelTest : FabricClientGameTest {
    private val sent = ArrayList<String>()

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.input.resizeWindow(1920, 1056)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
        ClientSendMessageEvents.COMMAND.register { sent += it }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bDwarven Village", PURSE)
            // The game ignores the first move of the mouse after a menu.
            context.input.moveCursor(1.0, 0.0)
            menus(context, fake)
            numbers(context, fake)
            wheels(context, fake)
            warps(context)
            keys(context)
            Fits.checkScreens()
        }
    }

    private fun menus(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fake.menu("(1/2) Pets", pets(0) + (53 to item(Items.ARROW, "", "Next Page")))
        context.waitTicks(3)
        fake.menu("(2/2) Pets", pets(6) + (45 to item(Items.ARROW, "", "Previous Page")))
        context.waitTicks(3)
        val sets =
            listOf(
                "Ruby mining" to Items.DIAMOND_HELMET,
                "Powder" to Items.GOLDEN_HELMET,
                "Foraging" to Items.LEATHER_HELMET,
            )
        val slots = sets.mapIndexed { i, (name, icon) ->
            14 + i to item(icon, "", name, "Helmet: Some Helmet", "Pet: [Lvl 100] Bal", "HOTM: Heart of the Mountain 1")
        }
        fake.menu("(1/3) Loadouts", slots.toMap())
        context.waitTicks(3)
        val barn =
            item(
                Items.WHEAT,
                "",
                "The Barn - Spawn",
                "/warp barn",
                "",
                "Collection: Potato VI",
                "",
                "Warp not unlocked!",
            )
        fake.menu("Fast Travel", mapOf(13 to barn))
        context.waitTicks(3)
        fake.closeMenu()
        context.waitTicks(3)
        context.input.moveCursor(1.0, 0.0)
    }

    /** Key 1 stands for the first pet, which is out, and 9 for none: both leave the pet under the mouse where it is. */
    private fun numbers(context: ClientGameTestContext, fake: FakeSkyBlock) {
        val out = 10 to item(Items.BONE, "PET", "[Lvl 100] ${NAMES.first()}", "Mining Pet", "", "Click to despawn!")
        fake.menu("(1/2) Pets", pets(0) + out)
        context.hover(UNDER)
        for (key in listOf(InputConstants.KEY_1, InputConstants.KEY_9)) {
            context.input.pressKey(key)
            context.settle()
            val stays = context.computeOnClient<Boolean, RuntimeException> { game ->
                (game.gui.screen() as? AbstractContainerScreen<*>)
                    ?.menu
                    ?.slots
                    ?.get(UNDER)
                    ?.item
                    ?.isEmpty == false
            }
            check(stays) { "key $key took the pet under the mouse" }
        }
        fake.closeMenu()
        context.settle()
        context.input.moveCursor(1.0, 0.0)
    }

    private fun pets(from: Int) = NAMES
        .drop(from)
        .take(6)
        .mapIndexed { i, name ->
            10 + i to
                item(listOf(Items.BONE, Items.EGG, Items.FEATHER)[i % 3], "PET", "[Lvl ${100 - i}] $name", "Mining Pet")
        }.toMap()

    private fun point(context: ClientGameTestContext, right: Double, down: Double) {
        context.input.moveCursor(right, down)
        context.waitTicks(2)
    }

    /** The names on the open wheel. Its class belongs to the module, which no test knows. */
    private fun entries() = Hud.drawn.keys
        .filter { it.name == "wheel" }
        .flatMap { it.read("tiles") as List<*> }
        .map { "${it!!.read("entry").read("name")}" }

    private fun Any.read(name: String) = javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this)

    private fun wheels(context: ClientGameTestContext, fake: FakeSkyBlock) {
        context.input.holdKey(InputConstants.KEY_G)
        context.waitTicks(3)
        context.shot("wheel-open")
        point(context, 14.0, -14.0)
        context.shot("wheel-storage")
        // From the fourth entry its own wheel opens: the pets.
        point(context, 3.0, 31.0)
        waitFor(context, { "no wheel of the pets, but ${entries()}" }) {
            entries().any { entry -> NAMES.any { it in entry } }
        }
        context.waitTicks(3)
        context.shot("wheel-pets")
        point(context, 0.0, 40.0)
        context.shot("wheel-pet")
        sent.clear()
        context.input.releaseKey(InputConstants.KEY_G)
        context.waitTicks(3)
        check(sent == listOf("pets")) { "the wheel sent $sent" }
        fake.menu("(1/2) Pets", pets(0) + (53 to item(Items.ARROW, "", "Next Page")))
        context.waitTicks(3)
        context.shot("wheel-marked")
        context.setScreen { null }
        context.waitTicks(3)
        context.input.moveCursor(1.0, 0.0)
        context.waitTicks(3)
        context.input.holdKey(InputConstants.KEY_G)
        context.film("wheel", 5.0) { FILM.removeFirstOrNull()?.let { (x, y) -> context.input.moveCursor(x, y) } }
        context.input.pressKey(InputConstants.KEY_ESCAPE)
        context.input.releaseKey(InputConstants.KEY_G)
        context.setScreen { null }
        context.waitTicks(3)
    }

    private fun warps(context: ClientGameTestContext) {
        run(context, "warp")
        context.shot("warp-list")
        context.input.typeChars("cry")
        context.waitTicks(2)
        context.shot("warp-typed")
        sent.clear()
        context.input.pressKey(InputConstants.KEY_RETURN)
        context.waitTicks(3)
        check(sent == listOf("warp crystals")) { "Enter sent $sent" }
        for ((width, height) in listOf(1920 to 1053, 1440 to 792, 960 to 720)) {
            context.window(width, height, 3)
            run(context, "warp")
            context.input.setCursorPos(1.0, 1.0)
            context.settle()
            context.shot("warp-${width / 3}")
            val faults = Fits.measure(context).faults()
            check(faults.isEmpty()) { "the warps in $width x $height: $faults" }
        }
        context.window(1920, 1056, 3)
        // What stands behind the command is in the field, all of it.
        run(context, "warp cry")
        context.settle()
        Fits.frame(context).lines().let { check("cry" in it) { "the field does not show cry: $it" } }
        run(context, "warp")
        context.input.setCursorPos(1.0, 1.0)
        // The barn needs a potato collection, and a click there says so too.
        val (x, y) = Fits.find(context, "The Barn")
        context.input.setCursorPos(x, y)
        context.settle()
        context.shot("warp-locked")
        check("Potato VI" in Fits.frame(context)) { "the barn does not say what it needs" }
        sent.clear()
        click(context, "Hub")
        check(sent == listOf("warp hub")) { "a click sent $sent" }
        context.setScreen { null }
    }

    private fun click(context: ClientGameTestContext, words: String) {
        val (x, y) = Fits.find(context, words)
        context.input.setCursorPos(x, y)
        context.settle()
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
    }

    /** The server of the test has no `/warp`, and its own `/time` must stay as it is. */
    private fun completes(context: ClientGameTestContext) {
        fun offers(line: String) = context.computeOnClient<List<String>?, RuntimeException> { game ->
            val connection = checkNotNull(game.connection)
            connection.commands
                .getCompletionSuggestions(connection.commands.parse(line, connection.suggestionsProvider))
                .getNow(null)
                ?.list
                ?.map { it.text }
        }
        check(offers("warp hollows") == listOf("crystals")) { "Tab offers ${offers("warp hollows")}" }
        check(offers("joindungeon m7") == listOf("MASTER_CATACOMBS_FLOOR_SEVEN")) {
            "Tab offers ${offers("joindungeon m7")}"
        }
        context.setScreen { ChatScreen("/warp ", false) }
        context.input.typeChars("d")
        context.waitTicks(4)
        context.shot("keys-tab")
        context.setScreen { null }
        run(context, "keys off")
        context.waitTicks(2)
        check(offers("warp hollows").isNullOrEmpty()) { "Without the module Tab still offers places" }
        run(context, "keys on")
        context.waitTicks(2)
    }

    /** A key that comes with Geode does one thing: neither the game nor a mod of the pack has it too.
     * The wheel takes its key away from the game. */
    private fun defaults(context: ClientGameTestContext) = context.runOnClient<RuntimeException> { game ->
        val rare = listOf(KeyMapping.Category.CREATIVE, KeyMapping.Category.DEBUG, KeyMapping.Category.SPECTATOR)
        val taken = game.options.keyMappings
            .filter { it.category !in rare }
            .map { it.defaultKey.name } + OF_THE_PACK
        val twice = Modules
            .all()
            .flatMap { it.settings }
            .filter {
                it.kind.let { kind -> kind is Kind.Key && !kind.inMenus } && it.key != "wheel.key" &&
                    it.default in taken
            }.map { "${it.key} on ${it.default}" }
        check(twice.isEmpty()) { "keys that act twice: $twice" }
    }

    private fun keys(context: ClientGameTestContext) {
        defaults(context)
        run(context, "hotkey add c /craft")
        run(context, "hotkey add alt+j /ec")
        run(context, "hotkey add o /pets")
        // Keys with long names, which make their column wider.
        run(context, "hotkey add right.control+page.down /bz")
        run(context, "hotkey add key.mouse.5 /ah")
        run(context, "short add h /warp hub")
        completes(context)
        for ((width, height) in listOf(1920 to 1053, 1440 to 792, 960 to 720)) {
            context.window(width, height, 3)
            open(context)
            context.input.setCursorPos(1.0, 1.0)
            context.settle()
            context.shot("keys-${width / 3}")
            val closed = faults(context)
            check(closed.isEmpty()) { "the keys in $width x $height: $closed" }
            // The game has the key O for the friends.
            click(context, "/pets")
            context.input.setCursorPos(1.0, 1.0)
            context.settle()
            context.shot("keys-open-${width / 3}")
            val opened = faults(context)
            check(opened.isEmpty()) { "an open key in $width x $height: $opened" }
        }
        context.window(1920, 1056, 3)
        open(context)
        // "Add a key", then Alt and N, then the command.
        click(context, "Add a key")
        context.shot("keys-waits")
        context.input.holdKey(InputConstants.KEY_LALT)
        context.waitTick()
        context.input.pressKey(InputConstants.KEY_N)
        context.waitTick()
        context.input.releaseKey(InputConstants.KEY_LALT)
        context.input.typeChars("/sacks")
        context.waitTicks(2)
        context.shot("keys-added")
        context.setScreen { null }
        context.waitTicks(3)
        sent.clear()
        context.input.holdKey(InputConstants.KEY_LALT)
        context.waitTick()
        context.input.pressKey(InputConstants.KEY_N)
        context.input.releaseKey(InputConstants.KEY_LALT)
        context.waitTicks(3)
        check(sent == listOf("sacks")) { "Alt and N sent $sent" }
        for (key in listOf("c", "alt+j", "o", "alt+n", "right.control+page.down", "key.mouse.5")) {
            run(
                context,
                "hotkey remove $key",
            )
        }
        // With the other keys gone, the short words are in sight.
        open(context)
        click(context, "/h runs /warp hub")
        context.shot("keys-short")
        click(context, "Remove")
        check("/h runs" !in Fits.all(context)) { "the short word stays" }
        context.setScreen { null }
    }

    /** Two lines may have the same key, which is no name that stands there twice. */
    private fun faults(context: ClientGameTestContext) =
        Fits.measure(context).faults().filterNot { it.what.startsWith("the same text") }

    private fun open(context: ClientGameTestContext) {
        val keys = Modules.all().first { it.module.id == "keys" }.module
        context.setScreen { checkNotNull(keys.screen)(null) }
        context.settle()
    }

    private fun run(context: ClientGameTestContext, line: String) {
        val answer = context.computeOnClient<String, RuntimeException> { Commands.run(line) }
        check(!answer.startsWith("§c")) { "$line: $answer" }
        context.waitTicks(3)
    }

    private companion object {
        /** The slot of another pet. */
        const val UNDER = 12

        /** Iris: reload, on and off, and its list. Litematica: its menu and its overlay. They are not in this game. */
        val OF_THE_PACK = listOf("r", "k", "o", "i", "m").map { "key.keyboard.$it" }

        val NAMES =
            listOf(
                "Bal",
                "Mole",
                "Ocelot",
                "Tiger",
                "Armadillo",
                "Ammonite",
                "Mithril Golem",
                "Enderman",
                "Elephant",
                "Bee",
            )
        val FILM = ArrayDeque(
            List(3) { 0.0 to 0.0 } + List(2) { 8.0 to -8.0 } + List(3) { 0.0 to 0.0 } + List(3) { 3.0 to 11.0 } +
                List(5) { 0.0 to 0.0 } + List(2) { 8.0 to 8.0 } + List(2) { 0.0 to 0.0 } + List(3) { -9.0 to 2.0 },
        )
    }
}
