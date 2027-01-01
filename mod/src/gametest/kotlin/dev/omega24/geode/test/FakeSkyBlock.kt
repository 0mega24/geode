package dev.omega24.geode.test

import com.google.gson.JsonObject
import com.mojang.authlib.GameProfile
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Perf
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.plain
import dev.omega24.geode.loader.HotReloader
import dev.omega24.geode.mixin.MenuSizeAccessor
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket
import net.minecraft.network.protocol.common.custom.BrandPayload
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerBossEvent
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.BossEvent.BossBarColor
import net.minecraft.world.BossEvent.BossBarOverlay
import net.minecraft.world.SimpleContainer
import net.minecraft.world.SimpleMenuProvider
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.inventory.MenuType
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.item.component.ItemLore
import net.minecraft.world.level.GameType
import net.minecraft.world.level.ItemLike
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraft.world.scores.DisplaySlot
import net.minecraft.world.scores.ScoreHolder
import net.minecraft.world.scores.criteria.ObjectiveCriteria
import java.util.EnumSet
import java.util.UUID

/** Sends the same kind of data as Hypixel from a local world, so no account and no server is needed. */
class FakeSkyBlock(private val context: ClientGameTestContext, private val world: TestSingleplayerContext) {
    /** Ticks that pass after each thing that is sent. */
    var wait = 3
    private val bossBar =
        ServerBossEvent(UUID(0, 1), Component.empty(), BossBarColor.PINK, BossBarOverlay.PROGRESS)

    fun sidebar(vararg lines: String) = sidebar(lines.map(Component::literal))

    private var isFirst = true

    fun sidebar(lines: List<Component>, title: String = "§e§lSKYBLOCK") {
        server { server ->
            val board = server.scoreboard
            board.getObjective(SIDEBAR)?.let(board::removeObjective)
            val shown =
                board
                    .addObjective(
                        SIDEBAR,
                        ObjectiveCriteria.DUMMY,
                        Component.literal(title),
                        ObjectiveCriteria.RenderType.INTEGER,
                        true,
                        null,
                    )
            lines.forEachIndexed { i, line ->
                val score = board.getOrCreatePlayerScore(ScoreHolder.forNameOnly("line$i"), shown)
                score.set(lines.size - i)
                score.display(line)
            }
            board.setDisplayObjective(DisplaySlot.SIDEBAR, shown)
        }
        // LiveTest took new code before, and the classes that it was built with stopped then.
        val isRunning = HotReloader.mixinCalls.javaClass.classLoader === Boards::class.java.classLoader
        if (isFirst && isRunning) begin(lines.last().plain)
        isFirst = false
    }

    /** Between two servers of Hypixel there is no side bar and no tab list for a moment. */
    fun noSidebar() {
        server { server -> server.scoreboard.run { getObjective(SIDEBAR)?.let(::removeObjective) } }
        tab()
    }

    /** What Hypixel says of itself when you join. */
    fun brand() = send(ClientboundCustomPayloadPacket(BrandPayload("Hypixel BungeeCord (2026.12.1.1) <- vanilla")))

    /**
     * Until the side bar with this [last] line was read, the one of a test before is still there, and the modules
     * remember it. How many ticks that takes goes by the PC.
     */
    private fun begin(last: String) {
        waitFor(context, { "the side bar is ${Boards.sidebar.map { it.plain }}" }) {
            Boards.sidebar.lastOrNull()?.plain == last
        }
        context.on { restart() }
    }

    /** Fills the whole list, as Hypixel does. */
    fun tab(vararg lines: String) = tab(lines.map(Component::literal))

    fun tab(lines: List<Component>) {
        val actions = EnumSet.allOf(ClientboundPlayerInfoUpdatePacket.Action::class.java)
        actions -= ClientboundPlayerInfoUpdatePacket.Action.INITIALIZE_CHAT
        val entries =
            List(80) { lines.getOrElse(it) { Component.empty() } }.mapIndexed { i, line ->
                val name = "!A-%02d".format(i)
                val id = UUID.nameUUIDFromBytes(name.toByteArray())
                ClientboundPlayerInfoUpdatePacket
                    .Entry(
                        id,
                        GameProfile(id, name),
                        true,
                        1,
                        GameType.SURVIVAL,
                        line,
                        true,
                        1000 - i,
                        null,
                    )
            }
        val packet = ClientboundPlayerInfoUpdatePacket(actions, emptyList())
        // The game only builds this packet from real players; Hypixel fills it with lines of text.
        ClientboundPlayerInfoUpdatePacket::class.java
            .getDeclaredField("entries")
            .apply { isAccessible = true }
            .set(packet, entries)
        send(packet)
    }

