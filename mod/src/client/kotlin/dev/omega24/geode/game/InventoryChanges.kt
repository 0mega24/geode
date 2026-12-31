package dev.omega24.geode.game

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.data.SkyItems
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket

/**
 * Items that came or went. [name] has `§` colours; [count] is negative for a loss. One that [isTurned] is not lost:
 * a compactor made another gain of it. One that [isMoved] was yours before: you put it in or took it out, or crafted it.
 */
data class Gain(
    val name: String,
    val count: Int,
    val source: ChangeSource,
    val isTurned: Boolean = false,
    val isMoved: Boolean = false,
) {
    enum class ChangeSource { INVENTORY, SACKS }

    val plainName get() = name.replace(CODE, "")

    private companion object {
        val CODE = Regex("§.")
    }
}

/**
 * Watches the inventory and the sack messages. The rules are those of Skyblocker's ItemPickupWidget (LGPL-3.0):
 * nothing counts while a menu is open or just after a change of lobby, and the last slot is the SkyBlock menu.
 */
object InventoryChanges {
    val changed = Signal<Gain>()

    private var before: Map<String, Int>? = null
    private var isDirty = false
    private var quietTicks = 0
    private val sackMoves = SackMoves()

    internal fun start(scope: Scope) =
        with(scope) {
            GameEvents.packet.listen {
                if (it is ClientboundContainerSetSlotPacket || it is ClientboundContainerSetContentPacket ||
                    it is ClientboundSetPlayerInventoryPacket
                ) {
                    isDirty = true
                }
            }
            GameEvents.world.listen { pause(LOBBY_TICKS) }
            GameEvents.tick.listen(::update)
            Chats.heard.listen { message ->
                if (SWAP.containsMatchIn(message.plain)) pause(MENU_TICKS)
                sackMoves.chat(message.plain, Dates.now())
                tell(sackMoves.mark(sacks(message.text), Dates.now()) { SkyItems.catalog?.parts(it).orEmpty() })
            }
        }

    private fun pause(ticks: Int) {
        before = null
        quietTicks = maxOf(quietTicks, ticks)
    }

    private fun update(game: Minecraft) {
        if (quietTicks > 0) quietTicks--
        val screen = game.gui.screen()
        if (screen != null) sackMoves.menu(Menus.title, Dates.now())
        // The server may send what a menu changed some time after it closed.
        if (screen != null && screen !is ChatScreen) pause(MENU_TICKS)
        if (quietTicks > 0) return
        if (before != null && !isDirty) return
        isDirty = false
        val now = HashMap<String, Int>()
        val inventory = game.player?.inventory ?: return
        for (slot in 0 until 36) {
            val stack = inventory.getItem(slot)
            // Slot 8 is the SkyBlock menu, or arrows while you hold a bow.
            if (slot != 8 && !stack.isEmpty) now.merge(stack.hoverName.coded, stack.count, Int::plus)
        }
        before?.let { tell(compare(it, now)) }
        before = now
    }

    private fun tell(gains: List<Gain>) =
        turned(gains) { SkyItems.catalog?.compacted(it).orEmpty() }.forEach(changed::send)

    /** Marks what went into another gain, over several steps too. [makes] says by name what is made of one thing. */
    fun turned(gains: List<Gain>, makes: (String) -> List<String>): List<Gain> {
        val came = gains.filter { it.count > 0 }.map { it.plainName }.toSet()
        if (came.isEmpty() || came.size == gains.size) return gains
        return gains.map { gain ->
            if (gain.count < 0 && leads(gain.plainName, came, makes)) gain.copy(isTurned = true) else gain
        }
    }

    private fun leads(from: String, to: Set<String>, makes: (String) -> List<String>): Boolean {
        val seen = linkedSetOf(from)
        var next = listOf(from)
        while (next.isNotEmpty()) {
            next = next.flatMap(makes).filter(seen::add)
            if (next.any(to::contains)) return true
        }
        return false
    }

    fun compare(before: Map<String, Int>, now: Map<String, Int>) =
        (before.keys + now.keys).mapNotNull { name ->
            val count = (now[name] ?: 0) - (before[name] ?: 0)
            if (count == 0) null else Gain(name, count, Gain.ChangeSource.INVENTORY)
        }

    /**
     * What is in the sacks now that was not before. The message counts what a compactor took out again as well,
     * so `+1,440` and `-1,440` of the same item is nothing. The items stand only in the text that shows when you
     * point at the message.
     */
    fun sacks(message: Component): List<Gain> {
        if (!message.string.startsWith("[Sacks]")) return emptyList()
        val counts = LinkedHashMap<String, Int>()
        message.siblings
            .mapNotNull { (it.style.hoverEvent as? HoverEvent.ShowText)?.value()?.coded }
            .distinct()
            .flatMap(SACK_LINE::findAll)
            .forEach {
                val (sign, count, name) = it.destructured
                // Here all names are yellow; the colour of most things in a sack is white.
                counts.merge("§f" + name.replace(CODE, ""), (sign + count.replace(",", "")).toInt(), Int::plus)
            }
        return counts.filterValues { it != 0 }.map { (name, count) -> Gain(name, count, Gain.ChangeSource.SACKS) }
    }

    private val CODE = Regex("§.")
    private const val LOBBY_TICKS = 100
    private const val MENU_TICKS = 20

    // A loadout or a wardrobe set changes what you carry, and that is not a gain.
    private val SWAP = Regex("^You equipped ")
    private val SACK_LINE = Regex("""([+-])([\d,]+) ((?:§.)*.+?) (?:§.)*\(.+? Sack\)""")
}
