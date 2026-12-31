package dev.omega24.geode.module.wheel

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.core.pairs
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Icons
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.OneActionPerPress
import dev.omega24.geode.game.Warps
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.show
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** Hold the key, move the mouse a little, let go: that is one press and sends one command. */
class Main : Module() {
    override val page = SettingsPage.KEYS
    override val title = "Command wheel"

    private val memory = Memory()

    override fun Scope.start() {
        val wheel = Wheel()
        val key by setting("key", "Wheel key", "key.keyboard.g", Kind.Key)
        val entries by setting(
            "entries",
            "Entries",
            ENTRIES,
            ListSetting("Add an entry", isPair = true, most = Wheel.MOST),
        )
        setting("radius", "Size", 44, Kind.Number(36..80, 4)) { wheel.radius = it }.also { wheel.radius = it.value }
        setting("reach", "Mouse distance", 12, Kind.Number(4..40, 2)) { wheel.reach = it }
            .also { wheel.reach = it.value }
        switch("pointer", "Show the pointer") { wheel.hasPointer = it }.also { wheel.hasPointer = it.value }
        setting("wait", "Next wheel after", 350, Kind.Number(100..1000, 50, " ms")) {
            wheel.wait = it / 1000f
        }.also { wheel.wait = it.value / 1000f }

        val pick = Pick(memory)
        show(wheel)
        look(WorldRenderTweaks::turn) { x, y ->
            if (wheel.isOpen) {
                val options = Minecraft.getInstance().options
                wheel.move(if (options.invertMouseX().get()) -x else x, if (options.invertMouseY().get()) -y else y)
            }
            wheel.isOpen
        }
        GameEvents.key.listen {
            if (it != key || !Boards.place.inSkyBlock) return@listen
            GameEvents.takeKey()
            OneActionPerPress.keep(it)
            wheel.open(pairs(entries).take(Wheel.MOST).map { (name, what) -> entry(name, what, pick) })
        }
        GameEvents.letGo.listen { if (it == key) wheel.take()?.run?.invoke() }
        GameEvents.tick.listen {
            // A menu came in between, or the window lost the key.
            if (wheel.isOpen && !GameEvents.isHeld(key)) {
                wheel.close()
                OneActionPerPress.drop()
            }
        }
        onStop(wheel::close)
        Menus.filled.listen {
            memory.read(it)
            memory.readWarps(it)
        }
        with(pick) { start() }
        command("warp", "opens the list of warps", { Warps.entries.map { it.word } }) { words ->
            openWarps(words)
            "§7Opening the warps"
        }
    }

    private fun openWarps(typed: String = "") {
        val game = Minecraft.getInstance()
        // After a command the chat closes first, and would take the list with it.
        if (game.gui.screen() is ChatScreen) {
            game.schedule { game.gui.setScreen(WarpScreen(memory, typed)) }
        } else {
            game.gui.setScreen(WarpScreen(memory, typed))
        }
    }

    private fun entry(name: String, what: String, pick: Pick): Entry {
        val kind = Memory.Kind.entries.firstOrNull { it.id == what }
        return when {
            kind != null -> {
                Entry(name, Icons.of(what), "Let go for ${kind.command}, stay for the wheel", { sub(kind, pick) }) {
                    Chats.send(kind.command)
                }
            }

            what == WarpScreen.WARPS -> {
                Entry(name, Icons.of(what), "Let go for the list, stay for the wheel", ::warps) { openWarps() }
            }

            else -> {
                Entry(name, Icons.of(what), what) { Chats.send(what) }
            }
        }
    }

    private fun sub(kind: Memory.Kind, pick: Pick) = memory
        .often(kind, Wheel.MOST)
        .map { seen -> Entry(kind.short(seen.name), seen.icon, seen.note) { pick.start(kind, seen) } }
        .ifEmpty {
            listOf(
                Entry("Open ${kind.command} once", ItemStack(Items.PAPER), "The wheel learns them from the menu") {
                    Chats.send(kind.command)
                },
            )
        }

    private fun warps(): List<Entry> {
        val open = Warps.entries.filter { memory.lock(it.word).isEmpty() }
        val places = Memory.often(open, Wheel.MOST - 1) {
            2 * memory.uses(WarpScreen.WARPS, it.word) + if (it in Warps.FIRST) 1 else 0
        }
        return listOf(Entry("All warps", ItemStack(Items.COMPASS), "The list") { openWarps() }) +
            places.map { warp ->
                Entry(warp.title, ItemStack(warp.icon()), "/warp ${warp.word}") {
                    if (Chats.send("/warp ${warp.word}")) memory.use(WarpScreen.WARPS, warp.word)
                }
            }
    }

    companion object {
        private const val ENTRIES = "Sacks = /sacks, Storage = /storage, Loadouts = loadouts, Pets = pets, " +
            "Warps = warps, Bazaar = /bz, Wiki = /geode wiki-page, Crafting = /craft"
    }
}

/** What you picked from the wheel, until you click it in its menu. Geode only marks the slot; the click is yours. */
class Pick(private val memory: Memory) {
    private var kind: Memory.Kind? = null
    private var picked = ""
    private var page = 1
    private var until = 0L

    fun start(kind: Memory.Kind, seen: Seen) {
        if (!Chats.send(kind.command)) return
        this.kind = kind
        picked = seen.name
        page = seen.page
        until = Dates.now() + LONGEST
        memory.use(kind.id, seen.name)
    }

    fun Scope.start() {
        Menus.behindItem.listen { view ->
            val kind = kind ?: return@listen
            if (Dates.now() > until) this@Pick.kind = null
            if (!kind.title.matches(view.menu)) return@listen
            val here = Memory.page(view.menu)
            // When it stands on another page, the arrow to that page is marked.
            val wanted = if (here == page) {
                picked
            } else if (here < page) {
                "Next Page"
            } else {
                "Previous Page"
            }
            val slot = view.slot
            if (slot.item.isEmpty || slot.item.hoverName.plain != wanted) return@listen
            with(view.graphics) {
                fill(slot.x - 1, slot.y - 1, slot.x + 17, slot.y + 17, Theme.title)
                fill(slot.x, slot.y, slot.x + 16, slot.y + 16, INSIDE)
            }
        }
        Menus.slotUsed.listen { if (it.stack.hoverName.plain == picked) kind = null }
    }

    private companion object {
        const val LONGEST = 30_000L
        const val INSIDE = 0xFF5A5230.toInt()
    }
}