    fun chat(line: String) = chat(Component.literal(line))

    fun chat(line: Component) = player { it.sendSystemMessage(line) }

    fun actionBar(line: String) = actionBar(Component.literal(line))

    fun actionBar(line: Component) = player { it.sendOverlayMessage(line) }

    fun boss(line: Component) =
        player {
            bossBar.setName(line)
            bossBar.addPlayer(it)
        }

    fun noBoss() = player { bossBar.removePlayer(it) }

    /** Puts [stack] on the mouse. */
    fun carry(stack: ItemStack) = player {
        it.containerMenu.carried = stack
        it.containerMenu.broadcastChanges()
    }

    fun closeMenu() = player { it.closeContainer() }

    fun menu(title: String, items: Map<Int, ItemStack>, rows: Int = 6) =
        player {
            val chest = SimpleContainer(rows * 9)
            items.forEach(chest::setItem)
            it
                .openMenu(
                    SimpleMenuProvider(
                        { id, inventory, _ -> ChestMenu(TYPES[rows - 1], id, inventory, chest, rows) },
                        Component.literal(title),
                    ),
                )
        }

    /** As the server answers a click: nothing on the mouse, and other things in the open menu. */
    fun answer(items: Map<Int, ItemStack>) = player {
        it.containerMenu.carried = ItemStack.EMPTY
        items.forEach { (slot, stack) -> it.containerMenu.slots[slot].set(stack) }
        it.containerMenu.sendAllDataToRemote()
    }

    /** As Hypixel does it: the menu opens empty, and what is in it comes [late] ticks after. [each] runs every tick. */
    fun lateMenu(title: String, items: Map<Int, ItemStack>, late: Int, each: () -> Unit) {
        val chest = SimpleContainer(54)
        val before = wait
        wait = 0
        player {
            it.openMenu(
                SimpleMenuProvider(
                    { id, inventory, _ -> ChestMenu(TYPES[5], id, inventory, chest, 6) },
                    Component.literal(title),
                ),
            )
        }
        repeat(late) {
            context.waitTick()
            each()
        }
        server { items.forEach(chest::setItem) }
        repeat(8) {
            context.waitTick()
            each()
        }
        wait = before
    }

    /** Puts it into the chest two blocks south of the player. */
    fun fillChest(stack: ItemStack) = player {
        val chest = it.level().getBlockEntity(it.blockPosition().south(2)) as ChestBlockEntity
        chest.setItem(0, stack)
    }

    fun give(slot: Int, stack: ItemStack) = player { it.inventory.setItem(slot, stack) }

    /** Holds the item in this hotbar slot. */
    fun select(slot: Int) = send(ClientboundSetHeldSlotPacket(slot))

    fun level(level: Int, progress: Float) = send(ClientboundSetExperiencePacket(progress, 0, level))

    fun send(packet: Packet<*>) = player { it.connection.send(packet) }

    private fun player(run: (ServerPlayer) -> Unit) = server { run(it.playerList.players.first()) }

    private fun server(run: (MinecraftServer) -> Unit) {
        world.server.runOnServer<RuntimeException>(run)
        if (wait == 0) return
        // Some of it goes out with the next tick. A packet can take any number of ticks: they are faster than the network.
        context.waitTick()
        world.connection.waitForClientboundPackets()
        context.waitTicks(wait)
    }

    /** The Abiphone was open and had [name] in it. */
    fun contact(name: String) {
        menu("Abiphone Basic", mapOf(10 to item(Items.PLAYER_HEAD, "", name, "Left-click to call!")))
        context.settle()
        context.setScreen { null }
    }

    companion object {
        private const val SIDEBAR = "SBScoreboard"
        private val TYPES = listOf(
            MenuType.GENERIC_9x1,
            MenuType.GENERIC_9x2,
            MenuType.GENERIC_9x3,
            MenuType.GENERIC_9x4,
            MenuType.GENERIC_9x5,
            MenuType.GENERIC_9x6,
        )

        /** An item with the hidden data that Hypixel puts on it. */
        fun item(base: ItemLike, id: String, name: String, vararg lore: String, more: CompoundTag.() -> Unit = {}) =
            ItemStack(base).apply {
                if (lore.isNotEmpty()) set(DataComponents.LORE, ItemLore(lore.map(Component::literal)))
                set(DataComponents.CUSTOM_NAME, Component.literal(name))
                set(DataComponents.CUSTOM_DATA, CustomData.of(CompoundTag().apply { putString("id", id) }.apply(more)))
            }
    }
}

/** As long as the numbers of the player are: every picture shows whether they fit. */
const val COINS = "123,456,789"
const val PURSE = "Purse: §6$COINS"
const val BITS = "Bits: §b123,456"

/** Width, height and GUI scale of the windows in which that has to fit: of the player, of a usual one, and a small one. */
val SIZES = mapOf(
    "6" to Triple(3840, 2109, 6),
    "3" to Triple(1920, 1056, 3),
    "small" to Triple(854, 480, 2),
)

/**
 * The one way to wait: until [done], looked at once a tick. After ten seconds it fails and says [missing]. It goes by the
 * clock because files, sounds and other threads do; ticks run as fast as they can.
 */
fun waitFor(context: ClientGameTestContext, missing: () -> Any = { "nothing changed" }, done: () -> Boolean) {
    val end = System.nanoTime() + LIMIT_MS * 1_000_000
    while (!context.on { done() }) {
        check(System.nanoTime() < end) { "${context.on { missing() }}, after ${LIMIT_MS / 1000} seconds" }
        context.waitTick()
        Thread.sleep(1)
    }
}

private val LIMIT_MS = if (System.getProperty("geode.slow") == null) 10_000L else 30_000L

/**
 * Server and client have both handled what was sent until now: they tick in step. For what must not happen, where there
 * is no state to wait for.
 */
fun ClientGameTestContext.settle() = waitTicks(STEPS)

private const val STEPS = 3

/** Until the world is drawn whole. That goes by the PC, so after a recording at full speed much of it is still missing. */
fun ClientGameTestContext.whole() = waitFor(this, { "the world is not drawn" }) {
    Minecraft.getInstance().levelRenderer.hasRenderedAllSections()
}

/** Asks the game on its own thread. */
fun <T> ClientGameTestContext.on(ask: (Minecraft) -> T): T = computeOnClient<T, RuntimeException> { ask(it) }

/** What you would type behind `/geode`; fails when Geode does not take it. */
fun ClientGameTestContext.command(line: String): String =
    on { Commands.run(line) }.also { check(!it.startsWith("§c")) { "$line: $it" } }

/** The window of a test: its size in pixels, and then the GUI scale, which the game cuts to what fits the window. */
fun ClientGameTestContext.window(width: Int, height: Int, scale: Int) {
    input.resizeWindow(width, height)
    on { it.options.guiScale().set(scale) }
    settle()
}

/** The lines of a recording in the resources of the tests. */
fun recorded(file: String) = FakeSkyBlock::class.java
    .getResource("/$file")!!
    .readText()
    .trimEnd()
    .lines()

/** False in a speed run, and when `-Ponly=<test>` asks for another test. One that is wanted starts [anew], and
 * its line tells `scripts/game-tests` that it does. */
fun FabricClientGameTest.isWanted(context: ClientGameTestContext): Boolean {
    val isWanted = System.getProperty("geode.bench") == null &&
        System.getProperty("geode.only").let { it == null || javaClass.simpleName in it.split(",") }
    // A shared game does it between two tests, and may have the settings of the user.
    if (isWanted && System.getProperty("geode.shared") == null) {
        context.on {
            started
            anew()
        }
    }
    if (isWanted) println("game test: ${javaClass.simpleName}")
    TestClock.readsNumbers = false
    return isWanted
}

/**
 * Read once, before [anew] starts the modules again: at the start of a game a lot is not there yet, such as the font,
 * and a module that stops then is off for each player.
 */
private val started by lazy {
    val stopped = Modules.all().filter { it.isOn && !Modules.isRunning(it.module.id) }
    check(stopped.isEmpty()) { stopped.joinToString("\n", "off since the start:\n") { "${it.module.id}: ${it.error}" } }
}

/**
 * The usual settings, and modules that know nothing yet: a test before this one in the same game leaves both. Without
 * its mark the recorder would run, as for somebody who had Geode before it was off at the start.
 */
private fun anew() {
    val settings = Modules
        .all()
        .first()
        .module.settings
    check(settings.replace(JsonObject().apply { addProperty("defaults.recorder", true) }))
    restart()
}

private fun restart() {
    Modules.runOnly("nothing")
    Modules.runOnly(null)
}

/**
 * With `-Pfilm`, takes pictures for this many seconds of real time, for things that move. [each] runs before every
 * picture. The names end in the time in milliseconds, so the film can run as fast as it was.
 */
fun ClientGameTestContext.film(name: String, seconds: Double, each: () -> Unit = {}) {
    if (System.getProperty("geode.film") == null) return
    val start = System.currentTimeMillis()
    while (true) {
        val now = System.currentTimeMillis() - start
        if (now > seconds * 1000) return
        each()
        takeScreenshot("film-$name-%05d".format(now))
        waitTick()
    }
}

/** What Geode needs for what is on the screen now. The usual frame may take [most] milliseconds. */
fun speed(context: ClientGameTestContext, name: String, most: Double) {
    context.settle()
    context.runOnClient<RuntimeException> { Perf.restart() }
    val end = System.nanoTime() + 4_000_000_000
    while (System.nanoTime() < end) context.waitTick()
    val (usual, slow) = context.computeOnClient<Pair<Double, Double>, RuntimeException> {
        Perf.geode.millis(0.5) to Perf.geode.millis(0.99)
    }
    println("$name %.3f ms a frame, 1 of 100 %.3f".format(usual, slow))
    // A processor that draws the picture says nothing about the time of a real card.
    if (System.getProperty("geode.slow") == null) check(usual < most) { "$name is too slow" }
}

/** Puts the mouse on a slot of the open menu. */
fun ClientGameTestContext.hover(slot: Int, right: Double = 8.0, down: Double = 8.0) {
    val (x, y) = computeOnClient<Pair<Double, Double>, RuntimeException> { game ->
        val screen = game.gui.screen() as AbstractContainerScreen<*>
        val at = screen.menu.slots[slot]
        val scale = game.window.guiScale
        (field(screen, "leftPos") + at.x + right) * scale to (field(screen, "topPos") + at.y + down) * scale
    }
    input.setCursorPos(x, y)
    settle()
}

fun field(screen: AbstractContainerScreen<*>, name: String) =
    AbstractContainerScreen::class.java
        .getDeclaredField(name)
        .apply { isAccessible = true }
        .getInt(screen)

/** The lines of the tooltip under the mouse. Other mods ask for those of any item, also on threads of their own. */
class Pointed(private val context: ClientGameTestContext) {
    @Volatile var lines = emptyList<String>()
        private set

    init {
        ItemTooltipCallback.EVENT.register { stack, _, _, all ->
            if (stack === item()) lines = all.map { it.string }
        }
    }

    private fun item() = (screen() as? MenuSizeAccessor)?.`geode$pointed`()?.item

    private fun screen() = Minecraft.getInstance().gui.screen()

    /** Points at [slot] and waits until its tooltip is as [done] wants it. */
    fun at(slot: Int, missing: String, done: (List<String>) -> Boolean): List<String> {
        waitFor(context, { "no menu is open" }) { screen() is AbstractContainerScreen<*> }
        context.hover(slot)
        context.runOnClient<RuntimeException> { lines = emptyList() }
        waitFor(context, { "$missing of $slot: $lines" }) { lines.isNotEmpty() && done(lines) }
        return lines
    }
}
